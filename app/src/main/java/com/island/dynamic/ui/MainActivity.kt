package com.island.dynamic.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.island.dynamic.data.AppEntry
import com.island.dynamic.data.AppIndex
import com.island.dynamic.data.IdleStyle
import com.island.dynamic.data.IslandConfig
import com.island.dynamic.data.IslandSettings
import com.island.dynamic.data.SearchEngine
import com.island.dynamic.service.IslandAccessibilityService
import com.island.dynamic.service.NotificationService
import com.island.dynamic.util.CameraCutout
import kotlin.math.roundToInt

private val Bg = Color(0xFF000000)
private val Card = Color(0xFF1C1C1E)
private val Accent = Color(0xFF0A84FF)
private val Green = Color(0xFF30D158)
private val Secondary = Color(0xFF8E8E93)
private val Hairline = Color(0xFF38383A)

private enum class Page(val title: String) {
    Home("Dynamic Island"),
    Camera("Camera & Position"),
    Motion("Look & Motion"),
    Activities("Live Activities"),
    Lock("Lock Screen & Face ID"),
    Search("Search"),
    Apps("Apps"),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Card)) {
                Box(Modifier.fillMaxSize().background(Bg)) { SettingsApp() }
            }
        }
    }
}

private fun set(transform: (IslandConfig) -> IslandConfig) = IslandSettings.update(transform)

@Composable
private fun SettingsApp() {
    var page by rememberSaveable { mutableStateOf(Page.Home) }
    BackHandler(enabled = page != Page.Home) { page = Page.Home }
    val config by IslandSettings.config.collectAsState()

    AnimatedContent(
        targetState = page,
        transitionSpec = {
            if (targetState != Page.Home) {
                (slideInHorizontally { it } + fadeIn()).togetherWith(slideOutHorizontally { -it / 3 } + fadeOut())
            } else {
                (slideInHorizontally { -it / 3 } + fadeIn()).togetherWith(slideOutHorizontally { it } + fadeOut())
            }
        },
        label = "page",
    ) { p ->
        if (p == Page.Apps) {
            AppsPage(config) { page = Page.Home }
        } else {
            Column(
                Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(Modifier.height(52.dp)) // keep clear of the island itself
                if (p == Page.Home) {
                    Text(p.title, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Live activities that grow out of your camera.",
                        color = Secondary, fontSize = 15.sp,
                    )
                } else {
                    PageHeader(p.title) { page = Page.Home }
                }
                when (p) {
                    Page.Home -> HomePage(config) { page = it }
                    Page.Camera -> CameraPage(config)
                    Page.Motion -> MotionPage(config)
                    Page.Activities -> ActivitiesPage(config)
                    Page.Lock -> LockPage(config)
                    Page.Search -> SearchPage(config)
                    Page.Apps -> Unit
                }
                Spacer(Modifier.height(48.dp))
            }
        }
    }
}

// ------------------------------------------------------------------ pages

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomePage(config: IslandConfig, open: (Page) -> Unit) {
    val context = LocalContext.current
    var a11y by remember { mutableStateOf(false) }
    var listener by remember { mutableStateOf(false) }
    var bluetooth by remember { mutableStateOf(true) }
    val btLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { bluetooth = it }
    LifecycleResumeEffect(Unit) {
        a11y = isAccessibilityEnabled(context)
        listener = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        bluetooth = Build.VERSION.SDK_INT < 31 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        onPauseOrDispose { }
    }

    Section("Setup")
    Group {
        PermissionRow("Island overlay", "Draws the island around your camera.", a11y) {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        if (!a11y && Build.VERSION.SDK_INT >= 33) {
            Text(
                "Greyed out? Android blocks this for apps installed outside the Play Store. Open App info → ⋮ → \"Allow restricted settings\", then try again.",
                color = Secondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp),
            )
            TextButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
            }, modifier = Modifier.padding(start = 6.dp)) { Text("Open App info") }
        }
        Divider()
        PermissionRow("Notifications & media", "Music, calls, timers, navigation and alerts.", listener) {
            val intent = if (Build.VERSION.SDK_INT >= 30) {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(context, NotificationService::class.java).flattenToString(),
                )
            } else Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            runCatching { context.startActivity(intent) }
                .onFailure { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }
        if (Build.VERSION.SDK_INT >= 31) {
            Divider()
            PermissionRow("Nearby devices", "Names and battery of Bluetooth headphones.", bluetooth) {
                btLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }
        Divider()
        ToggleRow("Show Dynamic Island", config.enabled) { v -> set { it.copy(enabled = v) } }
    }

    Section("Try it")
    Group {
        Text(
            "Swipe down from the camera to search. Long-press or swipe down on an activity to expand it, swipe sideways to switch between activities, tap the small circle to swap. Swipe up or tap outside to close.",
            color = Secondary, fontSize = 13.sp, modifier = Modifier.padding(16.dp),
        )
        FlowRow(
            Modifier.padding(start = 12.dp, end = 12.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DemoButton("Music") { Demo.music(context) }
            DemoButton("Incoming call") { Demo.incomingCall() }
            DemoButton("Timer") { Demo.timer(context) }
            DemoButton("Navigation") { Demo.navigation(context) }
            DemoButton("Download") { Demo.download(context) }
            DemoButton("Notification") { Demo.notification(context) }
            DemoButton("Face ID unlock") { Demo.unlock() }
            DemoButton("Lock") { Demo.lock() }
            DemoButton("Search") { Demo.search() }
            DemoButton("AirPods") { Demo.bluetooth() }
            DemoButton("Charging") { Demo.charging(context) }
            DemoButton("Silent") { Demo.silent() }
            DemoButton("Focus") { Demo.focus() }
            DemoButton("Low battery") { Demo.lowBattery() }
            DemoButton("Clear all") { Demo.clear() }
        }
    }

    Section("Settings")
    Group {
        NavRow(Icons.Rounded.CameraAlt, Color(0xFF0A84FF), Page.Camera.title) { open(Page.Camera) }
        Divider(inset = 60)
        NavRow(Icons.Rounded.Tune, Color(0xFF5E5CE6), Page.Motion.title) { open(Page.Motion) }
        Divider(inset = 60)
        NavRow(Icons.Rounded.Bolt, Color(0xFFFF9F0A), Page.Activities.title) { open(Page.Activities) }
        Divider(inset = 60)
        NavRow(Icons.Rounded.Face, Color(0xFF30D158), Page.Lock.title) { open(Page.Lock) }
        Divider(inset = 60)
        NavRow(Icons.Rounded.Search, Color(0xFF8E8E93), Page.Search.title) { open(Page.Search) }
        Divider(inset = 60)
        NavRow(Icons.Rounded.Apps, Color(0xFFFF375F), Page.Apps.title, value = if (config.blockedApps.isEmpty()) "All" else "${config.blockedApps.size} hidden") { open(Page.Apps) }
    }
    Footer("Island never reads your screen and has no internet access. Everything stays on the phone.")
}

@Composable
private fun CameraPage(config: IslandConfig) {
    val context = LocalContext.current
    val screen = remember { CameraCutout.screen(context) }
    val hole = screen.hole

    Section("Camera")
    Group {
        ToggleRow("Follow camera automatically", config.autoAlign) { v -> set { it.copy(autoAlign = v) } }
        Footer(
            if (hole != null) "Found your camera: ${hole.diameterDp.roundToInt()} dp wide, ${hole.centerYDp.roundToInt()} dp from the top, " +
                "${(hole.centerXDp - screen.widthDp / 2).roundToInt()} dp from centre."
            else "No camera cutout reported by this phone. Turn this off and place it by hand.",
            inside = true,
        )
        if (config.autoAlign && hole != null) {
            Divider()
            SliderRow("Nudge left / right", config.nudgeXDp, -20f..20f) { v -> set { it.copy(nudgeXDp = v) } }
            SliderRow("Nudge up / down", config.nudgeYDp, -20f..20f) { v -> set { it.copy(nudgeYDp = v) } }
        } else {
            Divider()
            SliderRow("Camera size", config.holeSizeDp, 8f..60f) { v -> set { it.copy(holeSizeDp = v) } }
            SliderRow("From top", config.holeYDp, 4f..80f) { v -> set { it.copy(holeYDp = v) } }
            SliderRow("Left / right", config.holeXDp, -180f..180f) { v -> set { it.copy(holeXDp = v) } }
        }
    }

    Section("When nothing is happening")
    Group {
        Segmented(
            listOf("Hidden in camera", "Black pill"),
            if (config.idleStyle == IdleStyle.Camera) 0 else 1,
        ) { i -> set { it.copy(idleStyle = if (i == 0) IdleStyle.Camera else IdleStyle.Pill) } }
        if (config.idleStyle == IdleStyle.Camera) {
            SliderRow("Ring around lens", config.holePaddingDp, 0f..8f) { v -> set { it.copy(holePaddingDp = v) } }
        } else {
            SliderRow("Pill width", config.idlePillWidthDp, 60f..200f) { v -> set { it.copy(idlePillWidthDp = v) } }
        }
    }

    Section("Size")
    Group {
        SliderRow("Height", config.pillHeightDp, 24f..56f) { v -> set { it.copy(pillHeightDp = v) } }
        SliderRow("Compact width", config.compactWidthDp, 120f..340f) { v -> set { it.copy(compactWidthDp = v) } }
        SliderRow("Open width", config.openWidthDp, 220f..440f) { v -> set { it.copy(openWidthDp = v) } }
        Footer("Open views are only as tall as they need to be to clear your camera.", inside = true)
        TextButton(onClick = { set { IslandConfig(enabled = it.enabled, blockedApps = it.blockedApps) } }, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)) {
            Text("Reset everything to defaults")
        }
    }
    Footer("Tip: start a demo (Music works well) and move the sliders. The island updates live.")
}

@Composable
private fun MotionPage(config: IslandConfig) {
    val context = LocalContext.current
    Section("Animation")
    Group {
        SliderRow("Bounce", config.bounce * 100, 0f..100f, unit = "%") { v -> set { it.copy(bounce = v / 100f) } }
        SliderRow("Speed", config.speed * 100, 0f..100f, unit = "%") { v -> set { it.copy(speed = v / 100f) } }
        TextButton(onClick = { Demo.charging(context) }, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)) { Text("Preview") }
    }
    Section("Timing")
    Group {
        SliderRow("Notification on screen", config.notificationSeconds, 2f..10f, unit = "s") { v -> set { it.copy(notificationSeconds = v) } }
        SliderRow("Expanded view closes after", config.autoCollapseSeconds, 0f..30f, unit = "s") { v -> set { it.copy(autoCollapseSeconds = v) } }
        Footer("0 s keeps it open until you swipe it up or tap outside.", inside = true)
    }
    Section("Behaviour")
    Group {
        ToggleRow("Haptics", config.haptics) { v -> set { it.copy(haptics = v) } }
        Divider()
        ToggleRow("Hide in landscape", config.hideInLandscape) { v -> set { it.copy(hideInLandscape = v) } }
        Divider()
        ToggleRow("Hide the app you're using", config.hideForegroundApp) { v -> set { it.copy(hideForegroundApp = v) } }
        Footer("Like iOS: while you're in Spotify, Spotify's activity steps aside.", inside = true)
    }
}

@Composable
private fun ActivitiesPage(config: IslandConfig) {
    Section("Live activities")
    Group {
        ToggleRow("Now playing", config.showMedia) { v -> set { it.copy(showMedia = v) } }
        Divider()
        ToggleRow("Calls", config.showCalls) { v -> set { it.copy(showCalls = v) } }
        Divider()
        ToggleRow("Timers & stopwatches", config.showTimers) { v -> set { it.copy(showTimers = v) } }
        Divider()
        ToggleRow("Navigation", config.showNavigation) { v -> set { it.copy(showNavigation = v) } }
        Divider()
        ToggleRow("Downloads & progress", config.showProgress) { v -> set { it.copy(showProgress = v) } }
        Divider()
        ToggleRow("Other ongoing apps", config.showOtherOngoing) { v -> set { it.copy(showOtherOngoing = v) } }
    }
    Footer("Works with any app that shows an ongoing notification: Google Maps, Clock, Uber, delivery apps, recorders, downloads… Up to two show at once; expand and swipe sideways to see the rest.")

    Section("Alerts")
    Group {
        ToggleRow("Notifications", config.showNotifications) { v -> set { it.copy(showNotifications = v) } }
        Divider()
        ToggleRow("Hide previews when locked", config.hidePreviewsWhenLocked) { v -> set { it.copy(hidePreviewsWhenLocked = v) } }
        Divider()
        ToggleRow("Charging", config.showCharging) { v -> set { it.copy(showCharging = v) } }
        Divider()
        ToggleRow("Low battery", config.showLowBattery) { v -> set { it.copy(showLowBattery = v) } }
        Divider()
        ToggleRow("Silent / vibrate", config.showSilent) { v -> set { it.copy(showSilent = v) } }
        Divider()
        ToggleRow("Bluetooth devices", config.showBluetooth) { v -> set { it.copy(showBluetooth = v) } }
        Divider()
        ToggleRow("Do Not Disturb", config.showFocus) { v -> set { it.copy(showFocus = v) } }
    }
}

@Composable
private fun LockPage(config: IslandConfig) {
    val context = LocalContext.current
    val photo by IslandSettings.photo.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) IslandSettings.setPhoto(context, uri)
    }

    Section("Lock & unlock")
    Group {
        ToggleRow("Show lock and unlock", config.showLockUnlock) { v -> set { it.copy(showLockUnlock = v) } }
        Divider()
        ToggleRow("Face ID animation", config.faceIdAnimation) { v -> set { it.copy(faceIdAnimation = v) } }
        Footer(
            "When the screen turns on locked, the island scans like Face ID; when you unlock (fingerprint, face or PIN) it turns into a checkmark. It's an animation only. Your phone's own lock does the real unlocking.",
            inside = true,
        )
    }

    Section("After unlocking, show")
    Group {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            val image = remember(photo) { photo?.asImageBitmap() }
            Box(Modifier.size(64.dp).clip(CircleShape).background(Hairline), contentAlignment = Alignment.Center) {
                if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(Icons.Rounded.Face, null, tint = Secondary, modifier = Modifier.size(34.dp))
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Button(onClick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text(if (photo == null) "Choose photo" else "Change photo") }
                if (photo != null) TextButton(onClick = { IslandSettings.clearPhoto() }) { Text("Remove") }
            }
        }
        Divider()
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Name", color = Color.White, fontSize = 17.sp, modifier = Modifier.width(80.dp))
            Box(Modifier.weight(1f)) {
                if (config.profileName.isEmpty()) Text("Shows \"Welcome back\"", color = Secondary, fontSize = 17.sp)
                BasicTextField(
                    value = config.profileName,
                    onValueChange = { v -> set { it.copy(profileName = v.take(24)) } },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
                    cursorBrush = SolidColor(Accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
    Section("Try it")
    Group {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DemoButton("Face ID unlock") { Demo.unlock() }
            DemoButton("Lock") { Demo.lock() }
        }
    }
}

@Composable
private fun SearchPage(config: IslandConfig) {
    Section("Swipe down from the camera")
    Group {
        ToggleRow("Search", config.searchEnabled) { v -> set { it.copy(searchEnabled = v) } }
        Footer("Swipe down on the camera (or long-press it) to open search. Press Back or tap outside to close.", inside = true)
    }
    Section("Search engine")
    Group {
        Segmented(SearchEngine.entries.map { it.label }, config.searchEngine.ordinal) { i ->
            set { it.copy(searchEngine = SearchEngine.entries[i]) }
        }
    }
    Section("Results")
    Group {
        ToggleRow("Apps", config.searchApps) { v -> set { it.copy(searchApps = v) } }
        Divider()
        ToggleRow("Settings shortcuts", config.searchSettings) { v -> set { it.copy(searchSettings = v) } }
        Divider()
        ToggleRow("Calculator", config.searchCalculator) { v -> set { it.copy(searchCalculator = v) } }
        Divider()
        ToggleRow("Web search", config.searchWeb) { v -> set { it.copy(searchWeb = v) } }
    }
    Group(top = 16) {
        Row(Modifier.padding(12.dp)) { DemoButton("Open search now") { Demo.search() } }
    }
}

@Composable
private fun AppsPage(config: IslandConfig, back: () -> Unit) {
    val context = LocalContext.current
    val apps by AppIndex.apps.collectAsState()
    var filter by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { AppIndex.refresh(context) }
    val shown = remember(apps, filter) { apps.filter { it.label.contains(filter, ignoreCase = true) }.distinctBy { it.packageName } }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(52.dp))
        PageHeader(Page.Apps.title, back)
        Footer("Turn an app off to keep its music, activities and notifications out of the island.")
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp).height(40.dp).clip(RoundedCornerShape(12.dp))
                .background(Card).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = Secondary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (filter.isEmpty()) Text("Search apps", color = Secondary, fontSize = 16.sp)
                BasicTextField(
                    value = filter, onValueChange = { filter = it }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(Accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        LazyColumn(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(Card)) {
            items(shown, key = { it.packageName }) { app ->
                AppRow(app, app.packageName !in config.blockedApps) { allowed ->
                    set { c -> c.copy(blockedApps = if (allowed) c.blockedApps - app.packageName else c.blockedApps + app.packageName) }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ building blocks

@Composable
private fun PageHeader(title: String, back: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = back).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.ArrowBackIosNew, null, tint = Accent, modifier = Modifier.size(18.dp))
        Text("Back", color = Accent, fontSize = 17.sp, modifier = Modifier.padding(start = 4.dp))
    }
    Text(title, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun Section(title: String) {
    Text(
        title.uppercase(), color = Secondary, fontSize = 13.sp,
        modifier = Modifier.padding(start = 16.dp, top = 28.dp, bottom = 8.dp),
    )
}

@Composable
private fun Footer(text: String, inside: Boolean = false) {
    Text(
        text, color = Secondary, fontSize = 13.sp,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = if (inside) 0.dp else 8.dp, bottom = if (inside) 12.dp else 0.dp),
    )
}

@Composable
private fun Group(top: Int = 0, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.padding(top = top.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card),
        content = content,
    )
}

@Composable
private fun Divider(inset: Int = 16) {
    Box(Modifier.padding(start = inset.dp).fillMaxWidth().height(0.5.dp).background(Hairline))
}

@Composable
private fun NavRow(icon: ImageVector, tint: Color, title: String, value: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(7.dp)).background(tint), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(19.dp))
        }
        Text(title, color = Color.White, fontSize = 17.sp, modifier = Modifier.weight(1f).padding(start = 14.dp))
        if (value != null) Text(value, color = Secondary, fontSize = 17.sp)
        Icon(Icons.Rounded.ChevronRight, null, tint = Secondary)
    }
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
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 8.dp),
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
private fun SliderRow(
    title: String, value: Float, range: ClosedFloatingPointRange<Float>, unit: String = "dp",
    onChange: (Float) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(Modifier.padding(top = 8.dp)) {
            Text(title, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
            val shown = if (unit == "s") "%.1f".format(value) else value.roundToInt().toString()
            Text("$shown $unit", color = Secondary, fontSize = 15.sp)
        }
        Slider(
            value = value.coerceIn(range), valueRange = range,
            onValueChange = { onChange(if (unit == "s") (it * 2).roundToInt() / 2f else it.roundToInt().toFloat()) },
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Accent),
        )
    }
}

@Composable
private fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(Color(0xFF2C2C2E)).padding(2.dp),
    ) {
        options.forEachIndexed { i, label ->
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(7.dp))
                    .background(if (i == selected) Color(0xFF636366) else Color.Transparent)
                    .clickable { onSelect(i) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = Color.White, fontSize = 14.sp, fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun AppRow(app: AppEntry, allowed: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val icon by produceState<android.graphics.Bitmap?>(null, app.packageName) { value = AppIndex.icon(context, app.packageName) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val image = remember(icon) { icon?.asImageBitmap() }
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(Hairline)) {
            if (image != null) Image(image, null, Modifier.fillMaxSize())
        }
        Text(app.label, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f).padding(start = 12.dp))
        Switch(
            checked = allowed, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Green, checkedThumbColor = Color.White),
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
