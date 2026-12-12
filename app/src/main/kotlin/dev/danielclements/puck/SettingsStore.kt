package dev.danielclements.puck

import android.content.Context

/** How strongly a drag on the touch pad translates into on-screen movement. */
enum class TouchSensitivity(val multiplier: Float) {
    LOW(0.8f),
    MEDIUM(1.2f),
    HIGH(1.8f),
}

/** Which side the controls sit on when the screen is wide enough for two panes. */
enum class ControlsSide { LEFT, RIGHT }

/** Which control the remote screen's main surface is. */
enum class RemoteStyle { TRACKPAD, DPAD }

data class AppSettings(
    val hapticsEnabled: Boolean = true,
    val buttonSoundEnabled: Boolean = false,
    val sensitivity: TouchSensitivity = TouchSensitivity.MEDIUM,
    val remoteStyle: RemoteStyle = RemoteStyle.TRACKPAD,
    val controlsSide: ControlsSide = ControlsSide.RIGHT,
    /** The first-run "how the pad works" overlay has been dismissed. */
    val padHintSeen: Boolean = false,
    /** List Macs, HomePods and other non-Apple TV devices found on the network. */
    val showOtherDevices: Boolean = false,
    /** Show "Apple TV 4K (3rd gen)" rather than the code, "AppleTV14,1". */
    val friendlyModelNames: Boolean = true,
    /** Ask for the phone to be unlocked before the keyboard notification's reply. */
    val unlockToType: Boolean = false,
)

/** User-facing preferences, separate from [CredentialStore]'s per-device data. */
class SettingsStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load(): AppSettings = AppSettings(
        hapticsEnabled = prefs.getBoolean(KEY_HAPTICS, true),
        buttonSoundEnabled = prefs.getBoolean(KEY_SOUND, false),
        sensitivity = prefs.getString(KEY_SENSITIVITY, null)
            ?.let { saved -> TouchSensitivity.entries.firstOrNull { it.name == saved } }
            ?: TouchSensitivity.MEDIUM,
        remoteStyle = prefs.getString(KEY_REMOTE_STYLE, null)
            ?.let { saved -> RemoteStyle.entries.firstOrNull { it.name == saved } }
            ?: RemoteStyle.TRACKPAD,
        controlsSide = prefs.getString(KEY_CONTROLS_SIDE, null)
            ?.let { saved -> ControlsSide.entries.firstOrNull { it.name == saved } }
            ?: ControlsSide.RIGHT,
        padHintSeen = prefs.getBoolean(KEY_PAD_HINT_SEEN, false),
        showOtherDevices = prefs.getBoolean(KEY_SHOW_OTHERS, false),
        friendlyModelNames = prefs.getBoolean(KEY_FRIENDLY_MODELS, true),
        unlockToType = prefs.getBoolean(KEY_UNLOCK_TO_TYPE, false),
    )

    fun setHaptics(enabled: Boolean) = prefs.edit().putBoolean(KEY_HAPTICS, enabled).apply()

    fun setButtonSound(enabled: Boolean) = prefs.edit().putBoolean(KEY_SOUND, enabled).apply()

    fun setSensitivity(value: TouchSensitivity) =
        prefs.edit().putString(KEY_SENSITIVITY, value.name).apply()

    fun setRemoteStyle(value: RemoteStyle) =
        prefs.edit().putString(KEY_REMOTE_STYLE, value.name).apply()

    fun setUnlockToType(enabled: Boolean) =
        prefs.edit().putBoolean(KEY_UNLOCK_TO_TYPE, enabled).apply()

    fun setPadHintSeen() = prefs.edit().putBoolean(KEY_PAD_HINT_SEEN, true).apply()

    fun setShowOtherDevices(enabled: Boolean) =
        prefs.edit().putBoolean(KEY_SHOW_OTHERS, enabled).apply()

    fun setFriendlyModelNames(enabled: Boolean) =
        prefs.edit().putBoolean(KEY_FRIENDLY_MODELS, enabled).apply()

    /** Whether the up-front "why these permissions" dialog has been shown. */
    fun permissionsExplained(): Boolean = prefs.getBoolean(KEY_PERMS_EXPLAINED, false)

    fun setPermissionsExplained() = prefs.edit().putBoolean(KEY_PERMS_EXPLAINED, true).apply()

    /** Whether the runtime local-network prompt has already been launched once. */
    fun localNetworkRequested(): Boolean = prefs.getBoolean(KEY_LOCAL_NET_REQUESTED, false)

    fun setLocalNetworkRequested() = prefs.edit().putBoolean(KEY_LOCAL_NET_REQUESTED, true).apply()

    fun setControlsSide(value: ControlsSide) =
        prefs.edit().putString(KEY_CONTROLS_SIDE, value.name).apply()

    companion object {
        private const val KEY_HAPTICS = "haptics_enabled"
        private const val KEY_SOUND = "button_sound_enabled"
        private const val KEY_SENSITIVITY = "sensitivity"
        private const val KEY_REMOTE_STYLE = "remote_style"
        private const val KEY_CONTROLS_SIDE = "controls_side"
        private const val KEY_SHOW_OTHERS = "show_other_devices"
        private const val KEY_FRIENDLY_MODELS = "friendly_model_names"
        private const val KEY_UNLOCK_TO_TYPE = "unlock_to_type"
        private const val KEY_PAD_HINT_SEEN = "pad_hint_seen"
        private const val KEY_PERMS_EXPLAINED = "permissions_explained"
        private const val KEY_LOCAL_NET_REQUESTED = "local_network_requested"
    }
}
