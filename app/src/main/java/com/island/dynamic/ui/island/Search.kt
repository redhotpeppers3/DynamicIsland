package com.island.dynamic.ui.island

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.data.AppEntry
import com.island.dynamic.data.AppIndex
import com.island.dynamic.data.IslandConfig
import com.island.dynamic.data.IslandRepository
import com.island.dynamic.ui.MainActivity
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow

sealed interface SearchResult {
    val section: String

    data class App(val app: AppEntry) : SearchResult { override val section: String get() = "Applications" }
    data class Setting(val title: String, val intent: Intent) : SearchResult { override val section: String get() = "Settings" }
    data class Web(val label: String, val url: String) : SearchResult { override val section: String get() = "Web" }
    data class Calc(val expression: String, val result: String) : SearchResult { override val section: String get() = "Calculator" }
}

private data class SettingShortcut(val title: String, val keywords: String, val action: String)

private val SETTINGS = listOf(
    SettingShortcut("Wi-Fi", "wifi wlan internet network", Settings.ACTION_WIFI_SETTINGS),
    SettingShortcut("Bluetooth", "bluetooth headphones airpods pair", Settings.ACTION_BLUETOOTH_SETTINGS),
    SettingShortcut("Display & Brightness", "display brightness screen dark mode", Settings.ACTION_DISPLAY_SETTINGS),
    SettingShortcut("Battery", "battery power saver", Intent.ACTION_POWER_USAGE_SUMMARY),
    SettingShortcut("Sounds & Haptics", "sound volume ringtone vibration", Settings.ACTION_SOUND_SETTINGS),
    SettingShortcut("Location", "location gps", Settings.ACTION_LOCATION_SOURCE_SETTINGS),
    SettingShortcut("Security & Privacy", "security privacy lock fingerprint face", Settings.ACTION_SECURITY_SETTINGS),
    SettingShortcut("Accessibility", "accessibility", Settings.ACTION_ACCESSIBILITY_SETTINGS),
    SettingShortcut("Apps", "apps applications uninstall", Settings.ACTION_APPLICATION_SETTINGS),
    SettingShortcut("Storage", "storage space", Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
    SettingShortcut("Mobile Data", "mobile cellular data roaming sim", Settings.ACTION_DATA_ROAMING_SETTINGS),
    SettingShortcut("Airplane Mode", "airplane flight mode", Settings.ACTION_AIRPLANE_MODE_SETTINGS),
    SettingShortcut("Date & Time", "date time clock", Settings.ACTION_DATE_SETTINGS),
    SettingShortcut("Language", "language keyboard input", Settings.ACTION_LOCALE_SETTINGS),
    SettingShortcut("Notifications", "notifications", "android.settings.NOTIFICATION_SETTINGS"),
    SettingShortcut("Wallpaper", "wallpaper background", Intent.ACTION_SET_WALLPAPER),
    SettingShortcut("Settings", "settings preferences", Settings.ACTION_SETTINGS),
)

object SearchProvider {
    fun search(query: String, apps: List<AppEntry>, cfg: IslandConfig): List<SearchResult> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val out = mutableListOf<SearchResult>()
        if (cfg.searchCalculator) Calculator.evaluate(q)?.let { out += SearchResult.Calc(q, it) }
        if (cfg.searchApps) {
            out += apps.mapNotNull { a -> score(a.label, q)?.let { it to a } }
                .sortedBy { it.first }
                .take(8)
                .map { SearchResult.App(it.second) }
        }
        if (cfg.searchSettings) {
            val lq = q.lowercase()
            out += SETTINGS
                .filter { s -> s.title.lowercase().contains(lq) || s.keywords.split(' ').any { it.startsWith(lq) } }
                .take(4)
                .map { SearchResult.Setting(it.title, Intent(it.action)) }
            if ("island".startsWith(lq) || "dynamic".startsWith(lq)) {
                out += SearchResult.Setting("Island Settings", Intent().setClassName("com.island.dynamic", MainActivity::class.java.name))
            }
        }
        if (cfg.searchWeb) {
            if (!q.contains(' ') && q.contains('.') && q.length > 3 && !q.first().isDigit()) {
                val url = if (q.startsWith("http")) q else "https://$q"
                out += SearchResult.Web("Open $q", url)
            }
            out += SearchResult.Web(
                "Search ${cfg.searchEngine.label} for “$q”",
                cfg.searchEngine.url + URLEncoder.encode(q, "UTF-8"),
            )
        }
        return out
    }

    /** Lower is better; null = no match. */
    private fun score(label: String, q: String): Int? {
        val l = label.lowercase()
        val lq = q.lowercase()
        return when {
            l == lq -> 0
            l.startsWith(lq) -> 1
            l.split(' ', '-', '.').any { it.startsWith(lq) } -> 2
            l.contains(lq) -> 3
            l.split(' ').mapNotNull { it.firstOrNull() }.joinToString("").startsWith(lq) && lq.length > 1 -> 4
            else -> null
        }
    }
}

/** Small expression calculator: + - * / % ^ and brackets, like Spotlight's. */
object Calculator {
    fun evaluate(input: String): String? {
        val s = input.replace('×', '*').replace('÷', '/').replace('x', '*').replace(',', '.').replace(" ", "")
        if (s.length < 3 || s.none { it.isDigit() }) return null
        if (s.drop(1).none { it in "+-*/^%" }) return null
        if (!s.all { it.isDigit() || it in "+-*/^%.()" }) return null
        return try {
            val p = Parser(s)
            val v = p.expr()
            if (p.pos != s.length || v.isNaN() || v.isInfinite()) null else format(v)
        } catch (e: Exception) {
            null
        }
    }

    private fun format(v: Double): String =
        if (v == floor(v) && abs(v) < 1e15) v.toLong().toString()
        else BigDecimal(v).setScale(8, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    private class Parser(val s: String) {
        var pos = 0
        private fun peek(): Char? = s.getOrNull(pos)

        fun expr(): Double {
            var v = term()
            while (peek() == '+' || peek() == '-') {
                val op = s[pos++]
                val r = term()
                v = if (op == '+') v + r else v - r
            }
            return v
        }

        private fun term(): Double {
            var v = power()
            while (peek() == '*' || peek() == '/' || peek() == '%') {
                val op = s[pos++]
                val r = power()
                v = when (op) { '*' -> v * r; '/' -> v / r; else -> v % r }
            }
            return v
        }

        private fun power(): Double {
            val base = unary()
            if (peek() == '^') { pos++; return base.pow(power()) }
            return base
        }

        private fun unary(): Double = when (peek()) {
            '-' -> { pos++; -unary() }
            '+' -> { pos++; unary() }
            else -> primary()
        }

        private fun primary(): Double {
            if (peek() == '(') {
                pos++
                val v = expr()
                require(peek() == ')')
                pos++
                return v
            }
            val start = pos
            while (peek()?.let { it.isDigit() || it == '.' } == true) pos++
            require(pos > start)
            return s.substring(start, pos).toDouble()
        }
    }
}

// ------------------------------------------------------------------ UI

@Composable
internal fun SearchPanel(m: IslandMetrics, config: IslandConfig, actions: IslandActions) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val apps by AppIndex.apps.collectAsState()
    val recent by IslandRepository.recentPackages.collectAsState()

    LaunchedEffect(Unit) {
        AppIndex.refresh(context)
        delay(200) // let the window become focusable first
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }
    val results = remember(query, apps, config) { SearchProvider.search(query, apps, config) }

    Column(Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = m.pillH + 6.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp)).background(Ios.Fill)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = Ios.Gray, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(6.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) IText("Search", 16.sp, Ios.Gray)
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                        cursorBrush = SolidColor(Ios.Blue),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { results.firstOrNull()?.let(actions::run) }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.Cancel, null, tint = Ios.Gray,
                        modifier = Modifier.size(18.dp).clickable { query = "" },
                    )
                }
            }
            IText(
                "Cancel", 16.sp, Ios.Blue,
                modifier = Modifier.padding(start = 12.dp).clickable { actions.closeSearch() },
            )
        }
        Spacer(Modifier.height(10.dp))

        if (query.isBlank()) {
            IText("SUGGESTIONS", 12.sp, Ios.Gray, FontWeight.SemiBold, Modifier.padding(start = 4.dp, bottom = 8.dp))
            val suggestions = remember(apps, recent) {
                val byPkg = apps.associateBy { it.packageName }
                (recent.mapNotNull { byPkg[it] } + apps).distinctBy { it.packageName }.take(8)
            }
            suggestions.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { app ->
                        Column(
                            Modifier.width(72.dp).clickable { actions.run(SearchResult.App(app)) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            AppIcon(app.packageName, 50.dp)
                            Spacer(Modifier.height(4.dp))
                            IText(app.label, 11.sp, Color.White)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.width(72.dp)) }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                results.forEachIndexed { i, r ->
                    if (i == 0 || results[i - 1].section != r.section) {
                        item(key = "h-${r.section}") {
                            IText(
                                r.section.uppercase(), 12.sp, Ios.Gray, FontWeight.SemiBold,
                                Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp),
                            )
                        }
                    }
                    item(key = "r-$i") { ResultRow(r) { actions.run(r) } }
                }
            }
        }
    }
}

@Composable
private fun AppIcon(packageName: String, size: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    val icon by produceState<android.graphics.Bitmap?>(null, packageName) { value = AppIndex.icon(context, packageName) }
    BitmapIcon(icon, size, size * 0.23f) {
        Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.23f)).background(Ios.Fill2))
    }
}

@Composable
private fun ResultRow(r: SearchResult, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (r) {
            is SearchResult.App -> AppIcon(r.app.packageName, 38.dp)
            is SearchResult.Setting -> GlyphTile(Icons.Rounded.Settings, Color(0xFF8E8E93))
            is SearchResult.Web -> GlyphTile(Icons.Rounded.Public, Ios.Blue)
            is SearchResult.Calc -> GlyphTile(Icons.Rounded.Calculate, Ios.Orange)
        }
        Spacer(Modifier.width(12.dp))
        when (r) {
            is SearchResult.Calc -> Column {
                IText(r.expression, 13.sp, Ios.Gray)
                IText("= ${r.result}", 20.sp, weight = FontWeight.SemiBold)
            }
            is SearchResult.App -> IText(r.app.label, 16.sp)
            is SearchResult.Setting -> IText(r.title, 16.sp)
            is SearchResult.Web -> IText(r.label, 15.sp, maxLines = 2)
        }
    }
}

@Composable
private fun GlyphTile(icon: ImageVector, color: Color) {
    Box(Modifier.size(38.dp).clip(RoundedCornerShape(9.dp)).background(color), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}
