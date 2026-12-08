package com.folddesk.os.system

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class NetKind { NONE, WIFI, CELLULAR, OTHER }

/** Live network type and media volume for the taskbar tray. */
data class SystemStatus(val net: NetKind, val volume: Int, val maxVolume: Int) {
    val muted: Boolean get() = volume == 0
}

@Composable
fun rememberSystemStatus(): SystemStatus {
    val context = LocalContext.current
    var net by remember { mutableStateOf(currentNet(context)) }
    DisposableEffect(Unit) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { net = currentNet(context) }
            override fun onLost(network: Network) { net = currentNet(context) }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { net = currentNet(context) }
        }
        val ok = runCatching { cm?.registerDefaultNetworkCallback(cb); true }.getOrDefault(false)
        onDispose { if (ok) runCatching { cm?.unregisterNetworkCallback(cb) } }
    }
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    var vol by remember { mutableIntStateOf(audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0) }
    LaunchedEffect(Unit) {
        // Hardware volume keys change it too; a cheap read every 1.5 s keeps the icon right.
        while (true) { vol = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0; delay(1500) }
    }
    return SystemStatus(net, vol, audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15)
}

fun currentNet(context: Context): NetKind {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return NetKind.NONE
    val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull() ?: return NetKind.NONE
    return when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetKind.WIFI
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetKind.CELLULAR
        else -> NetKind.OTHER
    }
}

fun netIcon(n: NetKind): ImageVector = when (n) {
    NetKind.WIFI, NetKind.OTHER -> Icons.Default.Wifi
    NetKind.CELLULAR -> Icons.Default.SignalCellularAlt
    NetKind.NONE -> Icons.Default.WifiOff
}

fun volumeIcon(muted: Boolean): ImageVector = if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

private fun openSettings(context: Context, vararg actions: String): Boolean = actions.any { a ->
    runCatching { context.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
}

/**
 * Windows 11-style Quick Settings: tiles for Wi-Fi, Bluetooth, airplane mode, battery saver, Do not disturb,
 * plus a working volume slider and a FoldDesk brightness slider. Android doesn't let ordinary apps switch
 * Wi-Fi or Bluetooth directly, so those tiles open Android's own panel for them.
 */
@Composable
fun QuickSettingsPanel(
    status: SystemStatus,
    batteryPct: Int,
    isCharging: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    launchInPopup: (Intent) -> Boolean = { false },
    isDark: Boolean = true,
    onToggleDark: () -> Unit = {}
) {
    val context = LocalContext.current
    val torch = rememberTorch()
    var states by remember { mutableStateOf(readToggles(context)) }
    LaunchedEffect(Unit) { while (true) { states = readToggles(context); delay(1500) } }
    val nm = remember { context.getSystemService(android.app.NotificationManager::class.java) }
    // Settings screens open as a pop-up window over the desktop, so you never leave FoldDesk.
    fun popup(vararg actions: String) {
        val ok = actions.any { a -> launchInPopup(Intent(a)) } || openSettings(context, *actions)
        if (!ok) android.widget.Toast.makeText(context, "This setting isn't available on this phone.", android.widget.Toast.LENGTH_SHORT).show()
    }
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    var vol by remember(status.volume) { mutableFloatStateOf(status.volume.toFloat()) }
    var lastNonZero by remember { mutableIntStateOf(status.volume.coerceAtLeast(status.maxVolume / 3)) }
    val activity = remember { context.findActivity() }
    var bright by remember {
        mutableFloatStateOf(activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: -1f)
    }
    fun setVol(v: Int) {
        val c = v.coerceIn(0, status.maxVolume)
        runCatching { audio?.setStreamVolume(AudioManager.STREAM_MUSIC, c, 0) }
        vol = c.toFloat()
        if (c > 0) lastNonZero = c
    }

    Column(modifier.padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Quick settings", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Close, contentDescription = "Close quick settings", modifier = Modifier.size(18.dp)) }
        }
        Spacer(Modifier.height(8.dp))
        val netLabel = when (status.net) {
            NetKind.WIFI -> "Wi-Fi: connected"
            NetKind.CELLULAR -> "Mobile data"
            NetKind.OTHER -> "Connected"
            NetKind.NONE -> "Not connected"
        }
        val tiles = listOf(
            // Android shows its Wi-Fi panel as a small sheet on top of the desktop (apps can't switch Wi-Fi themselves).
            QsTile(netIcon(status.net), "Wi-Fi", if (states.wifiOn) netLabel else "Off", states.wifiOn) {
                popup(Settings.Panel.ACTION_WIFI, Settings.Panel.ACTION_INTERNET_CONNECTIVITY, Settings.ACTION_WIFI_SETTINGS)
            },
            QsTile(Icons.Default.Bluetooth, "Bluetooth", if (states.bluetoothOn) "On" else "Off", states.bluetoothOn) {
                popup(Settings.ACTION_BLUETOOTH_SETTINGS)
            },
            // Works directly: the camera flash.
            QsTile(Icons.Default.FlashlightOn, "Flashlight", if (torch.on) "On" else if (torch.available) "Off" else "Not available", torch.on) {
                torch.toggle()
            },
            // Works directly once Android's "Do not disturb access" is allowed for FoldDesk.
            QsTile(Icons.Default.DoNotDisturbOn, "Do not disturb", if (states.dndOn) "On" else "Off", states.dndOn) {
                if (nm?.isNotificationPolicyAccessGranted == true) {
                    nm.setInterruptionFilter(
                        if (states.dndOn) android.app.NotificationManager.INTERRUPTION_FILTER_ALL
                        else android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    )
                    states = readToggles(context)
                } else {
                    android.widget.Toast.makeText(context, "Allow FoldDesk OS once, then this switch works from the desktop.", android.widget.Toast.LENGTH_LONG).show()
                    popup(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                }
            },
            // Works directly: FoldDesk's own light/dark look.
            QsTile(Icons.Default.DarkMode, "Dark mode", if (isDark) "On" else "Off", isDark) { onToggleDark() },
            QsTile(Icons.Default.BatterySaver, "Battery saver", if (states.saverOn) "On · $batteryPct%" else "$batteryPct%" + if (isCharging) " · charging" else "", states.saverOn) {
                popup(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            },
            QsTile(Icons.Default.AirplanemodeActive, "Airplane mode", if (states.airplaneOn) "On" else "Off", states.airplaneOn) {
                popup(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            },
            QsTile(Icons.Default.Settings, "All settings", "Pop-up", false) { popup(Settings.ACTION_SETTINGS) }
        )
        tiles.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                row.forEach { t -> QuickTile(t, Modifier.weight(1f)) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 6.dp))
        // Volume (media): mute button + slider, like Windows
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (vol > 0f) setVol(0) else setVol(lastNonZero) }, modifier = Modifier.size(36.dp)) {
                Icon(volumeIcon(vol <= 0f), contentDescription = if (vol <= 0f) "Unmute" else "Mute", modifier = Modifier.size(20.dp))
            }
            Slider(
                value = vol,
                onValueChange = { setVol(it.toInt()) },
                valueRange = 0f..status.maxVolume.toFloat(),
                modifier = Modifier.weight(1f).semantics { contentDescription = "Volume" }
            )
            IconButton(onClick = { popup(Settings.Panel.ACTION_VOLUME, Settings.ACTION_SOUND_SETTINGS) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Tune, contentDescription = "All volumes", modifier = Modifier.size(18.dp))
            }
        }
        // Brightness for FoldDesk's screen (Android needs a special permission to change the whole phone's brightness)
        if (activity != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { Icon(Icons.Default.BrightnessMedium, contentDescription = null, modifier = Modifier.size(20.dp)) }
            Slider(
                value = if (bright < 0f) 0.6f else bright,
                onValueChange = { v ->
                    bright = v.coerceIn(0.05f, 1f)
                    activity.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = bright } }
                },
                modifier = Modifier.weight(1f).semantics { contentDescription = "Brightness" }
            )
            TextButton(onClick = {
                bright = -1f
                activity.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = -1f } }
            }) { Text("Auto", style = MaterialTheme.typography.labelSmall) }
        }
    }
}

private data class Toggles(val wifiOn: Boolean, val bluetoothOn: Boolean, val saverOn: Boolean, val airplaneOn: Boolean, val dndOn: Boolean)

private fun readToggles(context: Context): Toggles {
    val wifi = runCatching { context.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)?.isWifiEnabled == true }.getOrDefault(false)
    val bt = runCatching { context.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.isEnabled == true }.getOrDefault(false)
    val saver = runCatching { context.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true }.getOrDefault(false)
    val airplane = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1 }.getOrDefault(false)
    val dnd = runCatching {
        val f = context.getSystemService(android.app.NotificationManager::class.java)?.currentInterruptionFilter
        f != null && f != android.app.NotificationManager.INTERRUPTION_FILTER_ALL && f != android.app.NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }.getOrDefault(false)
    return Toggles(wifi, bt, saver, airplane, dnd)
}

private class TorchState(val available: Boolean, val on: Boolean, val toggle: () -> Unit)

/** Camera flash as a flashlight (no permission needed). */
@Composable
private fun rememberTorch(): TorchState {
    val context = LocalContext.current
    val cm = remember { context.getSystemService(android.hardware.camera2.CameraManager::class.java) }
    val camId = remember {
        runCatching {
            cm?.cameraIdList?.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }
    var on by remember { mutableStateOf(false) }
    DisposableEffect(camId) {
        val cb = object : android.hardware.camera2.CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { if (cameraId == camId) on = enabled }
        }
        runCatching { cm?.registerTorchCallback(cb, android.os.Handler(android.os.Looper.getMainLooper())) }
        onDispose { runCatching { cm?.unregisterTorchCallback(cb) } }
    }
    return TorchState(camId != null, on) {
        camId?.let { id -> runCatching { cm?.setTorchMode(id, !on) } }
    }
}

private data class QsTile(val icon: ImageVector, val label: String, val sub: String, val on: Boolean, val onClick: () -> Unit)

@Composable
private fun QuickTile(t: QsTile, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (t.on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
            .semantics { contentDescription = t.label }
            .clickable(onClick = t.onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val fg = if (t.on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
        Icon(t.icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(4.dp))
        Text(t.label, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(t.sub, style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

/** Phone notifications section for the notification panel (or a card asking for access). */
@Composable
fun PhoneNotificationsSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var access by remember { mutableStateOf(PhoneNotificationListener.hasAccess(context)) }
    LaunchedEffect(Unit) { while (true) { access = PhoneNotificationListener.hasAccess(context); delay(2000) } }
    val items by PhoneNotificationListener.items.collectAsState()
    val fmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Phone notifications", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            if (access && items.any { it.clearable }) TextButton(onClick = { PhoneNotificationListener.dismissAll() }) { Text("Clear all") }
        }
        if (!access) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer).padding(10.dp)
            ) {
                Text("See your phone's notifications here", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Tap Allow, then turn on FoldDesk OS. They stay on your phone and are never saved. " +
                        "If Android says it's a restricted setting: open App info, tap ⋮ (top right), " +
                        "choose \"Allow restricted settings\", then tap Allow here again.",
                    style = MaterialTheme.typography.bodySmall
                )
                Row {
                    TextButton(onClick = { PhoneNotificationListener.openAccessSettings(context) }) { Text("Allow…") }
                    TextButton(onClick = { PhoneNotificationListener.openAppInfo(context) }) { Text("App info") }
                }
            }
        } else if (items.isEmpty()) {
            Text("No notifications.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
        } else {
            Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                items.forEach { n ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                            .clickable { PhoneNotificationListener.open(context, n) }
                            .padding(start = 10.dp, top = 8.dp, bottom = 8.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("${n.appLabel} · ${fmt.format(Date(n.postedAt)).lowercase()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (n.title.isNotBlank()) Text(n.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (n.text.isNotBlank()) Text(n.text, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        if (n.clearable) IconButton(onClick = { PhoneNotificationListener.dismiss(n.key) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(2.dp))
                    }
                }
            }
        }
    }
}
