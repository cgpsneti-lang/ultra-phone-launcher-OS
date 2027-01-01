package com.lime.ultralauncher

import android.Manifest
import android.app.WallpaperManager
import android.hardware.camera2.CameraManager
import android.content.pm.PackageManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.draw.blur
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
import kotlinx.coroutines.launch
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
    private var torchOn by mutableStateOf(false)
    private val torchPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) setTorch(true) }
    private val homeRoleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    private val wallpaperPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.openInputStream(uri)?.use { stream ->
                    val bitmap = BitmapFactory.decodeStream(stream) ?: error("Could not read image")
                    WallpaperManager.getInstance(this).setBitmap(bitmap, null, true,
                        WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
                } ?: error("Could not open image")
                Toast.makeText(this, "Wallpaper applied to Home and Lock screens", Toast.LENGTH_LONG).show()
            }.onFailure { Toast.makeText(this, "Could not apply wallpaper", Toast.LENGTH_LONG).show() }
        }
    }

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
                    pickWallpaper = { wallpaperPicker.launch("image/*") },
                    torchOn = torchOn,
                    toggleTorch = { if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) setTorch(!torchOn) else torchPermission.launch(Manifest.permission.CAMERA) },
                    openWifi = { safeStart(Intent(Settings.Panel.ACTION_WIFI)) },
                    openBluetooth = { safeStart(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                    openDisplay = { safeStart(Intent(Settings.ACTION_DISPLAY_SETTINGS)) }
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
    override fun onPause() { if (torchOn) setTorch(false); foreground = false; super.onPause() }

    private fun setTorch(enabled: Boolean) {
        runCatching {
            val manager = getSystemService(CameraManager::class.java)
            val cameraId = manager.cameraIdList.firstOrNull { manager.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                ?: error("No flashlight found")
            manager.setTorchMode(cameraId, enabled)
            torchOn = enabled
        }.onFailure { Toast.makeText(this, "Could not control flashlight", Toast.LENGTH_SHORT).show(); torchOn = false }
    }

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
    defaultHome: () -> Unit, systemSettings: () -> Unit, pickWallpaper: () -> Unit,
    torchOn: Boolean, toggleTorch: () -> Unit, openWifi: () -> Unit, openBluetooth: () -> Unit, openDisplay: () -> Unit
) {
    var drawer by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var controlCentre by remember { mutableStateOf(false) }
    var editControls by remember { mutableStateOf(false) }
    var visibleControls by remember { mutableStateOf(setOf("torch", "wifi", "bluetooth", "display", "settings")) }
    var red by remember { mutableStateOf(false) }
    LaunchedEffect(active, cycle) {
        red = false
        if (active && cycle) {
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
    BackHandler(enabled = controlCentre) { controlCentre = false }
    BackHandler(enabled = drawer) { drawer = false }
    Box(Modifier.fillMaxSize().background(Night)) {
        Box(Modifier.fillMaxSize().pointerInput(pickWallpaper) { detectTapGestures(onLongPress = { pickWallpaper() }) }) {
            RibbonWallpaper(phase)
        }
        Crossfade(targetState = drawer, animationSpec = tween(240), label = "Drawer") { open ->
            if (open) {
                AppDrawer(apps, accent, secondary, { drawer = false }, launch)
            } else {
                BoxWithConstraints(
                    Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 13.dp, vertical = 8.dp)
                ) {
                    val compact = maxHeight < 650.dp
                    val availableWidth = maxWidth
                    val iconSize = if (compact) 55.dp else 68.dp
                    val pages = remember(ordered) { ordered.chunked(8) }
                    val pager = rememberPagerState(pageCount = { pages.size.coerceAtLeast(1) })
                    val pagerScope = rememberCoroutineScope()
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                        Column(verticalArrangement = Arrangement.spacedBy(if (compact) 9.dp else 15.dp)) {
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
                            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).clickable { drawer = true }.padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("APP DISPLAY", color = accent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                                Spacer(Modifier.weight(1f))
                                Icon(Icons.Filled.Search, "Search all installed apps", tint = accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("SEARCH ALL APPS", color = Soft, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                                    .background(Color(0xFF08142C).copy(alpha = .72f))
                                    .border(1.dp, accent.copy(alpha = .55f), RoundedCornerShape(18.dp))
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 9.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.spacedBy(13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ordered.forEach { app ->
                                    AppStripTile(app, accent, secondary) { launch(app) }
                                }
                            }
                        }
                        Column(glass(Modifier.fillMaxWidth(), accent, secondary, dock = true).padding(horizontal = 9.dp, vertical = 12.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                DockButton(Icons.Filled.Phone, "Phone", Color(0xFF0DCE69), dial)
                                DockButton(Icons.Filled.Message, "Messages", Color(0xFF058CFF), messages)
                                DockButton(Icons.Filled.ChromeReaderMode, "Browser", secondary, { val browser = apps.firstOrNull { it.component.packageName == "com.android.chrome" }; if (browser != null) launch(browser) else weather() })
                                DockButton(Icons.Filled.Person, "Contacts", Color(0xFF126BFF), contacts)
                                DockButton(Icons.Filled.Settings, "Ultra settings", Color(0xFF526587), { settings = true })
                                DockButton(Icons.Filled.Wallpaper, "Change wallpaper", secondary, pickWallpaper)
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 13.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.weight(1f).height(1.dp).background(White.copy(alpha = .62f)))
                                Icon(Icons.Filled.DateRange, null, tint = White, modifier = Modifier.size(18.dp))
                                Text("Hold wallpaper to change", color = Soft, fontSize = 10.sp, maxLines = 1)
                                Box(Modifier.weight(1f).height(1.dp).background(White.copy(alpha = .62f)))
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(52.dp).align(Alignment.TopCenter).pointerInput(Unit) {
            var drag = 0f
            detectVerticalDragGestures(onDragStart = { drag = 0f }, onVerticalDrag = { _, amount -> drag += amount },
                onDragEnd = { if (drag > 45.dp.toPx()) controlCentre = true })
        })
        if (controlCentre) {
            ControlCentre(
                accent = accent, secondary = secondary, torchOn = torchOn, toggleTorch = toggleTorch,
                openWifi = openWifi, openBluetooth = openBluetooth, openDisplay = openDisplay,
                close = { controlCentre = false }, edit = editControls, onEdit = { editControls = !editControls },
                visible = visibleControls, onVisible = { id, show -> visibleControls = if (show) visibleControls + id else visibleControls - id }
            )
        }
        SideNeonGlow(phase)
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

@Composable
private fun SideNeonGlow(phase: Float) {
    val edge = lerp(Color(0xFF00DFFF), Color(0xFFFF173D), phase)
    Canvas(Modifier.fillMaxSize().blur(24.dp)) {
        val x1 = 2.dp.toPx()
        val x2 = size.width - 2.dp.toPx()
        drawLine(edge.copy(alpha = .95f), Offset(x1, 0f), Offset(x1, size.height), strokeWidth = 34.dp.toPx())
        drawLine(edge.copy(alpha = .95f), Offset(x2, 0f), Offset(x2, size.height), strokeWidth = 34.dp.toPx())
    }
    Canvas(Modifier.fillMaxSize()) {
        val x1 = 2.dp.toPx()
        val x2 = size.width - 2.dp.toPx()
        drawLine(edge.copy(alpha = .28f), Offset(x1, 0f), Offset(x1, size.height), strokeWidth = 15.dp.toPx())
        drawLine(edge.copy(alpha = .28f), Offset(x2, 0f), Offset(x2, size.height), strokeWidth = 15.dp.toPx())
        drawLine(edge, Offset(x1, 0f), Offset(x1, size.height), strokeWidth = 3.dp.toPx())
        drawLine(edge, Offset(x2, 0f), Offset(x2, size.height), strokeWidth = 3.dp.toPx())
        drawLine(Color.White.copy(alpha = .85f), Offset(x1, size.height * .08f), Offset(x1, size.height * .92f), strokeWidth = 1.dp.toPx())
        drawLine(Color.White.copy(alpha = .85f), Offset(x2, size.height * .08f), Offset(x2, size.height * .92f), strokeWidth = 1.dp.toPx())
    }
}

@Composable
private fun ControlCentre(
    accent: Color, secondary: Color, torchOn: Boolean, toggleTorch: () -> Unit,
    openWifi: () -> Unit, openBluetooth: () -> Unit, openDisplay: () -> Unit,
    close: () -> Unit, edit: Boolean, onEdit: () -> Unit,
    visible: Set<String>, onVisible: (String, Boolean) -> Unit
) {
    val options = listOf("torch" to "Torch", "wifi" to "Wi-Fi", "bluetooth" to "Bluetooth", "display" to "Display", "settings" to "Settings")
    Column(
        Modifier.fillMaxSize().background(Color(0xF5080D20)).systemBarsPadding().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("CONTROL CENTRE", color = accent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                Text("Quick controls", color = White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onEdit) { Text(if (edit) "Done" else "Edit", color = accent) }
            IconButton(onClick = close) { Icon(Icons.Filled.Close, "Close", tint = White) }
        }
        if (edit) {
            Text("Choose which controls appear", color = Soft, fontSize = 13.sp)
            options.forEach { (id, label) ->
                Row(Modifier.fillMaxWidth().clickable { onVisible(id, id !in visible) }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = White, modifier = Modifier.weight(1f))
                    Checkbox(checked = id in visible, onCheckedChange = { onVisible(id, it) })
                }
            }
        } else {
            val tiles = options.filter { it.first in visible }
            tiles.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { (id, label) ->
                        val active = id == "torch" && torchOn
                        val click: () -> Unit = when (id) {
                            "torch" -> toggleTorch
                            "wifi" -> openWifi
                            "bluetooth" -> openBluetooth
                            "display" -> openDisplay
                            else -> ({ close() })
                        }
                        Column(
                            Modifier.weight(1f).height(104.dp).clip(RoundedCornerShape(22.dp))
                                .background(if (active) accent.copy(alpha = .26f) else Color(0xFF18223C))
                                .border(1.dp, if (active) accent else secondary.copy(alpha = .6f), RoundedCornerShape(22.dp))
                                .clickable(onClick = click).padding(15.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Icon(when (id) {
                                "torch" -> Icons.Filled.FlashlightOn
                                "wifi" -> Icons.Filled.Wifi
                                "bluetooth" -> Icons.Filled.Bluetooth
                                "display" -> Icons.Filled.Brightness6
                                else -> Icons.Filled.Settings
                            }, null, tint = if (active) accent else White, modifier = Modifier.size(27.dp))
                            Text(if (id == "torch" && torchOn) "Torch On" else label, color = White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Text("Swipe down from the top edge to open • Edit to customise", color = Soft, fontSize = 12.sp)
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(White.copy(alpha = .65f)))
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
private fun AppStripTile(app: LaunchApp, accent: Color, secondary: Color, click: () -> Unit) {
    Column(
        Modifier.width(54.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = click).padding(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(43.dp).clip(RoundedCornerShape(13.dp))
                .background(Brush.radialGradient(listOf(Color(0xFF203B68), Night)))
                .border(1.5.dp, Brush.linearGradient(listOf(secondary, accent)), RoundedCornerShape(13.dp))
                .padding(7.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(app.icon, contentDescription = app.title, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(3.dp))
        Text(app.title, color = White, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
private fun AppDrawer(apps: List<LaunchApp>, accent: Color, secondary: Color, close: () -> Unit, launch: (LaunchApp) -> Unit) {
    var search by remember { mutableStateOf("") }
    val query = search.trim()
    val matches = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter { app ->
            app.title.contains(query, ignoreCase = true) ||
                app.component.packageName.contains(query, ignoreCase = true)
        }
    }
    Column(Modifier.fillMaxSize().background(Night.copy(alpha = .76f)).systemBarsPadding().padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("APP DISPLAY", color = White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = close) { Icon(Icons.Filled.ChevronRight, "Open dashboard", tint = Cyan) }
        }
        Spacer(Modifier.height(10.dp))
        Row(glass(Modifier.fillMaxWidth(), accent, secondary).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, "Search", tint = accent)
            Spacer(Modifier.width(9.dp))
            BasicTextField(search, { search = it }, modifier = Modifier.weight(1f), singleLine = true,
                textStyle = TextStyle(color = White, fontSize = 16.sp),
                cursorBrush = SolidColor(accent),
                decorationBox = { inner -> Box { if (search.isEmpty()) Text("Search installed apps", color = Soft); inner() } })
            if (search.isNotEmpty()) IconButton(onClick = { search = "" }) { Icon(Icons.Filled.Close, "Clear search", tint = White) }
        }
        Spacer(Modifier.height(18.dp))
        if (matches.isEmpty()) Text(if (apps.isEmpty()) "No launchable apps found. Check Android app visibility." else "No apps match “$query”", color = Soft)
        LazyVerticalGrid(GridCells.Fixed(4), modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(matches, key = { it.component.flattenToString() }) { app ->
                AppTile(app, accent, secondary, 59.dp, { close(); launch(app) })
            }
        }
    }
}
