package dev.danielclements.puck

import android.app.Application
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.atvremote.protocol.companion.AppInfo
import dev.atvremote.protocol.companion.AppleTvRemote
import dev.atvremote.protocol.companion.Button
import dev.atvremote.protocol.companion.CompanionClient
import dev.atvremote.protocol.companion.MediaCapabilities
import dev.atvremote.protocol.companion.TouchPhase
import dev.atvremote.protocol.airplay.Ap2Session
import dev.atvremote.protocol.airplay.AirPlayAuth
import dev.atvremote.protocol.airplay.AirPlayConnection
import dev.atvremote.protocol.mrp.NowPlaying
import dev.atvremote.protocol.mrp.PlaybackState
import dev.atvremote.protocol.discovery.AppleTvDevice
import dev.atvremote.protocol.discovery.UnicastMdns
import dev.atvremote.protocol.hap.HapException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * How the central touch surface behaves.
 *
 * Tap-to-navigate and drag-to-scroll compete for the same gestures, so rather
 * than have them interfere the surface commits to one at a time.
 */
enum class PadMode { DPAD, SWIPE }

/** Where the user currently is in the connect/pair/control flow. */
sealed interface Screen {
    data object DeviceList : Screen
    data class PinEntry(val device: AppleTvDevice, val forAirPlay: Boolean = false) : Screen
    data class Remote(val device: AppleTvDevice) : Screen
    data object Settings : Screen
    data object ManageDevices : Screen
}

data class UiState(
    val screen: Screen = Screen.DeviceList,
    val devices: List<AppleTvDevice> = emptyList(),
    val scanning: Boolean = false,
    val busy: Boolean = false,
    val apps: List<AppInfo> = emptyList(),
    val volume: Double? = null,
    /** Null until the device reports what it can actually control. */
    val capabilities: MediaCapabilities? = null,
    val keyboardOpen: Boolean = false,
    /** Text currently in the focused field on the TV, null if none is focused. */
    val fieldText: String? = null,
    /**
     * Whether the TV itself reports a focused field, as opposed to the user
     * having opened the keyboard by hand.
     */
    val textFieldFocused: Boolean = false,
    val checkingField: Boolean = false,
    val nowPlaying: NowPlaying? = null,
    /** Playhead in seconds as of [playheadAt], or null if none is known. */
    val playhead: Double? = null,
    val playheadAt: Long = 0L,
    val playheadAdvancing: Boolean = false,
    val airplayPaired: Boolean = false,
    val nowPlayingError: String? = null,
    val reconnecting: Boolean = false,
    /** Disconnected to save battery while in the background; the remote stays up. */
    val suspended: Boolean = false,
    /** True while the one-shot startup auto-connect is in flight. */
    val autoConnecting: Boolean = false,
    /** The device to offer a wake-and-retry for after a failed connect. */
    val wakeTarget: AppleTvDevice? = null,
    val padMode: PadMode = PadMode.DPAD,
    val error: String? = null,
    /** A TV that refused its saved pairing, while the user is asked what to do. */
    val rejectedPairing: AppleTvDevice? = null,
    val update: UpdateStatus = UpdateStatus.Idle,
    /** False only on Android versions enforcing ACCESS_LOCAL_NETWORK when not yet granted. */
    val localNetworkGranted: Boolean = true,
    val pairedKeys: Set<String> = emptySet(),
    val settings: AppSettings = AppSettings(),
    /** Every paired device, for the Manage Devices screen — unlike [devices], not tied to a live scan. */
    val managedDevices: List<AppleTvDevice> = emptyList(),
)

/**
 * The playhead right now, carried forward from the last anchor.
 *
 * The Apple TV reports a position occasionally, not every second, so the
 * scrubber has to run the clock itself between updates.
 */
fun UiState.positionNow(): Double? {
    val base = playhead ?: return null
    if (!playheadAdvancing) return base
    val since = (SystemClock.elapsedRealtime() - playheadAt) / 1000.0
    return (base + since).coerceAtMost(nowPlaying?.duration ?: Double.MAX_VALUE)
}

/**
 * Fold in a now-playing update, re-anchoring the playhead only when the device
 * reports a new one or playback starts or stops. Re-anchoring on every message
 * would let a metadata-only update — fresh artwork, say — rewind the scrubber
 * to a position sampled seconds ago.
 */
fun UiState.withNowPlaying(playing: NowPlaying?): UiState {
    if (playing == null) {
        return copy(nowPlaying = null, playhead = null, playheadAdvancing = false)
    }
    val advancing = playing.playbackState == PlaybackState.PLAYING
    val resampled = playing.elapsedTime != nowPlaying?.elapsedTime
    if (!resampled && advancing == playheadAdvancing) return copy(nowPlaying = playing)
    return copy(
        nowPlaying = playing,
        // Falling back to the reported position matters on the first update
        // that carries one: without it the anchor stays null, and the seek
        // the notification offers has nothing to seek from.
        playhead = if (resampled) playing.position?.first
        else positionNow() ?: playing.position?.first,
        playheadAt = SystemClock.elapsedRealtime(),
        playheadAdvancing = advancing,
    )
}

class RemoteViewModel(
    app: Application,
    /**
     * A credential key to connect to immediately, bypassing the device list —
     * how a home-screen shortcut for a specific, already-paired Apple TV
     * opens straight into its remote.
     */
    private val directKey: String? = null,
) : AndroidViewModel(app) {

    private val discovery = NsdDiscovery(app)
    private val store = CredentialStore(app)
    private val settingsStore = SettingsStore(app)

    /** Sent during pairing; it is what the Apple TV lists us as. */
    private val deviceName = app.ownDeviceName()

    /** Network work outlives individual composables, so it gets its own scope. */
    private val netScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The Companion connection and everything that depends on it. */
    private val link = ConnectionLink<AppleTvRemote>(netScope) { it.close() }

    private val remote: AppleTvRemote? get() = link.current

    /**
     * The newest connection built. Callbacks from any other are ignored, so one
     * being closed cannot wipe what its replacement has already reported.
     */
    @Volatile
    private var newestRemote: AppleTvRemote? = null

    @Volatile
    private var ap2: Ap2Session? = null
    private var nowPlayingJob: Job? = null

    private val foreground = MutableStateFlow(true)

    /** A built-in fake Apple TV: no network, nothing sent anywhere. */
    private var demo = false
    private var currentDevice: AppleTvDevice? = null
    private var airplayConnection: AirPlayConnection? = null
    private var airplayPairing: AirPlayAuth.AirPlayPairing? = null
    private var pairingClient: CompanionClient? = null
    private var pairingSession: CompanionClient.PairingSession? = null

    // Touch samples for the pad. Declared ahead of init: the drain coroutine
    // starts there, and a property read before its declaration line would be
    // null — the intermittent startup crash.
    private val touchInput = Channel<TrackpadSample>(Channel.UNLIMITED)

    private val _state = MutableStateFlow(UiState(settings = settingsStore.load()))
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Whether the media notification's service has been asked to run. */
    private var notificationRunning = false

    /** Guards the one-shot startup auto-connect. */
    private var autoConnectAttempted = false

    /** Last prompt posted, so an unchanged one is not reposted on every update. */
    private var keyboardPrompt: Triple<String, String?, Boolean>? = null

    init {
        dev.atvremote.protocol.Log.enabled = BuildConfig.WIRE_LOGGING
        NotificationBridge.handleCommands(::handleRemoteCommand)
        viewModelScope.launch {
            // Only what the notification draws. Anything else changing, such as
            // a scan finding a device, must not repost it.
            _state.map(::notificationInputs).distinctUntilChanged().collect {
                syncNotification(_state.value)
            }
        }
        viewModelScope.launch { _state.collect(::syncKeyboardNotification) }
        suspendWhenIdle()
        drainTouchInput()
        AppShortcuts.sync(app, store)
        QuickTiles.sync(app, store)
        if (directKey != null) {
            autoConnectAttempted = true
            connectToKnownKey(directKey)
        } else {
            autoConnectIfSingle()
        }
        scan()
    }

    companion object {
        private const val REDISCOVERY_MS = 4000L

        fun factory(app: Application, directKey: String?) = viewModelFactory {
            initializer { RemoteViewModel(app, directKey) }
        }
    }

    // ----------------------------------------------------- media notification

    private fun notificationInputs(state: UiState): List<Any?> = listOf(
        (state.screen as? Screen.Remote)?.device?.name,
        state.suspended,
        state.nowPlaying,
        state.playhead,
        state.playheadAt,
        state.playheadAdvancing,
        state.volume,
        state.capabilities?.volume,
    )

    /**
     * Mirror the connection into the notification.
     *
     * The service cannot reach the Apple TV itself, so it is handed a flat
     * snapshot and sends commands back the other way.
     *
     * It runs for as long as the remote is connected rather than only while
     * something plays. Two reasons: Android 12 forbids starting a foreground
     * service from the background, so waiting for playback would mean the
     * notification could never appear unless the app happened to be open; and
     * the foreground service is itself what keeps the connections alive once
     * the app leaves the screen.
     */
    private fun syncNotification(state: UiState) {
        // The demo never posts a media notification or starts the service.
        if (demo) return
        val device = (state.screen as? Screen.Remote)?.device?.takeUnless { state.suspended }
        if (device == null) {
            // A null snapshot is the service's cue to stop itself.
            if (notificationRunning) {
                notificationRunning = false
                NotificationBridge.publish(null)
            }
            return
        }

        val playing = state.nowPlaying?.takeIf { it.isActive }
        NotificationBridge.publish(
            NowPlayingSnapshot(
                deviceName = device.name,
                title = playing?.title,
                artist = playing?.artist,
                album = playing?.album,
                artwork = playing?.artwork,
                playing = playing?.playbackState == PlaybackState.PLAYING,
                position = state.positionNow(),
                duration = playing?.position?.second,
                volume = state.volume?.takeIf { state.capabilities?.volume == true },
            )
        )

        if (!notificationRunning) {
            notificationRunning = true
            // Connecting always follows a tap, so this start is a foreground
            // one — but a race with the app being dismissed would otherwise
            // take the whole process down, and losing the notification is a
            // far better outcome than a crash.
            runCatching {
                ContextCompat.startForegroundService(
                    getApplication(),
                    Intent(getApplication(), NowPlayingService::class.java),
                )
            }.onFailure {
                notificationRunning = false
                android.util.Log.w("atv", "could not start the now-playing notification", it)
            }
        }
    }

    /**
     * Offer the keyboard for as long as the TV is asking for text.
     *
     * Reposted when the field's contents change, which is what clears the
     * spinner after a direct reply.
     */
    private fun syncKeyboardNotification(state: UiState) {
        val device = (state.screen as? Screen.Remote)?.device
        if (device == null || !state.textFieldFocused) {
            if (keyboardPrompt != null) {
                keyboardPrompt = null
                KeyboardNotification.hide(getApplication())
            }
            return
        }

        val requireUnlock = state.settings.unlockToType
        val prompt = Triple(device.name, state.fieldText, requireUnlock)
        if (prompt == keyboardPrompt) return
        keyboardPrompt = prompt
        KeyboardNotification.show(getApplication(), device.name, requireUnlock)
    }

    // ------------------------------------------------------------- idle

    /** The activity coming and going, which decides when an idle remote lets go. */
    fun setForeground(visible: Boolean) {
        foreground.value = visible
        if (visible && _state.value.suspended) link.submit { reconnect(null) }
    }

    /**
     * Reflects whether Android currently allows local-network access. When
     * permission flips from denied to granted on the device list, re-scan
     * right away so Apple TVs appear without making the user tap Scan again.
     */
    fun setLocalNetworkGranted(granted: Boolean) {
        val previous = _state.value.localNetworkGranted
        if (previous == granted) return
        _state.update { it.copy(localNetworkGranted = granted) }
        if (granted && _state.value.screen is Screen.DeviceList) scan()
    }

    /**
     * A connection nobody is using costs battery: AirPlay needs a request every
     * two seconds. Off screen with nothing playing for a while, let it go and
     * come back when the app does.
     */
    private fun suspendWhenIdle() {
        viewModelScope.launch {
            combine(foreground, _state) { visible, s ->
                IdlePolicy.isIdle(
                    foreground = visible,
                    onRemote = s.screen is Screen.Remote && !s.suspended && !demo,
                    playing = s.nowPlaying?.playbackState == PlaybackState.PLAYING,
                    awaitingText = s.textFieldFocused,
                )
            }.distinctUntilChanged().collectLatest { idle ->
                if (!idle) return@collectLatest
                delay(IdlePolicy.TIMEOUT_MS)
                // Capabilities are kept: this is the same TV, coming back.
                _state.update { it.copy(suspended = true).withNowPlaying(null) }
                closeSession()
            }
        }
    }

    private fun handleRemoteCommand(command: RemoteCommand) {
        when (command) {
            is RemoteCommand.PlayPause -> press(Button.PLAY_PAUSE)
            is RemoteCommand.Skip -> skip(command.seconds)
            is RemoteCommand.SeekTo -> seekTo(command.seconds)
            is RemoteCommand.SetVolume -> setVolume(command.level)
            is RemoteCommand.SendText -> sendText(command.text)
            is RemoteCommand.AdjustVolume ->
                if (command.direction > 0) volumeUp()
                else if (command.direction < 0) volumeDown()
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    // --------------------------------------------------------------- settings

    fun openSettings() {
        // So the "n paired" count on the Manage Devices row is accurate the
        // first time Settings is opened this session, not just after the
        // user has already visited Manage Devices once.
        refreshManagedDevices()
        // An answer from an earlier visit may be out of date by now.
        _state.update {
            it.copy(
                screen = Screen.Settings,
                update = if (it.update == UpdateStatus.Checking) it.update else UpdateStatus.Idle,
            )
        }
    }

    fun closeSettings() = _state.update { it.copy(screen = Screen.DeviceList) }

    /** Only ever runs because the user asked: nothing checks in the background. */
    fun checkForUpdates() {
        if (_state.value.update == UpdateStatus.Checking) return
        _state.update { it.copy(update = UpdateStatus.Checking) }
        netScope.launch {
            val result = try {
                if (BuildConfig.BUILD_TYPE == "dev") {
                    UpdateCheck.dev(GitHubReleases.recentTags(), BuildConfig.VERSION_CODE)
                } else {
                    UpdateCheck.release(GitHubReleases.latestTag(), BuildConfig.VERSION_NAME)
                }
            } catch (e: Exception) {
                android.util.Log.w("atv", "update check failed", e)
                UpdateStatus.Failed
            }
            _state.update { it.copy(update = result) }
        }
    }

    fun setHaptics(enabled: Boolean) {
        settingsStore.setHaptics(enabled)
        _state.update { it.copy(settings = it.settings.copy(hapticsEnabled = enabled)) }
    }

    fun setButtonSound(enabled: Boolean) {
        settingsStore.setButtonSound(enabled)
        _state.update { it.copy(settings = it.settings.copy(buttonSoundEnabled = enabled)) }
    }

    fun setSensitivity(value: TouchSensitivity) {
        settingsStore.setSensitivity(value)
        _state.update { it.copy(settings = it.settings.copy(sensitivity = value)) }
    }

    fun setRemoteStyle(value: RemoteStyle) {
        settingsStore.setRemoteStyle(value)
        _state.update { it.copy(settings = it.settings.copy(remoteStyle = value)) }
    }

    fun setFriendlyModelNames(enabled: Boolean) {
        settingsStore.setFriendlyModelNames(enabled)
        _state.update { it.copy(settings = it.settings.copy(friendlyModelNames = enabled)) }
        // The Room widget shows the model too.
        WidgetRefresh.all(getApplication())
    }

    fun setShowOtherDevices(enabled: Boolean) {
        settingsStore.setShowOtherDevices(enabled)
        _state.update { it.copy(settings = it.settings.copy(showOtherDevices = enabled)) }
    }

    fun setUnlockToType(enabled: Boolean) {
        settingsStore.setUnlockToType(enabled)
        _state.update { it.copy(settings = it.settings.copy(unlockToType = enabled)) }
    }

    fun dismissPadHint() {
        settingsStore.setPadHintSeen()
        _state.update { it.copy(settings = it.settings.copy(padHintSeen = true)) }
    }

    fun setControlsSide(value: ControlsSide) {
        settingsStore.setControlsSide(value)
        _state.update { it.copy(settings = it.settings.copy(controlsSide = value)) }
    }

    fun openManageDevices() {
        refreshManagedDevices()
        _state.update { it.copy(screen = Screen.ManageDevices) }
    }

    fun closeManageDevices() = _state.update { it.copy(screen = Screen.Settings) }

    private fun refreshManagedDevices() {
        val devices = store.pairedKeys().mapNotNull { store.loadDevice(it) }.sortedBy { it.name }
        _state.update { it.copy(managedDevices = devices) }
    }

    /** Renames a paired device everywhere its name is shown — overrides what the TV itself advertises. */
    fun renameDevice(device: AppleTvDevice, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed == device.name) return
        store.setDisplayName(device.credentialKey, trimmed)
        AppShortcuts.sync(getApplication(), store)
        QuickTiles.sync(getApplication(), store)
        WidgetRefresh.all(getApplication())
        refreshManagedDevices()
        _state.update { s ->
            s.copy(devices = s.devices.map { if (it.credentialKey == device.credentialKey) it.copy(name = trimmed) else it })
        }
    }

    /** Drops a paired device from the Manage Devices screen, without needing it to be the active connection. */
    fun forgetManagedDevice(device: AppleTvDevice) {
        forgetPairing(device)
        refreshManagedDevices()
    }

    /**
     * Straight into the remote when exactly one pairing exists — the common
     * single-TV case; the back arrow on the remote returns to the list. With
     * two or more pairings the choice stays with the user. Runs once per app
     * start: re-running it after a failed connect would loop.
     */
    private fun autoConnectIfSingle() {
        if (autoConnectAttempted) return
        autoConnectAttempted = true
        val last = store.loadLastDevice() ?: return
        val keys = store.pairedKeys()
        if (keys.size == 1 && last.credentialKey in keys) {
            // Hold the list back while the automatic connect runs, so the
            // user never sees the device screen flash past on the way to the
            // remote.
            _state.update { it.copy(autoConnecting = true) }
            connect(last)
        }
    }

    /**
     * Jump straight into a specific, already-paired Apple TV — what a
     * home-screen shortcut does. Falls back to the device list silently if
     * the pairing has since been forgotten (the stored metadata is gone).
     */
    fun connectToKnownKey(key: String) {
        val device = store.loadDevice(key) ?: return
        _state.update { it.copy(autoConnecting = true) }
        connect(device)
    }

    fun scan() {
        _state.update { it.copy(scanning = true, error = null) }

        // Paired TVs appear immediately, ahead of any discovery answer —
        // stored credentials make them tappable right away.
        _state.update { s ->
            val merged = mergeDevices(s.devices, savedDevices())
            s.copy(devices = merged, pairedKeys = pairedAmong(merged))
        }

        viewModelScope.launch {
            val found = runCatching { discovery.scan(5000, ::onDeviceResolved) }
                .getOrDefault(emptyList())
                .map { store.applyDisplayName(it) }
            _state.update { s ->
                // A paired TV that is asleep, or that discovery cannot see,
                // does not answer; keep it listed all the same.
                val merged = mergeDevices(found, savedDevices())
                s.copy(scanning = false, devices = merged, pairedKeys = pairedAmong(merged))
            }
        }
    }

    private fun savedDevices(): List<AppleTvDevice> = store.pairedDevicesByRecency()

    private fun pairedAmong(devices: List<AppleTvDevice>): Set<String> =
        devices.filter { store.isPaired(it.credentialKey) }.map { it.credentialKey }.toSet()

    /** Merge a freshly resolved device into the list without duplicates. */
    private fun onDeviceResolved(rawDevice: AppleTvDevice) {
        val device = store.applyDisplayName(rawDevice)
        _state.update { s ->
            if (s.devices.any { it.credentialKey == device.credentialKey }) s
            else s.copy(
                devices = s.devices + device,
                pairedKeys = if (store.isPaired(device.credentialKey)) {
                    s.pairedKeys + device.credentialKey
                } else s.pairedKeys,
            )
        }
    }

    /** Connect if already paired, otherwise begin pair-setup. */
    fun select(device: AppleTvDevice) {
        val credentials = store.load(device.credentialKey)
        if (credentials != null) connect(device) else startPairing(device)
    }

    private fun startPairing(device: AppleTvDevice) {
        _state.update { it.copy(busy = true, autoConnecting = false, error = null) }
        netScope.launch {
            try {
                val (found, client) = withRediscovery(device, { rediscover(device) }) { target ->
                    val client = CompanionClient(target.address, target.port, netScope)
                    try {
                        client.connect()
                        pairingSession = client.startPairing(deviceName)
                        client
                    } catch (e: Throwable) {
                        client.close()
                        throw e
                    }
                }
                pairingClient = client
                _state.update { it.copy(busy = false, screen = Screen.PinEntry(found)) }
            } catch (e: Exception) {
                closePairing()
                val message = describe(e, ConnectionProblem.whilePairing(e))
                _state.update { it.copy(busy = false, error = message) }
            }
        }
    }

    fun submitPin(device: AppleTvDevice, pin: String) {
        if ((_state.value.screen as? Screen.PinEntry)?.forAirPlay == true) {
            submitAirPlayPin(device, pin)
            return
        }
        val session = pairingSession ?: return
        _state.update { it.copy(busy = true, error = null) }
        netScope.launch {
            try {
                val credentials = session.complete(pin)
                store.save(device.credentialKey, credentials)
                // Listed from now on, even if the first connection fails.
                store.saveDevice(device)
                closePairing()
                connect(device)
            } catch (e: Exception) {
                closePairing()
                val problem = ConnectionProblem.whilePairing(e)
                val message = describe(e, problem, unknown = R.string.err_pairing_failed)
                _state.update {
                    it.copy(busy = false, screen = Screen.DeviceList, error = message)
                }
            }
        }
    }

    private fun submitAirPlayPin(device: AppleTvDevice, pin: String) {
        val pairing = airplayPairing ?: return
        _state.update { it.copy(busy = true, error = null) }
        netScope.launch {
            try {
                val credentials = pairing.complete(pin)
                store.saveAirPlay(device.credentialKey, credentials)
                closeAirPlayPairing()
                _state.update {
                    it.copy(busy = false, screen = Screen.Remote(device), airplayPaired = true)
                }
                startNowPlaying(device)
            } catch (e: Exception) {
                closeAirPlayPairing()
                val problem = ConnectionProblem.whilePairing(e)
                val message = describe(e, problem, unknown = R.string.err_airplay_pairing_failed)
                _state.update {
                    it.copy(
                        busy = false,
                        autoConnecting = false,
                        wakeTarget = null,
                        screen = Screen.Remote(device),
                        error = message,
                    )
                }
            }
        }
    }

    fun cancelPairing() {
        closePairing()
        closeAirPlayPairing()
        val screen = _state.value.screen
        val back = if (screen is Screen.PinEntry && screen.forAirPlay) {
            Screen.Remote(screen.device)
        } else {
            Screen.DeviceList
        }
        _state.update { it.copy(screen = back, busy = false) }
    }

    private fun closePairing() {
        runCatching { pairingClient?.close() }
        pairingClient = null
        pairingSession = null
    }

    /**
     * Build and connect a remote, wiring up its callbacks.
     *
     * Shared by the initial connect and by transparent reconnection, so both
     * paths get identical event handling.
     */
    private suspend fun establish(
        device: AppleTvDevice,
        credentials: dev.atvremote.protocol.hap.Credentials,
    ): AppleTvRemote {
        val r = AppleTvRemote(device.address, device.port, credentials, netScope, deviceName)
        newestRemote = r
        r.onDisconnect = disconnected@{
            if (newestRemote !== r) return@disconnected
            // Reflect reality rather than leaving a stale "Connected" label.
            // The next command reconnects on demand.
            //
            // Focus goes with it: the field the TV was asking about is gone,
            // and a reply typed into a notification that outlived the
            // connection would be swallowed with the spinner left turning.
            _state.update { s ->
                s.withNowPlaying(null).copy(
                    capabilities = null,
                    textFieldFocused = false,
                    fieldText = null,
                )
            }
        }
        // Mirror the first-party remote: when the Apple TV focuses a text
        // field, present the keyboard automatically; dismiss it when focus
        // goes away.
        r.onTextFocus = focus@{ session ->
            if (newestRemote !== r) return@focus
            _state.update { st ->
                if (session != null) st.copy(
                    keyboardOpen = true,
                    fieldText = session.textBeforeCursor,
                    textFieldFocused = true,
                    checkingField = false,
                ) else st.copy(
                    keyboardOpen = false,
                    fieldText = null,
                    textFieldFocused = false,
                    checkingField = false,
                )
            }
        }
        r.onCapabilities = capabilities@{ caps ->
            if (newestRemote !== r) return@capabilities
            _state.update { s -> s.copy(capabilities = caps) }
            if (caps.volume) refreshVolume()
        }
        try {
            r.connect()
        } catch (e: Throwable) {
            r.close()
            throw e
        }
        return r
    }

    /**
     * Where a saved TV is now: by discovery, or by asking its saved address
     * directly, which also covers TVs added by IP that discovery cannot see.
     */
    private suspend fun rediscover(device: AppleTvDevice): AppleTvDevice? {
        val key = device.credentialKey
        val found = runCatching { discovery.scan(REDISCOVERY_MS).firstOrNull { it.credentialKey == key } }
            .getOrNull()
            ?: runCatching { UnicastMdns.lookup(device.address)?.takeIf { it.credentialKey == key } }
                .getOrNull()
        return found?.let { store.applyDisplayName(it) }
    }

    /**
     * An Apple TV drops its Companion connection when it sleeps or the network
     * blips. Rather than surfacing a socket error, rebuild the session and let
     * the caller retry once. [stale] is the connection that failed.
     */
    private suspend fun reconnect(stale: AppleTvRemote?): AppleTvRemote? {
        val known = currentDevice ?: return null
        val credentials = store.load(known.credentialKey) ?: return null
        _state.update { it.copy(reconnecting = true) }
        return try {
            var opened = false
            var device = known
            val r = link.reopen(stale) {
                // The Apple TV rotates its Companion port, so a cached port is
                // often already stale by the time we need to reconnect --
                // connecting to it yields "Connection refused". Rediscover
                // first and fall back to what we knew if the scan turns up
                // nothing.
                device = rediscover(known) ?: known
                opened = true
                establish(device, credentials)
            }
            currentDevice = device
            _state.update { it.copy(reconnecting = false, suspended = false, error = null) }
            if (opened) startNowPlaying(device)
            r
        } catch (e: HapException) {
            // The remote screen is no longer usable, so go back to the list
            // and say why. The pairing stays unless the user replaces it.
            val problem = ConnectionProblem.whileConnecting(e)
            val message = describe(e, problem)
            _state.update {
                it.copy(
                    reconnecting = false,
                    suspended = false,
                    screen = Screen.DeviceList,
                    error = message.takeIf { problem != ConnectionProblem.PAIRING_REJECTED },
                    rejectedPairing = known.takeIf { problem == ConnectionProblem.PAIRING_REJECTED },
                ).withNowPlaying(null)
            }
            closeSession()
            // After the state, because starting a scan clears the error.
            _state.value.error.let { shown ->
                scan()
                _state.update { it.copy(error = shown) }
            }
            null
        } catch (e: Exception) {
            // A timeout is a failure to report; being cancelled is not.
            currentCoroutineContext().ensureActive()
            _state.update { it.copy(reconnecting = false, suspended = false) }
            null
        }
    }

    /** The user chose to replace a pairing the TV refused. */
    fun pairAgain(device: AppleTvDevice) {
        _state.update { it.copy(rejectedPairing = null) }
        // Nothing is deleted first: a successful pairing overwrites the old one.
        startPairing(device)
    }

    fun keepPairing() = _state.update { it.copy(rejectedPairing = null) }

    /** Drop the Companion pairing and stop listing the device as paired. */
    private fun forgetPairing(device: AppleTvDevice) {
        store.forget(device.credentialKey)
        // Otherwise a Now Playing pairing survives the device it belongs to
        // being forgotten — an orphaned, never-cleaned-up credential for a
        // device the app no longer otherwise knows about.
        store.forgetAirPlay(device.credentialKey)
        _state.update {
            it.copy(
                devices = it.devices.filterNot { d -> d.credentialKey == device.credentialKey },
                pairedKeys = it.pairedKeys - device.credentialKey,
                airplayPaired = false,
            )
        }
        AppShortcuts.sync(getApplication(), store)
        QuickTiles.sync(getApplication(), store)
        // Otherwise a widget pinned to this device keeps showing it, and
        // keeps launching straight into it, indefinitely — nothing else
        // about the widget lifecycle would ever notice it was forgotten.
        WidgetRefresh.all(getApplication())
    }

    private fun str(id: Int, vararg args: Any?): String =
        getApplication<Application>().getString(id, *args)

    private fun isConnectionLost(e: Throwable): Boolean {
        val message = (e.message ?: "").lowercase()
        return e is java.io.IOException ||
            "broken pipe" in message ||
            "closed" in message ||
            "reset" in message ||
            "not connected" in message ||
            "timed out" in message
    }

    private fun friendlyError(e: Throwable): String =
        if (isConnectionLost(e)) str(R.string.err_lost_connection)
        else describe(e, ConnectionProblem.whileConnecting(e))

    /**
     * The message for [problem]. The technical detail goes to the log, where it
     * helps with a bug report, and stays off the screen.
     */
    private fun describe(
        e: Throwable,
        problem: ConnectionProblem,
        unknown: Int = R.string.err_generic,
    ): String {
        android.util.Log.w("atv", "$problem", e)
        return str(if (problem == ConnectionProblem.UNKNOWN) unknown else problem.messageRes)
    }

    private fun connect(device: AppleTvDevice) {
        val credentials = store.load(device.credentialKey) ?: run {
            startPairing(device)
            return
        }
        // Anything still connecting, or connected, belongs to an earlier choice.
        closeSession()
        // Nothing may reconnect to the previous TV while this one comes up.
        val previousKey = currentDevice?.credentialKey
        currentDevice = null
        _state.update {
            it.copy(busy = true, suspended = false, error = null, rejectedPairing = null)
        }
        link.launch {
            try {
                // A shortcut or widget tap starts from saved details, so this
                // has to survive a changed port as reconnecting does.
                // Capabilities arrive during the handshake and the device will
                // not re-push them, so they survive reconnects to the same
                // TV — but they must not leak across to a different device:
                // stale volume routing would capture the phone's volume keys
                // for a TV that cannot route them. Cleared before connecting,
                // so what the new TV reports is not wiped afterwards.
                if (previousKey != device.credentialKey) {
                    _state.update { it.copy(capabilities = null) }
                }
                val (found, _) = withRediscovery(device, { rediscover(device) }) { target ->
                    link.open { establish(target, credentials) }
                }
                ensureActive()
                _state.update {
                    it.copy(
                        busy = false,
                        autoConnecting = false,
                        wakeTarget = null,
                        screen = Screen.Remote(found),
                        apps = emptyList(),
                        volume = null,
                        airplayPaired = store.isAirPlayPaired(device.credentialKey),
                    ).withNowPlaying(null)
                }
                currentDevice = found
                store.saveLastDevice(found)
                store.saveDevice(found)
                AppShortcuts.sync(getApplication(), store)
                QuickTiles.sync(getApplication(), store)
                // A widget bound to this device may be showing a stale name
                // (or the stale-binding "tap to configure" placeholder, if
                // it predates this re-pairing) — refresh it now that the
                // metadata backing it has changed.
                WidgetRefresh.all(getApplication())
                // Now-playing must come up on every connect. Previously this
                // only ran straight after AirPlay pairing, so it silently
                // stopped working on the next app start.
                startNowPlaying(found)
            } catch (e: Exception) {
                ensureActive()
                val problem = ConnectionProblem.whileConnecting(e)
                val message = describe(e, problem, unknown = R.string.err_connect)
                val rejected = problem == ConnectionProblem.PAIRING_REJECTED
                // First, because starting a scan clears any error on screen.
                scan()
                _state.update {
                    it.copy(
                        busy = false,
                        autoConnecting = false,
                        // A sleeping Apple TV is the usual reason for no answer;
                        // offer the wake-and-retry path.
                        wakeTarget = device.takeIf {
                            problem == ConnectionProblem.NO_ANSWER ||
                                problem == ConnectionProblem.UNREACHABLE
                        },
                        screen = Screen.DeviceList,
                        error = message.takeUnless { rejected },
                        rejectedPairing = device.takeIf { rejected },
                    )
                }
            }
        }
    }

    /** Give up on a connection still being made: the way out of the startup spinner. */
    fun cancelConnect() {
        closeSession()
        _state.update { it.copy(busy = false, autoConnecting = false) }
        scan()
    }

    /** Close both connections and cancel whatever was still bringing them up. */
    private fun closeSession() {
        newestRemote = null
        stopNowPlaying()
        link.reset()
        // The closing connection's callbacks are now ignored, so what it
        // reported about a focused field is cleared here.
        _state.update {
            it.copy(
                keyboardOpen = false,
                textFieldFocused = false,
                fieldText = null,
                checkingField = false,
                reconnecting = false,
            )
        }
    }

    @Synchronized
    private fun stopNowPlaying() {
        nowPlayingJob?.cancel()
        nowPlayingJob = null
        ap2?.close()
        ap2 = null
    }

    // ------------------------------------------------------- now playing

    /** Bring up the MRP tunnel if this device has AirPlay credentials. */
    @Synchronized
    private fun startNowPlaying(device: AppleTvDevice) {
        val credentials = store.loadAirPlay(device.credentialKey) ?: return
        stopNowPlaying()
        nowPlayingJob = link.launch {
            _state.update { it.copy(nowPlayingError = null) }
            val session = Ap2Session(device.address, credentials, netScope, deviceName)
            try {
                session.onNowPlaying = { np ->
                    if (ap2 === session) _state.update { it.withNowPlaying(np) }
                }
                session.onDisconnect = {
                    if (ap2 === session) _state.update { it.withNowPlaying(null) }
                }
                // Claimed before connecting: updates can arrive during setup.
                synchronized(this@RemoteViewModel) {
                    ensureActive()
                    ap2 = session
                }
                session.connect()
                ensureActive()
            } catch (e: Exception) {
                session.close()
                ensureActive()
                // Now-playing is optional; a failure here must not break the
                // remote, but it must still be visible rather than silent.
                android.util.Log.w("atv", "now-playing tunnel failed", e)
                val problem = ConnectionProblem.whileConnecting(e)
                if (problem == ConnectionProblem.PAIRING_REJECTED) {
                    // The AirPlay pairing is a separate entry on the TV and can
                    // be removed on its own. Offer the pair button again; the
                    // saved one is only replaced if the user pairs.
                    _state.update {
                        it.withNowPlaying(null).copy(airplayPaired = false, nowPlayingError = null)
                    }
                } else {
                    val message = str(problem.messageRes)
                    _state.update { it.withNowPlaying(null).copy(nowPlayingError = message) }
                }
            }
        }
    }

    /** Begin the separate AirPlay pairing that now-playing requires. */
    fun startAirPlayPairing(device: AppleTvDevice) {
        _state.update { it.copy(busy = true, error = null) }
        netScope.launch {
            try {
                val connection = AirPlayConnection(device.address, 7000)
                connection.connect()
                airplayPairing = AirPlayAuth.startPairing(connection, deviceName)
                airplayConnection = connection
                _state.update {
                    it.copy(busy = false, screen = Screen.PinEntry(device, forAirPlay = true))
                }
            } catch (e: Exception) {
                closeAirPlayPairing()
                val problem = ConnectionProblem.whilePairing(e)
                val message = describe(e, problem, unknown = R.string.err_airplay_pairing_start)
                _state.update { it.copy(busy = false, error = message) }
            }
        }
    }

    private fun closeAirPlayPairing() {
        runCatching { airplayConnection?.close() }
        airplayConnection = null
        airplayPairing = null
    }

    fun disconnect() {
        demo = false
        closeSession()
        _state.update {
            it.copy(
                screen = Screen.DeviceList,
                busy = false,
                autoConnecting = false,
                suspended = false,
                capabilities = null,
                apps = emptyList(),
                volume = null,
            ).withNowPlaying(null)
        }
    }

    // ------------------------------------------------------------- commands

    /**
     * Fire-and-forget command, run after every command sent before it.
     *
     * If the connection has died since the last command — which an Apple TV
     * does routinely when it sleeps — reconnect and retry once before
     * reporting anything to the user.
     */
    private fun command(block: suspend AppleTvRemote.() -> Unit) {
        if (demo) return
        link.submit {
            val r = remote
            try {
                if (r == null) throw java.io.IOException("not connected")
                r.block()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (!isConnectionLost(e)) {
                    _state.update { it.copy(error = friendlyError(e)) }
                    return@submit
                }
                val revived = reconnect(r)
                if (revived == null) {
                    // Presses queued behind this one would each try again, and
                    // then land long after they were meant.
                    link.dropPending()
                    // reconnect() has already explained a rejected pairing
                    // and left the remote screen; don't paper over that.
                    if (_state.value.screen is Screen.Remote) {
                        _state.update { it.copy(error = friendlyError(e)) }
                    }
                    return@submit
                }
                try {
                    revived.block()
                } catch (retryFailure: Exception) {
                    currentCoroutineContext().ensureActive()
                    _state.update { it.copy(error = friendlyError(retryFailure)) }
                }
            }
        }
    }

    fun press(button: Button) {
        if (demo && button == Button.PLAY_PAUSE) toggleDemoPlayback() else command { press(button) }
    }

    /** Press and hold, which tvOS treats as a separate gesture from a tap. */
    fun hold(button: Button) = command { press(button, holdMs = HOLD_MS) }

    fun holdHome() = command { holdHome() }

    /**
     * tvOS exposes sleep and wake as distinct commands rather than a toggle,
     * and nothing on the wire reports which state the device is in, so the two
     * stay separate here instead of being guessed at.
     */
    fun sleep() = command { sleep() }

    fun wake() = command { wake() }
    fun swipe(sx: Int, sy: Int, ex: Int, ey: Int, ms: Long) = command { swipe(sx, sy, ex, ey, ms) }

    // -------------------------------------------------- touch-surface stream

    fun touch(sample: TrackpadSample) {
        touchInput.trySend(sample)
    }

    /**
     * A swipe is a stream of touch samples that must reach the device in order —
     * Press, then Holds, then Release — so they go through a channel drained by
     * a single consumer rather than one coroutine per sample. Hold samples are
     * lightly throttled to ~12 ms since the coordinates are absolute and the
     * wire does not need more.
     */
    private fun drainTouchInput() {
        netScope.launch {
            var lastHoldNanos = 0L
            for (sample in touchInput) {
                // A deliberate pause (the finger resting before a re-anchor lift)
                // is honoured as-is and exempt from the throttle below.
                if (sample.delayMs > 0) delay(sample.delayMs)
                else if (sample.phase == TouchPhase.HOLD) {
                    val now = System.nanoTime()
                    if (now - lastHoldNanos < 12_000_000L) continue
                    lastHoldNanos = now
                }
                val r = remote ?: continue
                runCatching { r.touch(sample.x, sample.y, sample.phase) }
            }
        }
    }

    /** Held select: down on the long-press timeout, up when the finger lifts. */
    fun selectDown() = command { buttonDown(Button.SELECT) }
    fun selectUp() = command { buttonUp(Button.SELECT) }

    /** Rim direction held down/up; tvOS repeats a held direction itself. */
    fun padDirectionDown(button: Button) = command { buttonDown(button) }
    fun padDirectionUp(button: Button) = command { buttonUp(button) }

    /**
     * Nudge a sleeping Apple TV. A bare Companion session — connect,
     * authenticate, one WAKE press — is all a sleeping device will answer,
     * so this skips the full remote handshake, then retries the real connect
     * once the TV has had a moment to come up.
     */
    fun wakeDevice(device: AppleTvDevice) {
        val credentials = store.load(device.credentialKey) ?: return
        _state.update { it.copy(busy = true, error = null, wakeTarget = null) }
        link.launch {
            val result = runCatching {
                val client = CompanionClient(device.address, device.port, netScope)
                try {
                    client.connect()
                    client.authenticate(credentials)
                    client.hidButton(Button.WAKE.code, down = false)
                } finally {
                    client.close()
                }
            }
            ensureActive()
            val failure = result.exceptionOrNull()
            when {
                failure == null -> {
                    delay(2500)
                    connect(device)
                }
                // A full connect reports it properly, and finds the TV again
                // if something else now holds its address.
                failure is HapException -> connect(device)
                else -> _state.update { it.copy(busy = false, error = str(R.string.wake_failed)) }
            }
        }
    }

    /**
     * Whether the phone's hardware volume keys should drive the TV's volume:
     * while the remote itself is on screen and the Apple TV reports it can
     * route volume. Everywhere else the keys stay with the phone.
     */
    fun handlesVolumeKeys(): Boolean =
        state.value.screen is Screen.Remote && state.value.capabilities?.volume == true

    /** A hardware volume-key press (repeats arrive as more presses). */
    fun onVolumeKey(up: Boolean) = if (up) volumeUp() else volumeDown()

    fun volumeUp() = command {
        press(Button.VOLUME_UP)
        refreshVolume()
    }

    fun volumeDown() = command {
        press(Button.VOLUME_DOWN)
        refreshVolume()
    }

    /** Jump straight to a level, which is what the notification's slider does. */
    fun setVolume(level: Double) {
        val clamped = level.coerceIn(0.0, 1.0)
        _state.update { it.copy(volume = clamped) }
        command { setVolume(clamped) }
    }

    private fun refreshVolume() {
        val r = remote ?: return
        link.launch {
            val v = runCatching { r.getVolume() }.getOrNull()
            ensureActive()
            _state.update { it.copy(volume = v) }
        }
    }

    fun setPadMode(mode: PadMode) = _state.update { it.copy(padMode = mode) }

    fun toggleKeyboard() {
        val opening = !_state.value.keyboardOpen
        _state.update { it.copy(keyboardOpen = opening) }
        if (opening) refreshTextField()
    }

    /** Ask the device whether a text field is focused, and what it holds. */
    private fun refreshTextField() {
        val r = remote ?: return
        _state.update { it.copy(checkingField = true) }
        link.launch {
            val session = runCatching { r.textInputSession() }.getOrNull()
            ensureActive()
            _state.update {
                it.copy(checkingField = false, fieldText = session?.textBeforeCursor)
            }
        }
    }

    fun sendText(text: String) {
        if (text.isEmpty()) return
        // Queued, so a press sent after the text cannot arrive before it. Not
        // retried: a send that half worked would type the text twice.
        link.submit {
            val r = remote ?: return@submit
            try {
                val result = r.sendText(text)
                _state.update {
                    if (result == null) it.copy(
                        fieldText = null,
                        error = str(R.string.err_no_field),
                    ) else it.copy(fieldText = result)
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                val message = friendlyError(e)
                _state.update { it.copy(error = message) }
            }
        }
    }

    fun clearText() {
        link.submit {
            val r = remote ?: return@submit
            try {
                val result = r.sendText("", clearPrevious = true)
                _state.update { it.copy(fieldText = result) }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                val message = friendlyError(e)
                _state.update { it.copy(error = message) }
            }
        }
    }




    // ----------------------------------------------------------------- demo

    /**
     * Opens the remote screen against a fake Apple TV, so the app can be
     * explored (or reviewed) with no TV on the network. Taps do nothing
     * except what is purely local: play/pause, the scrubber and mute.
     */
    fun startDemo() {
        closeSession()
        demo = true
        val device = AppleTvDevice("Demo Apple TV", "0.0.0.0", 0, "AppleTV14,1", "puck-demo")
        val apps = listOf(
            "TV" to "com.apple.TVWatchList", "App Store" to "com.apple.TVAppStore",
            "Music" to "com.apple.TVMusic", "Photos" to "com.apple.TVPhotos",
            "Settings" to "com.apple.TVSettings", "Podcasts" to "com.apple.podcasts",
            "Search" to "com.apple.TVSearch", "Arcade" to "com.apple.Arcade",
        ).map { AppInfo(it.first, it.second) }
        val playing = NowPlaying(
            title = "Demo Track", artist = "Puck", appName = "Music",
            playbackState = PlaybackState.PLAYING, duration = 214.0, elapsedTime = 83.0,
        )
        _state.update {
            it.copy(
                screen = Screen.Remote(device),
                apps = apps,
                capabilities = MediaCapabilities(play = true, pause = true, nextTrack = true, previousTrack = true, volume = true),
                volume = 0.5,
                airplayPaired = true,
                error = null,
            ).withNowPlaying(playing)
        }
    }

    private fun toggleDemoPlayback() = _state.update { s ->
        val np = s.nowPlaying ?: return@update s
        val nowPlaying = np.playbackState != PlaybackState.PLAYING
        s.copy(
            nowPlaying = np.copy(playbackState = if (nowPlaying) PlaybackState.PLAYING else PlaybackState.PAUSED),
            playhead = s.positionNow(),
            playheadAt = SystemClock.elapsedRealtime(),
            playheadAdvancing = nowPlaying,
        )
    }

    // ------------------------------------------------------- add by address

    /**
     * Adds an Apple TV by IP address or hostname, for networks where multicast
     * discovery cannot see it. The TV is asked directly for its port, model
     * and identifier (see [UnicastMdns]); on success it joins the list and the
     * normal pair-or-connect flow starts.
     */
    fun addDeviceByAddress(input: String) {
        val host = input.trim()
        if (!UnicastMdns.isValidHost(host)) {
            _state.update { it.copy(error = str(R.string.add_address_invalid)) }
            return
        }
        _state.update { it.copy(busy = true, error = null) }
        netScope.launch {
            val device = runCatching { UnicastMdns.lookup(host) }.getOrNull()
            _state.update { it.copy(busy = false) }
            if (device == null) {
                _state.update { it.copy(error = str(R.string.add_address_failed, host)) }
                return@launch
            }
            onDeviceResolved(device)
            select(store.applyDisplayName(device))
        }
    }

    fun loadApps() {
        val r = remote ?: return
        link.launch {
            val apps = runCatching { r.listApps() }.getOrDefault(emptyList())
            ensureActive()
            _state.update { it.copy(apps = apps) }
        }
    }

    fun launchApp(bundleId: String) = command { launchApp(bundleId) }

    /** Seek relative to the current position; negative rewinds. */
    /** Long enough for tvOS to read a hold rather than a tap. */
    private val HOLD_MS = 1000L

    fun skip(seconds: Double) {
        nudgePlayhead(seconds)
        command { skipBy(seconds) }
    }

    /** Previous/next track, for the Now Playing card's skip buttons. */
    fun skipToPrevious() = command { previousTrack() }
    fun skipToNext() = command { nextTrack() }

    /**
     * Seek to an absolute position. Companion Link only offers a relative
     * skip, so this asks for the difference from where the playhead is
     * believed to be.
     */
    fun seekTo(seconds: Double) {
        val current = _state.value.positionNow() ?: return
        skip(seconds - current)
    }

    /**
     * Move the local anchor immediately, so the scrubber follows the finger
     * instead of snapping back until the device reports the new position.
     */
    private fun nudgePlayhead(seconds: Double) = _state.update { s ->
        val from = s.positionNow() ?: return@update s
        // Only META_ELAPSED is sanity-checked on the way in, so a duration
        // that is negative or NaN reaches here intact and would make coerceIn
        // throw on its own arguments.
        val limit = s.nowPlaying?.duration?.takeIf { it.isFinite() && it > 0 }
            ?: Double.MAX_VALUE
        s.copy(
            playhead = (from + seconds).coerceIn(0.0, limit),
            playheadAt = SystemClock.elapsedRealtime(),
        )
    }

    override fun onCleared() {
        // The notification outlives neither the connection nor this view model,
        // which owns it, so both go at once.
        NotificationBridge.handleCommands(null)
        NotificationBridge.publish(null)
        notificationRunning = false
        keyboardPrompt = null
        KeyboardNotification.hide(getApplication())
        runCatching { closeSession() }
        closePairing()
        closeAirPlayPairing()
        netScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        super.onCleared()
    }
}
