package dev.danielclements.puck

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.runtime.remember
import androidx.compose.material.icons.filled.SystemUpdate
import android.content.Context
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler

@Composable
fun SettingsScreen(
    state: UiState,
    vm: RemoteViewModel,
    onRequestLocalNetwork: () -> Unit = {},
) {
    BackHandler { vm.closeSettings() }
    val scheme = MaterialTheme.colorScheme
    val c = Puck.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 14.dp, bottom = 22.dp),
    ) {
        Row(
            modifier = Modifier.height(52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PuckRoundButton(onClick = { vm.closeSettings() }, size = 44.dp, containerColor = c.raised, contentColor = scheme.onSurface) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back), modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.settings_title), style = PuckText.screenTitle, color = scheme.onBackground)
        }

        Spacer(Modifier.height(24.dp))
        SectionLabel(stringResource(R.string.settings_section_control))
        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(c.tray)
                .padding(6.dp),
        ) {
            SwitchRow(
                icon = Icons.Default.Vibration,
                title = stringResource(R.string.settings_haptics),
                subtitle = stringResource(R.string.settings_haptics_desc),
                checked = state.settings.hapticsEnabled,
                onCheckedChange = vm::setHaptics,
            )
            Spacer(Modifier.height(4.dp))
            SwitchRow(
                icon = Icons.Default.VolumeUp,
                title = stringResource(R.string.settings_button_sound),
                subtitle = stringResource(R.string.settings_button_sound_desc),
                checked = state.settings.buttonSoundEnabled,
                onCheckedChange = vm::setButtonSound,
            )
            // Android only lets a notification reply demand an unlock from 12.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Spacer(Modifier.height(4.dp))
                SwitchRow(
                    icon = Icons.Default.Lock,
                    title = stringResource(R.string.settings_unlock_to_type),
                    subtitle = stringResource(R.string.settings_unlock_to_type_desc),
                    checked = state.settings.unlockToType,
                    onCheckedChange = vm::setUnlockToType,
                )
            }
            Spacer(Modifier.height(4.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(c.card)
                    .padding(14.dp, 14.dp, 14.dp, 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.Gamepad)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_remote_style), style = PuckText.rowTitle, color = scheme.onSurface)
                        Text(stringResource(R.string.settings_remote_style_desc), style = PuckText.caption, color = scheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(14.dp))
                PuckSegmentedPicker(
                    options = RemoteStyle.entries.toList(),
                    selected = state.settings.remoteStyle,
                    onSelect = vm::setRemoteStyle,
                    label = { style ->
                        when (style) {
                            RemoteStyle.TRACKPAD -> stringResource(R.string.settings_remote_style_trackpad)
                            RemoteStyle.DPAD -> stringResource(R.string.settings_remote_style_dpad)
                        }
                    },
                )
            }
            Spacer(Modifier.height(4.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(c.card)
                    .padding(14.dp, 14.dp, 14.dp, 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.SwapHoriz)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_controls_side), style = PuckText.rowTitle, color = scheme.onSurface)
                        Text(stringResource(R.string.settings_controls_side_desc), style = PuckText.caption, color = scheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(14.dp))
                PuckSegmentedPicker(
                    options = ControlsSide.entries.toList(),
                    selected = state.settings.controlsSide,
                    onSelect = vm::setControlsSide,
                    label = { side ->
                        when (side) {
                            ControlsSide.LEFT -> stringResource(R.string.settings_controls_side_left)
                            ControlsSide.RIGHT -> stringResource(R.string.settings_controls_side_right)
                        }
                    },
                )
            }
            if (state.settings.remoteStyle == RemoteStyle.TRACKPAD) {
            Spacer(Modifier.height(4.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(c.card)
                    .padding(14.dp, 14.dp, 14.dp, 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.TouchApp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_sensitivity), style = PuckText.rowTitle, color = scheme.onSurface)
                        Text(stringResource(R.string.settings_sensitivity_desc), style = PuckText.caption, color = scheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(14.dp))
                PuckSegmentedPicker(
                    options = TouchSensitivity.entries.toList(),
                    selected = state.settings.sensitivity,
                    onSelect = vm::setSensitivity,
                    label = { level ->
                        when (level) {
                            TouchSensitivity.LOW -> stringResource(R.string.settings_sensitivity_low)
                            TouchSensitivity.MEDIUM -> stringResource(R.string.settings_sensitivity_medium)
                            TouchSensitivity.HIGH -> stringResource(R.string.settings_sensitivity_high)
                        }
                    },
                )
            }
            }
        }

        Spacer(Modifier.height(24.dp))
        SectionLabel(stringResource(R.string.settings_section_devices))
        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(c.tray)
                .padding(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(c.card)
                    .clickable { vm.openManageDevices() }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Tv, contentDescription = null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_manage_devices), style = PuckText.rowTitle, color = scheme.onSurface)
                    Text(
                        stringResource(R.string.settings_manage_devices_desc, state.managedDevices.size),
                        style = PuckText.caption,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = scheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(4.dp))
            SwitchRow(
                icon = Icons.AutoMirrored.Filled.Label,
                title = stringResource(R.string.settings_friendly_models),
                subtitle = stringResource(R.string.settings_friendly_models_desc),
                checked = state.settings.friendlyModelNames,
                onCheckedChange = vm::setFriendlyModelNames,
            )
        }

        Spacer(Modifier.height(24.dp))
        SectionLabel(stringResource(R.string.settings_section_about))
        Spacer(Modifier.height(10.dp))
        val context = LocalContext.current
        fun open(url: String) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(c.tray)
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (!state.localNetworkGranted) {
                LinkRow(
                    icon = Icons.Default.Wifi,
                    title = stringResource(R.string.local_net_off_title),
                    subtitle = stringResource(R.string.local_net_off_desc),
                    onClick = onRequestLocalNetwork,
                )
            }
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                LinkRow(
                    icon = Icons.Default.Notifications,
                    title = stringResource(R.string.settings_notifications_off),
                    subtitle = stringResource(R.string.settings_notifications_off_desc),
                ) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
            }
            // Absent when a store installed the app, since the store updates it.
            val offersUpdates = remember { UpdateCheck.isOfferedFor(context.installerPackage()) }
            if (offersUpdates) {
                val update = state.update
                LinkRow(
                    icon = Icons.Default.SystemUpdate,
                    title = stringResource(R.string.settings_updates),
                    subtitle = when (update) {
                        UpdateStatus.Idle -> stringResource(R.string.settings_updates_desc)
                        UpdateStatus.Checking -> stringResource(R.string.settings_updates_checking)
                        UpdateStatus.UpToDate -> stringResource(R.string.settings_updates_current)
                        is UpdateStatus.Available -> stringResource(R.string.settings_updates_available, update.version)
                        UpdateStatus.Failed -> stringResource(R.string.settings_updates_failed)
                    },
                    // The arrow out of the app appears once a tap would leave it.
                    trailing = if (update is UpdateStatus.Available) Icons.AutoMirrored.Filled.OpenInNew else null,
                    // So a screen reader says the result without being asked.
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    if (update is UpdateStatus.Available) open(update.url) else vm.checkForUpdates()
                }
            }
            LinkRow(
                icon = Icons.Default.BugReport,
                title = stringResource(R.string.settings_report),
                subtitle = stringResource(R.string.settings_report_desc),
            ) {
                open(
                    ReportProblem.url(
                        appVersion = BuildConfig.VERSION_NAME,
                        versionCode = BuildConfig.VERSION_CODE,
                        androidRelease = Build.VERSION.RELEASE,
                        sdk = Build.VERSION.SDK_INT,
                        phoneModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                        tvModels = state.managedDevices.mapNotNull { it.model },
                    ),
                )
            }
            LinkRow(
                icon = Icons.Default.PrivacyTip,
                title = stringResource(R.string.settings_privacy),
                subtitle = stringResource(R.string.settings_privacy_desc),
            ) { open(ProjectLinks.PRIVACY) }
            LinkRow(
                icon = Icons.Default.Code,
                title = stringResource(R.string.settings_source),
                subtitle = stringResource(R.string.settings_source_desc),
            ) { open(ProjectLinks.REPO) }
        }

        Spacer(Modifier.height(28.dp))
        Text(
            stringResource(R.string.settings_footer, BuildConfig.VERSION_NAME),
            style = PuckText.caption,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/** The app that installed this one, or null if Android does not say. */
private fun Context.installerPackage(): String? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        packageManager.getInstallSourceInfo(packageName).installingPackageName
    } else {
        @Suppress("DEPRECATION")
        packageManager.getInstallerPackageName(packageName)
    }
}.getOrNull()

@Composable
private fun LinkRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: androidx.compose.ui.graphics.vector.ImageVector? = Icons.AutoMirrored.Filled.OpenInNew,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Puck.colors.card)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = PuckText.rowTitle, color = scheme.onSurface)
            Text(subtitle, style = PuckText.caption, color = scheme.onSurfaceVariant)
        }
        if (trailing != null) {
            Icon(trailing, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SectionLabel(title: String) {
    Text(title, style = PuckText.label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
}

@Composable
private fun IconTile(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Puck.colors.raised),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Puck.colors.card)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = PuckText.rowTitle, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = PuckText.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // The row is the switch to a screen reader; this one is only for the eye and finger.
        PuckSwitch(checked = checked, onCheckedChange = onCheckedChange, modifier = Modifier.clearAndSetSemantics {})
    }
}
