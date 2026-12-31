package com.lime.ultralauncher

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.provider.ContactsContract
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val White = Color(0xFFF5F7FF)
private val Soft = Color(0xFFD0DEFF)
private val Cyan = Color(0xFF00E8FF)
private val Violet = Color(0xFFB54AFF)
private val Red = Color(0xFFFF3E4C)
private val Night = Color(0xFF02051C)
private val Glass = RoundedCornerShape(25.dp)

private data class LaunchApp(val title: String, val component: ComponentName, val icon: ImageBitmap)
private data class PhoneStats(val battery: Int?, val used: Long?, val total: Long?, val charging: Boolean = false, val temperatureC: Float? = null)

class MainActivity : ComponentActivity() {
    private var foreground by mutableStateOf(false)
    private var resumeCount by mutableStateOf(0)
    private val homeRoleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        val preferences = getSharedPreferences("ultra", Context.MODE_PRIVATE)
        setContent {
            var cycle by remember { mutableStateOf(preferences.getBoolean("cycle", true)) }
            val apps by produceState<List<LaunchApp>>(emptyList(), resumeCount) {
                value = withContext(Dispatchers.IO) { loadApps() }
            }
            val stats by produceState(PhoneStats(null, null, null), resumeCount, foreground) {
                while (foreground) {
                    value = withContext(Dispatchers.IO) { readStats() }
                    delay(15000)
                }
            }
            val powerSaver = remember(resumeCount) {
                getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
            }
            MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, surface = Color(0xFF11152B))) {
                Launcher(
                    apps, stats, foreground && !powerSaver, cycle,
                    onCycle = { cycle = it; preferences.edit().putBoolean("cycle", it).apply() },
                    launch = { app -> safeStart(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(app.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)) },
                    dial = { safeStart(Intent(Intent.ACTION_DIAL)) },
                    messages = { safeStart(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))) },
                    contacts = { safeStart(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)) },
                    weather = { safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=local+weather"))) },
                    defaultHome = { requestHome() },
                    systemSettings = { safeStart(Intent(Settings.ACTION_SETTINGS)) },
                    privacySettings = { safeStart(Intent(Settings.ACTION_PRIVACY_SETTINGS)) },
                    soundSettings = { safeStart(Intent(Settings.ACTION_SOUND_SETTINGS)) },
                    displaySettings = { safeStart(Intent(Settings.ACTION_DISPLAY_SETTINGS)) },
                    appSettings = { safeStart(Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)) }
                )
            }
            LaunchedEffect(foreground) {
                if (foreground && !preferences.getBoolean("homePrompted", false)) {
                    preferences.edit().putBoolean("homePrompted", true).apply()
                    requestHome()
                }
            }
        }
    }

    override fun onResume() { super.onResume(); resumeCount++; foreground = true }
    override fun onPause() { foreground = false; super.onPause() }

    private fun requestHome() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val role = getSystemService(RoleManager::class.java)
                if (role != null && role.isRoleAvailable(RoleManager.ROLE_HOME)) {
                    if (!role.isRoleHeld(RoleManager.ROLE_HOME)) {
                        homeRoleRequest.launch(role.createRequestRoleIntent(RoleManager.ROLE_HOME))
                    } else {
                        Toast.makeText(this, "Ultra is your default Home app", Toast.LENGTH_SHORT).show()
                    }
                    return
                }
            }
            safeStart(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: Exception) { safeStart(Intent(Settings.ACTION_HOME_SETTINGS)) }
    }

    private fun safeStart(intent: Intent) {
        try { startActivity(intent) }
        catch (_: Exception) { Toast.makeText(this, "No compatible app available", Toast.LENGTH_SHORT).show() }
    }

    @Suppress("DEPRECATION")
    private fun loadApps(): List<LaunchApp> = try {
        packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .mapNotNull { info ->
                try {
                    val activity = info.activityInfo ?: return@mapNotNull null
                    if (activity.packageName == packageName) return@mapNotNull null
                    val drawable = info.loadIcon(packageManager)
                    val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
                    drawable.setBounds(0, 0, 96, 96)
                    drawable.draw(AndroidCanvas(bitmap))
                    LaunchApp(info.loadLabel(packageManager).toString(), ComponentName(activity.packageName, activity.name), bitmap.asImageBitmap())
                } catch (_: Exception) { null }
            }.distinctBy { it.component }.sortedBy { it.title.lowercase(Locale.getDefault()) }
    } catch (_: Exception) { emptyList() }

    private fun readStats(): PhoneStats {
        val battery = runCatching {
            val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra("level", -1) ?: -1
            val scale = intent?.getIntExtra("scale", -1) ?: -1
            if (level >= 0 && scale > 0) (level * 100f / scale).roundToInt().coerceIn(0, 100) else null
        }.getOrNull()
        val disk = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val batteryIntent = runCatching { registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        val plugged = batteryIntent?.getIntExtra("plugged", 0) ?: 0
        val temperature = batteryIntent?.getIntExtra("temperature", -1) ?: -1
        return PhoneStats(battery, disk?.let { it.totalBytes - it.availableBytes }, disk?.totalBytes,
            charging = plugged != 0, temperatureC = if (temperature >= 0) temperature / 10f else null)
    }
}

@Composable
private fun Launcher(
    apps: List<LaunchApp>, stats: PhoneStats, active: Boolean, cycle: Boolean,
    onCycle: (Boolean) -> Unit, launch: (LaunchApp) -> Unit,
    dial: () -> Unit, messages: () -> Unit, contacts: () -> Unit, weather: () -> Unit,
    defaultHome: () -> Unit, systemSettings: () -> Unit,
    privacySettings: () -> Unit, soundSettings: () -> Unit,
    displaySettings: () -> Unit, appSettings: () -> Unit
) {
    var drawer by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var ultraHub by remember { mutableStateOf(false) }
    var lockStudio by remember { mutableStateOf(false) }
    var lockStyle by remember { mutableStateOf("Neon Digital") }
    var spatialHome by remember { mutableStateOf(true) }
    var red by remember { mutableStateOf(false) }
    LaunchedEffect(active, cycle, drawer, settings) {
        red = false
        if (active && cycle && !drawer && !settings) {
            while (true) { delay(2000); red = !red }
        }
    }
    val phase by animateFloatAsState(if (red) 1f else 0f, tween(700), label = "Blue to red")
    val accent = lerp(Cyan, Red, phase)
    val secondary = lerp(Violet, Color(0xFFB00023), phase)
    val now by produceState(Date(), active) {
        while (active) { value = Date(); delay(1000) }
    }
    val locale = Locale.getDefault()
    val clock = remember(now) { SimpleDateFormat("h:mm", locale).format(now) }
    val meridiem = remember(now) { SimpleDateFormat("a", locale).format(now) }
    val date = remember(now) { SimpleDateFormat("EEE, MMM d, yyyy", locale).format(now) }
    val preferred = listOf("com.google.android.youtube", "com.spotify.music", "com.android.vending",
        "com.android.chrome", "com.google.android.gm", "com.google.android.apps.maps",
        "com.google.android.apps.photos", "com.android.camera2")
    val ordered = remember(apps) {
        val chosen = preferred.mapNotNull { pkg -> apps.firstOrNull { it.component.packageName == pkg } }
        (chosen + apps).distinctBy { it.component }
    }
    BackHandler(enabled = drawer) { drawer = false }
    Box(Modifier.fillMaxSize().background(Night)) {
        RibbonWallpaper(phase)
        Crossfade(targetState = drawer, animationSpec = tween(240), label = "Drawer") { open ->
            if (open) {
                AppDrawer(apps, accent, secondary, { drawer = false }, launch)
            } else {
                BoxWithConstraints(
                    Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 13.dp, vertical = 8.dp)
                        .pointerInput(Unit) {
                            var drag = 0f
                            detectVerticalDragGestures(onDragStart = { drag = 0f }, onVerticalDrag = { _, amount -> drag += amount },
                                onDragEnd = { if (drag < -70.dp.toPx()) drawer = true })
                        }
                ) {
                    val compact = maxHeight < 650.dp
                    val availableWidth = maxWidth
                    val iconSize = if (compact) 55.dp else 68.dp
                    val pages = remember(ordered) { ordered.chunked(8) }
                    val pager = rememberPagerState(pageCount = { pages.size.coerceAtLeast(1) })
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                        Column(verticalArrangement = Arrangement.spacedBy(if (compact) 9.dp else 15.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                                Row(
                                    Modifier.clip(CircleShape).background(Color(0xFF080D25).copy(alpha = .92f))
                                        .border(1.dp, accent.copy(alpha = .7f), CircleShape)
                                        .clickable { ultraHub = true }.padding(horizontal = 15.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Icon(if (stats.charging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
                                        null, tint = accent, modifier = Modifier.size(16.dp))
                                    Text(
                                        if (stats.charging) "ULTRA ISLAND • CHARGING" else "ULTRA ISLAND • " + (stats.battery?.let { it.toString() + "% BATTERY" } ?: "READY"),
                                        color = White, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp
                                    )
                                }
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.Bottom) {
                                        Text(clock, style = TextStyle(brush = Brush.horizontalGradient(listOf(accent, secondary)),
                                            fontSize = if (availableWidth < 340.dp) 49.sp else 60.sp,
                                            fontWeight = FontWeight.Bold, letterSpacing = (-3).sp), maxLines = 1)
                                        Text(meridiem, color = secondary, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(start = 3.dp, bottom = 9.dp))
                                    }
                                    Text(date, color = White, fontSize = if (compact) 14.sp else 17.sp, fontWeight = FontWeight.Medium)
                                }
                                Column(glass(Modifier.width(if (availableWidth < 340.dp) 88.dp else 104.dp), accent, secondary)
                                    .padding(vertical = 13.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Filled.BatteryFull, "Battery", tint = Color(0xFF43F598), modifier = Modifier.size(32.dp))
                                    Text(stats.battery?.let { "$it%" } ?: "—", color = White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                                    Text("Battery", color = Soft, fontSize = 12.sp)
                                }
                            }
                            Row(glass(Modifier.fillMaxWidth().clickable(onClick = weather), accent, secondary)
                                .padding(horizontal = 16.dp, vertical = if (compact) 12.dp else 16.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Icon(Icons.Filled.Cloud, null, tint = accent, modifier = Modifier.size(43.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Local weather", color = White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                                    Text("Tap for current forecast", color = Soft, fontSize = 12.sp)
                                }
                                Icon(Icons.Filled.ChevronRight, "Open forecast", tint = White)
                            }
                            val fraction = if (stats.used != null && stats.total != null && stats.total > 0)
                                (stats.used.toDouble() / stats.total).toFloat().coerceIn(0f, 1f) else 0f
                            Row(glass(Modifier.fillMaxWidth(), accent, secondary).padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(Icons.Filled.Storage, "Internal storage", tint = accent, modifier = Modifier.size(29.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(if (stats.used != null && stats.total != null) "${gb(stats.used)} / ${gb(stats.total)}" else "Internal storage",
                                        color = White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                                    Spacer(Modifier.height(6.dp))
                                    Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(Color.White.copy(alpha = .16f))) {
                                        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Brush.horizontalGradient(listOf(accent, secondary))))
                                    }
                                }
                                Text(if (stats.total != null) "${(fraction * 100).roundToInt()}%" else "—", color = accent, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Column {
                            HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth()) { page ->
                                val entries = pages.getOrNull(page).orEmpty()
                                Column(verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 18.dp)) {
                                    repeat(2) { row ->
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                            repeat(4) { col ->
                                                val app = entries.getOrNull(row * 4 + col)
                                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                                    if (app != null) AppTile(app, accent, secondary, iconSize, { launch(app) })
                                                    else Spacer(Modifier.size(iconSize))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), horizontalArrangement = Arrangement.Center) {
                                repeat(pages.size.coerceIn(1, 7)) { index ->
                                    Box(Modifier.padding(horizontal = 3.dp).size(7.dp).clip(CircleShape)
                                        .background(if (index == pager.currentPage.coerceAtMost(6)) White else White.copy(alpha = .3f)))
                                }
                            }
                        }
                        Column(glass(Modifier.fillMaxWidth(), accent, secondary, dock = true).padding(horizontal = 9.dp, vertical = 12.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                DockButton(Icons.Filled.Phone, "Phone", Color(0xFF0DCE69), dial)
                                DockButton(Icons.Filled.Message, "Messages", Color(0xFF058CFF), messages)
                                DockButton(Icons.Filled.Apps, "All apps", secondary, { drawer = true })
                                DockButton(Icons.Filled.Person, "Contacts", Color(0xFF126BFF), contacts)
                                DockButton(Icons.Filled.Settings, "Ultra settings", Color(0xFF526587), { settings = true })
                                DockButton(Icons.Filled.AutoAwesome, "Ultra Hub", secondary, { ultraHub = true })
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 13.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.weight(1f).height(1.dp).background(White.copy(alpha = .62f)))
                                Icon(Icons.Filled.DateRange, null, tint = White, modifier = Modifier.size(18.dp))
                                Text(date, color = White, fontSize = 12.sp, maxLines = 1)
                                Box(Modifier.weight(1f).height(1.dp).background(White.copy(alpha = .62f)))
                            }
                        }
                    }
                }
            }
        }
    }

    if (ultraHub) {
        AlertDialog(
            onDismissRequest = { ultraHub = false },
            title = { Text("Ultra Hub") },
            text = {
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Extra phone tools. Android-controlled features open the relevant system settings.", color = Soft, fontSize = 12.sp)
                    FeatureAction("Notification Island", "Live battery and charging status. Notification content needs a notification-listener service.", Icons.Filled.BatteryChargingFull) { ultraHub = false }
                    FeatureAction("Lock Screen Studio", "Choose a clock preview style. Android still owns the secure lock screen.", Icons.Filled.Lock) { lockStudio = true; ultraHub = false }
                    FeatureAction("Icon Morphing", "Smooth Compose transitions are used when opening the app drawer and pages.", Icons.Filled.AutoAwesome) { ultraHub = false }
                    FeatureAction("Ultra Multitasking", "Open Android app management; recent-task controls remain system-managed.", Icons.Filled.ViewCarousel) { appSettings(); ultraHub = false }
                    FeatureAction("Battery Intelligence", "Live battery state" + (stats.temperatureC?.let { " • " + String.format(Locale.getDefault(), "%.1f°C", it) } ?: "") + (if (stats.charging) " • Charging" else ""), Icons.Filled.BatteryFull) { ultraHub = false }
                    FeatureAction("Sound & Haptics Studio", "Open system sound and vibration controls.", Icons.Filled.GraphicEq) { soundSettings(); ultraHub = false }
                    FeatureAction("Privacy Dashboard", "Review privacy controls and permission access.", Icons.Filled.Security) { privacySettings(); ultraHub = false }
                    FeatureAction("Ultra Desktop Mode", "Open display settings for supported external-display options.", Icons.Filled.DesktopWindows) { displaySettings(); ultraHub = false }
                    FeatureAction("Spatial Home", "Toggle layered depth styling for launcher cards.", Icons.Filled.Layers) { spatialHome = !spatialHome }
                    FeatureAction("Haptic & Sound Studio", "Open system touch and vibration preferences.", Icons.Filled.Vibration) { soundSettings(); ultraHub = false }
                    Text(if (spatialHome) "Spatial depth effects: ON" else "Spatial depth effects: OFF", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            },
            confirmButton = { TextButton(onClick = { ultraHub = false }) { Text("Close") } }
        )
    }
    if (lockStudio) {
        AlertDialog(
            onDismissRequest = { lockStudio = false },
            title = { Text("Lock Screen Studio") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Choose a clock preview style for Ultra. This does not replace Android's secure lock screen.", color = Soft, fontSize = 12.sp)
                    listOf("Neon Digital", "Minimal", "Spectrum").forEach { style ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(if (lockStyle == style) Cyan.copy(alpha = .18f) else Color.White.copy(alpha = .04f))
                            .clickable { lockStyle = style }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(style, modifier = Modifier.weight(1f), color = White)
                            if (lockStyle == style) Icon(Icons.Filled.Check, null, tint = Cyan)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { lockStudio = false }) { Text("Save preview") } }
        )
    }
    if (settings) {
        AlertDialog(
            onDismissRequest = { settings = false },
            title = { Text("Ultra settings") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Dual Spectrum", fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Blue / black-red every 2 seconds", modifier = Modifier.weight(1f))
                        Switch(checked = cycle, onCheckedChange = onCycle)
                    }
                    Text("Animated colours can increase battery use and warmth. The cycle pauses when you leave Home or when battery saver is active.", color = Soft, fontSize = 12.sp)
                    OutlinedButton(onClick = defaultHome, modifier = Modifier.fillMaxWidth()) { Text("Set default Home app") }
                    OutlinedButton(onClick = systemSettings, modifier = Modifier.fillMaxWidth()) { Text("Android settings") }
                }
            },
            confirmButton = { TextButton(onClick = { settings = false }) { Text("Done") } }
        )
    }
}

private fun gb(bytes: Long): String = String.format(Locale.getDefault(), "%.1f GB", bytes / 1_000_000_000.0)

private fun glass(modifier: Modifier, accent: Color, secondary: Color, dock: Boolean = false): Modifier =
    modifier.clip(Glass).background(Brush.linearGradient(listOf(
        accent.copy(alpha = if (dock) .24f else .16f), Color(0xFF06102C).copy(alpha = .85f),
        secondary.copy(alpha = if (dock) .36f else .19f))))
        .border(1.5.dp, Brush.linearGradient(listOf(secondary.copy(alpha = .9f), accent.copy(alpha = .85f), secondary.copy(alpha = .8f))), Glass)

@Composable
private fun RibbonWallpaper(phase: Float) {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val base = lerp(Color(0xFF02051B), Color(0xFF090003), phase)
        val edge = lerp(Color(0xFF006DFF), Color(0xFFEE1029), phase)
        val light = lerp(Color(0xFF00DFFF), Color(0xFFFF5362), phase)
        val purple = lerp(Color(0xFF7F14FF), Color(0xFF700011), phase)
        drawRect(Brush.verticalGradient(listOf(base, lerp(Color(0xFF081345), Color(0xFF180005), phase), base)))
        fun ribbon(start: Offset, end: Offset, c1: Offset, c2: Offset, offset: Float, color: Color) {
            val band = Path().apply {
                moveTo(start.x, start.y)
                cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y)
                lineTo(end.x + offset, end.y + offset * .2f)
                cubicTo(c2.x + offset, c2.y + offset * .45f, c1.x + offset, c1.y + offset * .35f, start.x + offset, start.y)
                close()
            }
            drawPath(band, Brush.linearGradient(listOf(color.copy(alpha = .07f), color.copy(alpha = .75f),
                light.copy(alpha = .9f), color.copy(alpha = .13f)), start = Offset(0f, h), end = Offset(w, 0f)))
            val seam = Path().apply { moveTo(start.x, start.y); cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y) }
            drawPath(seam, color.copy(alpha = .13f), style = Stroke(w * .065f))
            drawPath(seam, color.copy(alpha = .47f), style = Stroke(w * .013f))
            drawPath(seam, light.copy(alpha = .68f), style = Stroke(w * .0035f))
        }
        ribbon(Offset(w*.68f,-h*.06f), Offset(w*.91f,h*1.07f), Offset(-w*.28f,h*.42f),
            Offset(w*1.22f,h*.49f), w*.21f, edge)
        ribbon(Offset(w*1.2f,h*.28f), Offset(-w*.2f,h*.96f), Offset(w*.83f,h*.72f),
            Offset(-w*.32f,h*.72f), w*.26f, light)
        ribbon(Offset(w*1.16f,h*.64f), Offset(w*.04f,h*1.03f), Offset(-w*.04f,h*.79f),
            Offset(w*.83f,h*.89f), w*.20f, purple)
        drawRect(Brush.verticalGradient(listOf(base.copy(alpha = .15f), Color.Transparent, base.copy(alpha = .17f))))
    }
}

@Composable
private fun AppTile(app: LaunchApp, accent: Color, secondary: Color, size: androidx.compose.ui.unit.Dp, click: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = click).padding(horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size).clip(CircleShape)
            .background(Brush.radialGradient(listOf(Color(0xFF13284D), Night)))
            .border(2.dp, Brush.linearGradient(listOf(secondary, accent, Color(0xFF2349AA))), CircleShape)
            .padding(10.dp), contentAlignment = Alignment.Center) {
            Image(app.icon, contentDescription = app.title, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(5.dp))
        Text(app.title, color = White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DockButton(icon: ImageVector, label: String, tint: Color, click: () -> Unit) {
    Box(Modifier.size(45.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(tint, tint.copy(alpha = .55f))))
        .border(1.dp, Color.White.copy(alpha = .45f), CircleShape).clickable(onClick = click), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = White, modifier = Modifier.size(25.dp))
    }
}


@Composable
private fun FeatureAction(title: String, description: String, icon: ImageVector, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .background(Color.White.copy(alpha = .055f)).clickable(onClick = click).padding(11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Icon(icon, null, tint = Cyan, modifier = Modifier.size(25.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(description, color = Soft, fontSize = 11.sp)
        }
        Icon(Icons.Filled.ChevronRight, null, tint = Soft)
    }
}

@Composable
private fun AppDrawer(apps: List<LaunchApp>, accent: Color, secondary: Color, close: () -> Unit, launch: (LaunchApp) -> Unit) {
    var search by remember { mutableStateOf("") }
    val matches = remember(apps, search) { apps.filter { it.title.contains(search, ignoreCase = true) } }
    Column(Modifier.fillMaxSize().background(Night.copy(alpha = .76f)).systemBarsPadding().padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("All apps", color = White, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = close) { Icon(Icons.Filled.Close, "Close app drawer", tint = White) }
        }
        Spacer(Modifier.height(10.dp))
        Row(glass(Modifier.fillMaxWidth(), accent, secondary).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, "Search", tint = accent)
            Spacer(Modifier.width(9.dp))
            BasicTextField(search, { search = it }, modifier = Modifier.weight(1f), singleLine = true,
                textStyle = TextStyle(color = White, fontSize = 16.sp),
                cursorBrush = SolidColor(accent),
                decorationBox = { inner -> Box { if (search.isEmpty()) Text("Search apps", color = Soft); inner() } })
            if (search.isNotEmpty()) IconButton(onClick = { search = "" }) { Icon(Icons.Filled.Close, "Clear search", tint = White) }
        }
        Spacer(Modifier.height(18.dp))
        if (matches.isEmpty()) Text(if (apps.isEmpty()) "Loading apps…" else "No matching apps", color = Soft)
        LazyVerticalGrid(GridCells.Fixed(4), modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(matches, key = { it.component.flattenToString() }) { app ->
                AppTile(app, accent, secondary, 59.dp, { close(); launch(app) })
            }
        }
    }
}
