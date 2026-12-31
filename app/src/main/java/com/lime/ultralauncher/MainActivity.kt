package com.lime.ultralauncher

import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val White = Color(0xFFF8F7FF)
private val Muted = Color(0xFFD9D8F2)
private val Cyan = Color(0xFF54EFFF)
private val Blue = Color(0xFF2458FF)
private val Violet = Color(0xFF8D36E8)

data class LaunchApp(val title: String, val packageName: String, val icon: Bitmap)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        )
        val homeRole = getSystemService(android.app.role.RoleManager::class.java)
        val homeRoleRequest = registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
        ) { }
        if (homeRole != null &&
            homeRole.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME) &&
            !homeRole.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) {
            homeRoleRequest.launch(homeRole.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME))
        }
        val apps = loadLaunchableApps()
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra("level", -1) ?: -1
        val scale = battery?.getIntExtra("scale", 100) ?: 100
        val batteryPercent = if (level >= 0 && scale > 0) (level * 100f / scale).roundToInt() else 0
        val stat = StatFs(Environment.getDataDirectory().path)
        val availableGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
        setContent {
            UltraLauncher(
                apps = apps,
                batteryPercent = batteryPercent,
                availableStorage = String.format(Locale.getDefault(), "%.1f GB", availableGb),
                onLaunch = { pkg -> packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) } },
                onSearch = { query ->
                    val intent = Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", query)
                    try { startActivity(intent) } catch (_: Exception) {
                        startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/search?q=" + android.net.Uri.encode(query))))
                    }
                }
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun loadLaunchableApps(): List<LaunchApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == packageName) return@mapNotNull null
                val drawable = try { packageManager.getApplicationIcon(pkg) } catch (_: Exception) { null }
                    ?: return@mapNotNull null
                LaunchApp(info.loadLabel(packageManager).toString(), pkg, drawable.toBitmap())
            }
            .distinctBy { it.packageName }
            .sortedBy { it.title.lowercase(Locale.getDefault()) }
    }

    private fun Drawable.toBitmap(): Bitmap {
        val bitmap = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        setBounds(0, 0, canvas.width, canvas.height)
        draw(canvas)
        return bitmap
    }
}

@Composable
private fun UltraLauncher(
    apps: List<LaunchApp>,
    batteryPercent: Int,
    availableStorage: String,
    onLaunch: (String) -> Unit,
    onSearch: (String) -> Unit
) {
    var drawerOpen by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    val clock by produceState(initialValue = Date()) {
        while (true) { value = Date(); delay(1000) }
    }
    val time = remember(clock) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(clock) }
    val day = remember(clock) { SimpleDateFormat("EEE", Locale.getDefault()).format(clock).uppercase(Locale.getDefault()) }
    val month = remember(clock) { SimpleDateFormat("MMM", Locale.getDefault()).format(clock).uppercase(Locale.getDefault()) }
    val dateNumber = remember(clock) { SimpleDateFormat("dd", Locale.getDefault()).format(clock) }
    val motion = rememberInfiniteTransition(label = "wallpaper-motion")
    val drift by motion.animateFloat(0f, 1f, infiniteRepeatable(tween(12000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "drift")
    BackHandler(enabled = drawerOpen) { drawerOpen = false }

    Box(Modifier.fillMaxSize().background(
        Brush.linearGradient(
            0.0f to Color(0xFF180052),
            0.28f to Color(0xFF1735D8),
            0.58f to Color(0xFF00CBEA),
            0.82f to Color(0xFF1745E9),
            1.0f to Color(0xFF31006C)
        )
    )) {
        Box(Modifier.align(Alignment.TopEnd).padding(top = (80 + drift * 35).dp).size(360.dp)
            .background(Brush.radialGradient(listOf(Color(0xFF4D18FF).copy(alpha = .92f), Color.Transparent)), CircleShape))
        Box(Modifier.align(Alignment.CenterStart).padding(start = (-170).dp).size(420.dp)
            .background(Brush.radialGradient(listOf(Cyan.copy(alpha = .9f), Color.Transparent)), CircleShape))
        Box(Modifier.align(Alignment.BottomEnd).padding(end = (-100).dp, bottom = 40.dp).size(430.dp)
            .background(Brush.radialGradient(listOf(Color(0xFF006EFF).copy(alpha = .9f), Color.Transparent)), CircleShape))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF14002D).copy(alpha = .30f), Color.Transparent, Color(0xFF130044).copy(alpha = .34f)))))

        if (!drawerOpen) {
            Column(
                Modifier.fillMaxSize().padding(start = 22.dp, end = 22.dp, top = 58.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(time, color = White, fontSize = 72.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = (-3).sp,
                        style = TextStyle(brush = Brush.horizontalGradient(listOf(Color(0xFF318CFF), Color(0xFFF0C9FF)))))
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        MetricPanel("POWER RESERVE", "$batteryPercent%", batteryPercent / 100f, Modifier.weight(1f))
                        MetricPanel("INT. STORAGE USE", availableStorage, .68f, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(28.dp))
                    WeatherPanel()
                }

                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 170.dp, topEnd = 170.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFFB04DDB).copy(alpha = .34f), Color(0xFF42108A).copy(alpha = .58f))))
                        .padding(start = 14.dp, end = 14.dp, top = 20.dp, bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val dockApps = apps.take(5)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        dockApps.take(5).forEach { app -> DockIcon(app) { onLaunch(app.packageName) } }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Text("—", color = Muted.copy(alpha = .7f), fontSize = 14.sp)
                        Text("  $day  ", color = White, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 5.sp)
                        Text("—", color = Muted.copy(alpha = .7f), fontSize = 14.sp)
                    }
                    Spacer(Modifier.height(9.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("—", color = Muted.copy(alpha = .7f))
                        Text("  $month  ", color = Muted, fontSize = 10.sp, letterSpacing = 6.sp)
                        Text("—", color = Muted.copy(alpha = .7f))
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(dateNumber, color = White, fontSize = 15.sp, letterSpacing = 5.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Text("OPEN APP LIBRARY", color = White.copy(alpha = .82f), fontSize = 9.sp, letterSpacing = 2.sp,
                            modifier = Modifier.clickable { drawerOpen = true }.padding(8.dp))
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(top = 58.dp, start = 20.dp, end = 20.dp, bottom = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("ULTRA", color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                        Text("APP LIBRARY", color = Muted, fontSize = 22.sp, fontWeight = FontWeight.Light)
                    }
                    Text("✕", color = White, fontSize = 24.sp, modifier = Modifier.clickable { drawerOpen = false }.padding(8.dp))
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = .16f)).padding(horizontal = 15.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Search, contentDescription = "Search", tint = White)
                    Spacer(Modifier.width(10.dp))
                    BasicTextField(searchText, { searchText = it }, modifier = Modifier.weight(1f), singleLine = true,
                        textStyle = TextStyle(color = White, fontSize = 15.sp),
                        decorationBox = { inner -> if (searchText.isEmpty()) Text("Search your apps", color = Muted); inner() })
                    Text("↵", color = White, modifier = Modifier.clickable { if (searchText.isNotBlank()) onSearch(searchText) }.padding(6.dp))
                }
                Spacer(Modifier.height(18.dp))
                val filtered = apps.filter { it.title.contains(searchText, ignoreCase = true) }
                LazyVerticalGrid(columns = GridCells.Fixed(4), contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    items(filtered) { app -> AppGridTile(app) { onLaunch(app.packageName) } }
                }
                if (filtered.isEmpty()) Text("No matching apps", color = Muted, modifier = Modifier.padding(12.dp))
            }
        }
    }
}

@Composable
private fun MetricPanel(title: String, value: String, fraction: Float, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = .07f)).padding(horizontal = 10.dp, vertical = 9.dp)) {
        Text(title, color = White.copy(alpha = .9f), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, maxLines = 1)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = .3f))) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(2.dp).background(White))
        }
        Spacer(Modifier.height(9.dp))
        Text(value, color = White, fontSize = 19.sp, fontWeight = FontWeight.Light)
    }
}

@Composable
private fun WeatherPanel() {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Brush.horizontalGradient(listOf(Color.White.copy(alpha = .24f), Color(0xFFB6B6FF).copy(alpha = .18f))))
        .padding(horizontal = 16.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("WEATHER", color = White, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Spacer(Modifier.height(7.dp))
            Text("Your local forecast", color = White, fontSize = 19.sp, fontWeight = FontWeight.Light)
            Text("Open your weather app for live conditions", color = Muted, fontSize = 10.sp)
        }
        Icon(Icons.Filled.Cloud, contentDescription = "Weather", tint = White, modifier = Modifier.size(44.dp))
    }
}

@Composable
private fun DockIcon(app: LaunchApp, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onClick() }.padding(horizontal = 2.dp)) {
        Box(Modifier.size(50.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color.White.copy(alpha = .38f), Color(0xFFB9C7FF).copy(alpha = .16f)))).padding(8.dp),
            contentAlignment = Alignment.Center) {
            Image(app.icon.asImageBitmap(), contentDescription = app.title, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun AppGridTile(app: LaunchApp, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable { onClick() }, horizontalAlignment = Alignment.CenterHorizontally) {
        Image(app.icon.asImageBitmap(), contentDescription = app.title, modifier = Modifier.size(50.dp))
        Spacer(Modifier.height(6.dp))
        Text(app.title, color = White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
