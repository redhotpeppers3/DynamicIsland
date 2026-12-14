package com.island.dynamic.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.island.dynamic.data.IslandConfig
import com.island.dynamic.data.IslandSettings
import com.island.dynamic.service.IslandAccessibilityService
import com.island.dynamic.service.NotificationService
import kotlin.math.roundToInt

private val Bg = Color(0xFF000000)
private val Card = Color(0xFF1C1C1E)
private val Accent = Color(0xFF0A84FF)
private val Green = Color(0xFF30D158)
private val Secondary = Color(0xFF8E8E93)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Card)) {
                Box(Modifier.fillMaxSize().background(Bg)) { SettingsScreen(this@MainActivity) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsScreen(activity: Activity) {
    val context = LocalContext.current
    val config by IslandSettings.config.collectAsState()
    var a11y by remember { mutableStateOf(false) }
    var listener by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        a11y = isAccessibilityEnabled(context)
        listener = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        onPauseOrDispose { }
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(56.dp)) // keep clear of the island itself
        Text("Dynamic Island", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text(
            "Live activities around your camera: music, calls, notifications, charging and silent mode.",
            color = Secondary, fontSize = 15.sp,
        )

        Section("Setup")
        Group {
            PermissionRow(
                "Island overlay",
                "Accessibility service that draws the island over the status bar.",
                a11y,
            ) { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            if (!a11y && Build.VERSION.SDK_INT >= 33) {
                Text(
                    "Greyed out? Android blocks this for sideloaded apps. Open App info → ⋮ → \"Allow restricted settings\", then try again.",
                    color = Secondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp),
                )
                TextButton(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    )
                }, modifier = Modifier.padding(start = 6.dp)) { Text("Open App info") }
            }
            Divider()
            PermissionRow(
                "Notifications & media",
                "Needed for now playing, calls and notification alerts.",
                listener,
            ) {
                val intent = if (Build.VERSION.SDK_INT >= 30) {
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                        Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        ComponentName(context, NotificationService::class.java).flattenToString(),
                    )
                } else Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                runCatching { context.startActivity(intent) }
                    .onFailure { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            }
            Divider()
            ToggleRow("Show Dynamic Island", config.enabled) { v -> IslandSettings.update { it.copy(enabled = v) } }
        }

        Section("Try it")
        Group {
            Text(
                "Long-press or swipe down on the island to expand it. Tap to open the app. Swipe up or tap outside to close.",
                color = Secondary, fontSize = 13.sp, modifier = Modifier.padding(16.dp),
            )
            FlowRow(
                Modifier.padding(start = 12.dp, end = 12.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DemoButton("Music") { Demo.music(context) }
                DemoButton("Incoming call") { Demo.incomingCall() }
                DemoButton("Notification") { Demo.notification(context) }
                DemoButton("Charging") { Demo.charging(context) }
                DemoButton("Silent switch") { Demo.silent() }
                DemoButton("Low battery") { Demo.lowBattery() }
                DemoButton("Clear") { Demo.clear() }
            }
        }

        Section("Position & size")
        Group {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Line the island up with your front camera.",
                    color = Secondary, fontSize = 13.sp, modifier = Modifier.weight(1f),
                )
                Button(onClick = {
                    if (!fitToCamera(activity)) {
                        Toast.makeText(context, "No camera cutout reported. Use the sliders.", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Fit to camera") }
            }
            SliderRow("Width", config.widthDp, 70f..220f) { v -> IslandSettings.update { it.copy(widthDp = v) } }
            SliderRow("Height", config.heightDp, 22f..56f) { v -> IslandSettings.update { it.copy(heightDp = v) } }
            SliderRow("From top", config.offsetYDp, 0f..80f) { v -> IslandSettings.update { it.copy(offsetYDp = v) } }
            SliderRow("Horizontal", config.offsetXDp, -180f..180f) { v -> IslandSettings.update { it.copy(offsetXDp = v) } }
            TextButton(
                onClick = { IslandSettings.update { IslandConfig(enabled = it.enabled) } },
                modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
            ) { Text("Reset to defaults") }
        }

        Section("Live activities")
        Group {
            ToggleRow("Now playing", config.showMedia) { v -> IslandSettings.update { it.copy(showMedia = v) } }
            Divider()
            ToggleRow("Notifications", config.showNotifications) { v -> IslandSettings.update { it.copy(showNotifications = v) } }
            Divider()
            ToggleRow("Charging & low battery", config.showCharging) { v -> IslandSettings.update { it.copy(showCharging = v) } }
            Divider()
            ToggleRow("Silent / vibrate switch", config.showSilent) { v -> IslandSettings.update { it.copy(showSilent = v) } }
            Divider()
            ToggleRow("Haptics", config.haptics) { v -> IslandSettings.update { it.copy(haptics = v) } }
            Divider()
            ToggleRow("Hide in landscape", config.hideInLandscape) { v -> IslandSettings.update { it.copy(hideInLandscape = v) } }
        }
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title.uppercase(), color = Secondary, fontSize = 13.sp,
        modifier = Modifier.padding(start = 16.dp, top = 28.dp, bottom = 8.dp),
    )
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card)) { content() }
}

@Composable
private fun Divider() {
    Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(Color(0xFF38383A)))
}

@Composable
private fun PermissionRow(title: String, subtitle: String, granted: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (granted) Green else Color(0xFFFF453A)))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, color = Color.White, fontSize = 17.sp)
            Text(subtitle, color = Secondary, fontSize = 13.sp)
        }
        if (granted) Text("On", color = Green, fontSize = 15.sp)
        else FilledTonalButton(onClick = onClick) { Text("Enable") }
    }
}

@Composable
private fun ToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = Color.White, fontSize = 17.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Green, checkedThumbColor = Color.White),
        )
    }
}

@Composable
private fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row {
            Text(title, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text("${value.roundToInt()} dp", color = Secondary, fontSize = 15.sp)
        }
        Slider(
            value = value, onValueChange = { onChange(it.roundToInt().toFloat()) }, valueRange = range,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Accent),
        )
    }
}

@Composable
private fun DemoButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2C2C2E), contentColor = Color.White),
    ) { Text(label) }
}

private fun isAccessibilityEnabled(context: Context): Boolean {
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?: return false
    val me = ComponentName(context, IslandAccessibilityService::class.java)
    return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
}

/** Centres the island on the punch-hole camera reported by the display cutout. */
private fun fitToCamera(activity: Activity): Boolean {
    val cutout = activity.window.decorView.rootWindowInsets?.displayCutout ?: return false
    val metrics = activity.resources.displayMetrics
    val rect = cutout.boundingRects.firstOrNull { it.top <= metrics.heightPixels / 8 } ?: return false
    val d = metrics.density
    val camH = rect.height() / d
    val camW = rect.width() / d
    val height = (minOf(camH, camW) + 12f).coerceIn(28f, 48f)
    val width = maxOf(height * 3.3f, camW + 56f).coerceIn(80f, 220f)
    val centerY = rect.exactCenterY() / d
    val centerX = rect.exactCenterX() / d - metrics.widthPixels / d / 2f
    IslandSettings.update {
        it.copy(
            widthDp = width.roundToInt().toFloat(),
            heightDp = height.roundToInt().toFloat(),
            offsetYDp = (centerY - height / 2f).coerceAtLeast(0f).roundToInt().toFloat(),
            offsetXDp = centerX.roundToInt().toFloat(),
        )
    }
    return true
}
