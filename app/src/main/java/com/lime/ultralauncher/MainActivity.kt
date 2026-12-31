package com.lime.ultralauncher

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFF080D19)
private val Mint = Color(0xFF8CF5D2)
private val Lavender = Color(0xFFB8A5FF)
private val SoftWhite = Color(0xFFF4F5FF)

data class LaunchApp(val title: String, val packageName: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.rgb(8, 13, 25)
        window.decorView.systemUiVisibility =
            (window.decorView.systemUiVisibility
                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
        val apps = loadLaunchableApps()
        setContent {
            UltraLauncher(
                apps = apps,
                onLaunch = { packageName ->
                    packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it) }
                },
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
                LaunchApp(info.loadLabel(packageManager).toString(), pkg)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.title.lowercase(Locale.getDefault()) }
    }
}

@Composable
private fun UltraLauncher(
    apps: List<LaunchApp>,
    onLaunch: (String) -> Unit,
    onSearch: (String) -> Unit
) {
    var drawerOpen by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var warningVisible by remember { mutableStateOf(true) }
    val clock by produceState(initialValue = Date()) {
        while (true) { value = Date(); delay(30_000) }
    }
    val time = remember(clock) { SimpleDateFormat("h:mm", Locale.getDefault()).format(clock) }
    val date = remember(clock) { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(clock) }
    val transition = rememberInfiniteTransition(label = "aurora")
    val drift by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "background-drift"
    )
    val visibleApps = apps.take(6)

    BackHandler(enabled = drawerOpen) { drawerOpen = false }

    Box(
        modifier = Modifier.fillMaxSize().background(
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF09111F),
                    Color(0xFF17233C).copy(alpha = 0.96f),
                    Color(0xFF201A3B),
                    Color(0xFF091923)
                ),
                start = androidx.compose.ui.geometry.Offset(0f, drift * 1200f),
                end = androidx.compose.ui.geometry.Offset(1000f, 1500f)
            )
        )
    ) {
        AuroraGlow(Modifier.align(Alignment.TopEnd).padding(top = 65.dp, end = 8.dp), Lavender, 0.22f)
        AuroraGlow(Modifier.align(Alignment.BottomStart).padding(start = 4.dp, bottom = 70.dp), Mint, 0.16f)

        if (!drawerOpen) {
            Column(
                modifier = Modifier.fillMaxSize().padding(start = 22.dp, end = 22.dp, top = 58.dp, bottom = 22.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).background(Mint, CircleShape))
                        Spacer(Modifier.width(9.dp))
                        Text("ULTRA  /  HOME", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Spacer(Modifier.weight(1f))
                        Text("✦", color = Lavender, fontSize = 22.sp)
                    }
                    Spacer(Modifier.height(30.dp))
                    Text("Your space.", color = SoftWhite, fontSize = 25.sp, fontWeight = FontWeight.Medium)
                    Text(time, color = SoftWhite, fontSize = 76.sp, fontWeight = FontWeight.Light, letterSpacing = (-4).sp)
                    Text(date.uppercase(Locale.getDefault()), color = Color.White.copy(alpha = 0.62f), fontSize = 11.sp, letterSpacing = 2.sp)
                    Spacer(Modifier.height(25.dp))
                    SearchBar(
                        value = searchText,
                        onValueChange = { searchText = it },
                        onSearch = { if (searchText.isNotBlank()) onSearch(searchText) }
                    )
                    Spacer(Modifier.height(30.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("FAVOURITES", color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Spacer(Modifier.weight(1f))
                        Text("ALL APPS  ↗", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { drawerOpen = true }.padding(6.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.height(210.dp),
                        contentPadding = PaddingValues(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(visibleApps) { app -> AppTile(app) { onLaunch(app.packageName) } }
                    }
                    if (apps.isEmpty()) {
                        Text("Your installed apps will appear here.", color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)
                    }
                }

                Column {
                    AnimatedVisibility(visible = warningVisible) {
                        Row(
                            modifier = Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("ⓘ", color = Mint, fontSize = 18.sp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("A quick device note", color = SoftWhite, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("Long use of animations may use more battery and make your phone warm. This is only a warning.", color = Color.White.copy(alpha = 0.65f), fontSize = 10.sp, lineHeight = 14.sp)
                            }
                            Text("×", color = Color.White.copy(alpha = 0.7f), fontSize = 20.sp,
                                modifier = Modifier.clickable { warningVisible = false }.padding(start = 8.dp))
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.10f), RoundedCornerShape(26.dp)).padding(vertical = 15.dp, horizontal = 22.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DockItem(Icons.Filled.Smartphone, "Phone") { launchFirstMatching(apps, listOf("phone", "dialer"), onLaunch) }
                        DockItem(Icons.Filled.Sms, "Messages") { launchFirstMatching(apps, listOf("message", "sms"), onLaunch) }
                        DockItem(Icons.Filled.CameraAlt, "Camera") { launchFirstMatching(apps, listOf("camera"), onLaunch) }
                        DockItem(Icons.Filled.Apps, "Apps", highlighted = true) { drawerOpen = true }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(top = 58.dp, start = 22.dp, end = 22.dp, bottom = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("APP LIBRARY", color = Mint, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Text("Everything in one place", color = SoftWhite, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.weight(1f))
                    Text("✕", color = SoftWhite, fontSize = 22.sp, modifier = Modifier.clickable { drawerOpen = false }.padding(8.dp))
                }
                Spacer(Modifier.height(20.dp))
                SearchBar(searchText, { searchText = it }, { if (searchText.isNotBlank()) onSearch(searchText) })
                Spacer(Modifier.height(18.dp))
                val filtered = apps.filter { it.title.contains(searchText, ignoreCase = true) }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(filtered) { app -> AppTile(app, compact = true) { onLaunch(app.packageName) } }
                }
                if (filtered.isEmpty()) Text("No matching apps", color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(12.dp))
            }
        }
    }
}

@Composable
private fun AuroraGlow(modifier: Modifier, color: Color, strength: Float) {
    val transition = rememberInfiniteTransition(label = "glow")
    val scale by transition.animateFloat(
        initialValue = 0.88f, targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(7000), RepeatMode.Reverse),
        label = "glow-scale"
    )
    Box(modifier.size(210.dp).scale(scale).background(
        Brush.radialGradient(listOf(color.copy(alpha = strength), Color.Transparent)),
        CircleShape
    ))
}

@Composable
private fun SearchBar(value: String, onValueChange: (String) -> Unit, onSearch: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
            .clickable { if (value.isNotBlank()) onSearch() }.padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, contentDescription = "Search", tint = Mint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = value, onValueChange = onValueChange,
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(color = SoftWhite, fontSize = 14.sp),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (value.isEmpty()) Text("Search apps or the web", color = Color.White.copy(alpha = 0.48f), fontSize = 14.sp)
                inner()
            }
        )
        Text("↵", color = Mint, fontSize = 18.sp, modifier = Modifier.clickable { if (value.isNotBlank()) onSearch() }.padding(start = 8.dp))
    }
}

@Composable
private fun AppTile(app: LaunchApp, compact: Boolean = false, onClick: () -> Unit) {
    val pressedScale by animateFloatAsState(targetValue = 1f, animationSpec = tween(180), label = "tile-scale")
    Column(
        modifier = Modifier.fillMaxWidth().scale(pressedScale).clickable { onClick() }.padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val colors = listOf(Color(0xFF5C77A8), Color(0xFF6572A8), Color(0xFF4D8B83), Color(0xFF806AA7))
        val tint = colors[(app.title.hashCode().and(Int.MAX_VALUE)) % colors.size]
        Box(
            modifier = Modifier.size(if (compact) 48.dp else 56.dp)
                .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.95f), tint.copy(alpha = 0.48f))), RoundedCornerShape(19.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(app.title.take(1).uppercase(), color = Color.White, fontSize = if (compact) 19.sp else 23.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(7.dp))
        Text(app.title, color = Color.White.copy(alpha = 0.9f), fontSize = if (compact) 10.sp else 11.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DockItem(icon: ImageVector, label: String, highlighted: Boolean = false, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onClick() }.padding(horizontal = 4.dp)) {
        Box(
            Modifier.size(42.dp).background(
                if (highlighted) Mint.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.07f),
                RoundedCornerShape(15.dp)
            ),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = if (highlighted) Mint else SoftWhite, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.height(5.dp))
        Text(label, color = Color.White.copy(alpha = 0.72f), fontSize = 9.sp)
    }
}

private fun launchFirstMatching(apps: List<LaunchApp>, keywords: List<String>, launch: (String) -> Unit) {
    apps.firstOrNull { app -> keywords.any { key -> app.title.contains(key, ignoreCase = true) } }
        ?.let { launch(it.packageName) }
}
