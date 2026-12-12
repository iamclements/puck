package dev.danielclements.puck

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {

    // A home-screen quick-action shortcut for a specific, already-paired
    // Apple TV carries its credential key here, so the app can connect
    // straight to that device instead of showing the device list.
    private val vm: RemoteViewModel by viewModels {
        RemoteViewModel.factory(application, intent?.getStringExtra(EXTRA_DEVICE_KEY))
    }

    // Registered unconditionally: the contract has to be in place before the
    // activity resumes, whether or not this build will ever ask.
    private val requestPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            vm.setLocalNetworkGranted(hasLocalNetworkPermission())
        }

    /** Drives the "why we ask" dialog shown ahead of the system prompts. */
    private var showPermissionExplainer by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        LocalNetwork.start(this)
        val settings = SettingsStore(this)
        val localNetGranted = hasLocalNetworkPermission()
        vm.setLocalNetworkGranted(localNetGranted)

        val pending = neededPermissions()
        showPermissionExplainer = pending.isNotEmpty() && !settings.permissionsExplained()
        // If the explainer was dismissed on an earlier launch (e.g. skipping
        // notifications) and local-network access still has not been requested,
        // ask for local-network access directly — discovery cannot work without it.
        if (!showPermissionExplainer && !localNetGranted && !settings.localNetworkRequested()) {
            launchPermissions(listOf(LOCAL_NETWORK_PERMISSION))
        }
        setContent {
            PuckTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    // Passed explicitly: the default `viewModel()` below would
                    // otherwise resolve its own instance via the activity's
                    // default factory, which knows nothing about directKey.
                    AppRoot(vm, onRequestLocalNetwork = ::requestLocalNetworkPermission)
                    if (showPermissionExplainer) {
                        PermissionExplainer(
                            onContinue = {
                                showPermissionExplainer = false
                                settings.setPermissionsExplained()
                                launchPermissions(neededPermissions())
                            },
                            onSkip = {
                                showPermissionExplainer = false
                                settings.setPermissionsExplained()
                                // Declining notifications must not also skip
                                // local-network access, which the remote needs.
                                if (!hasLocalNetworkPermission()) {
                                    launchPermissions(listOf(LOCAL_NETWORK_PERMISSION))
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.setForeground(true)
    }

    override fun onResume() {
        super.onResume()
        vm.setLocalNetworkGranted(hasLocalNetworkPermission())
    }

    override fun onStop() {
        super.onStop()
        vm.setForeground(false)
    }

    /**
     * While the remote is on screen and the TV can route volume, the phone's
     * volume keys drive the TV's volume instead of the phone's. Key repeats
     * arrive as further ACTION_DOWNs, so holding a key steps continuously.
     */
    // Lint's RestrictedApi check misfires on overriding this specific method:
    // ComponentActivity.dispatchKeyEvent is a normal public override point,
    // not actually restricted to androidx's own library group — a known
    // false positive, not a real access violation.
    @Suppress("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        ) {
            if (vm.handlesVolumeKeys()) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    vm.onVolumeKey(event.keyCode == KeyEvent.KEYCODE_VOLUME_UP)
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * Whether this Android build defines the local-network runtime permission
     * (Android 17, or Android 16 previews/builds with Local Network Protection).
     */
    private fun localNetworkPermissionExists(): Boolean =
        Build.VERSION.SDK_INT >= 36 && runCatching {
            packageManager.getPermissionInfo(LOCAL_NETWORK_PERMISSION, 0)
        }.isSuccess

    private fun hasLocalNetworkPermission(): Boolean =
        !localNetworkPermissionExists() ||
            checkSelfPermission(LOCAL_NETWORK_PERMISSION) == PackageManager.PERMISSION_GRANTED

    private fun launchPermissions(permissions: List<String>) {
        if (permissions.isEmpty()) return
        if (LOCAL_NETWORK_PERMISSION in permissions) {
            SettingsStore(this).setLocalNetworkRequested()
        }
        requestPermissions.launch(permissions.toTypedArray())
    }

    /**
     * Requests local-network access if Android will still show the dialog, or
     * opens the app's system settings page if the user previously chose not to
     * be asked again.
     */
    private fun requestLocalNetworkPermission() {
        if (hasLocalNetworkPermission()) {
            vm.setLocalNetworkGranted(true)
            return
        }
        val settings = SettingsStore(this)
        if (!settings.localNetworkRequested() ||
            shouldShowRequestPermissionRationale(LOCAL_NETWORK_PERMISSION)
        ) {
            launchPermissions(listOf(LOCAL_NETWORK_PERMISSION))
        } else {
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", packageName, null),
                    ),
                )
            }
        }
    }

    /**
     * Runtime permissions this build can still ask for. Notifications are
     * needed from Android 13 or the media controls and keyboard prompt are
     * posted and silently dropped; newer Android versions add a local-network
     * permission (under Nearby devices) for talking to devices on the Wi-Fi.
     */
    private fun neededPermissions(): List<String> = buildList {
        if (!hasLocalNetworkPermission()) add(LOCAL_NETWORK_PERMISSION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) add(Manifest.permission.POST_NOTIFICATIONS)
    }

    /**
     * The activity is single-task, so tapping a shortcut while the app is
     * already running delivers here instead of creating a second instance —
     * route it to the already-live view model rather than relying on a fresh
     * [onCreate].
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_DEVICE_KEY)?.let { vm.connectToKnownKey(it) }
    }

    companion object {
        const val EXTRA_DEVICE_KEY = "dev.danielclements.puck.EXTRA_DEVICE_KEY"

        /** Declared by name: the constant only exists in the API 37 SDK. */
        const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    }
}

@Composable
private fun AppRoot(
    vm: RemoteViewModel = viewModel(),
    onRequestLocalNetwork: () -> Unit = {},
) {
    val state by vm.state.collectAsState()

    Box(modifier = Modifier.fillMaxSize()) {
        when (val screen = state.screen) {
            is Screen.DeviceList -> DeviceListScreen(state, vm, onRequestLocalNetwork)
            is Screen.PinEntry -> PinEntryScreen(screen.device, state, vm)
            is Screen.Remote -> RemoteScreen(screen.device, state, vm)
            is Screen.Settings -> SettingsScreen(state, vm, onRequestLocalNetwork)
            is Screen.ManageDevices -> ManageDevicesScreen(state, vm)
        }
        state.rejectedPairing?.let { device ->
            AlertDialog(
                onDismissRequest = vm::keepPairing,
                title = { Text(stringResource(R.string.rejected_title, device.name)) },
                text = { Text(stringResource(R.string.rejected_body)) },
                confirmButton = {
                    TextButton(onClick = { vm.pairAgain(device) }) { Text(stringResource(R.string.rejected_pair_again)) }
                },
                dismissButton = {
                    TextButton(onClick = vm::keepPairing) { Text(stringResource(R.string.rejected_not_now)) }
                },
            )
        }
    }
}

@Composable
private fun PermissionExplainer(onContinue: () -> Unit, onSkip: () -> Unit) {
    AlertDialog(
        onDismissRequest = onSkip,
        title = { Text(stringResource(R.string.perm_title)) },
        text = { Text(stringResource(R.string.perm_body)) },
        confirmButton = { TextButton(onClick = onContinue) { Text(stringResource(R.string.perm_continue)) } },
        dismissButton = { TextButton(onClick = onSkip) { Text(stringResource(R.string.perm_skip)) } },
    )
}
