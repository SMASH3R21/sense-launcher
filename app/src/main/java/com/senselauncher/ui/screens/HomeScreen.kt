package com.senselauncher.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.senselauncher.data.apps.AppInfo
import com.senselauncher.data.apps.ResolvedDockItem
import com.senselauncher.data.prefs.DockEntry
import com.senselauncher.intelligence.LaunchSource
import com.senselauncher.ui.LauncherUiState
import com.senselauncher.ui.components.AppIconView
import com.senselauncher.ui.theme.EmeraldAccent
import com.senselauncher.ui.theme.GlassBorder
import com.senselauncher.ui.theme.GlassCard
import com.senselauncher.ui.theme.SkyAccent
import com.senselauncher.ui.theme.TextMuted
import com.senselauncher.ui.theme.TextPrimary
import com.senselauncher.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val HomeScrimBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0x66020617),
        Color(0x33020617),
        Color(0x99020617)
    )
)
private val CardShape16 = RoundedCornerShape(16.dp)
private val CardShape24 = RoundedCornerShape(24.dp)
private val CardShape26 = RoundedCornerShape(26.dp)
private val TileShape = RoundedCornerShape(14.dp)
private val PillShape = RoundedCornerShape(999.dp)
private val SearchBarBg = Color(0xBB1E293B)
private val DockBg = Color(0x990F172A)
private val DockBorder = Color(0x22FFFFFF)
private val BadgeBg = Color(0x991E293B)

@Composable
fun HomeScreen(
    state: LauncherUiState,
    appLookup: (String) -> AppInfo?,
    pullDownProgress: () -> Float,
    pullDownLabel: () -> String?,
    onLaunchApp: (String, LaunchSource) -> Unit,
    onLongPressApp: (AppInfo) -> Unit,
    onLaunchDockItem: (ResolvedDockItem) -> Unit,
    onLongPressDockItem: (ResolvedDockItem) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenInsights: () -> Unit,
    onRequestUsageAccess: () -> Unit,
    onDismissImportBanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            val millisUntilNextMinute = 60_000L - (nowMillis % 60_000L)
            delay(millisUntilNextMinute.coerceAtLeast(1_000L))
        }
    }

    val timeFormatter = remember { SimpleDateFormat("h:mm", Locale.getDefault()) }
    val dateFormatter = remember { SimpleDateFormat("EEEE, MMM d", Locale.getDefault()) }
    val calendar = remember { Calendar.getInstance() }

    val timeText = remember(nowMillis) { timeFormatter.format(Date(nowMillis)) }
    val dateText = remember(nowMillis) { dateFormatter.format(Date(nowMillis)) }
    val greeting = remember(nowMillis) {
        calendar.timeInMillis = nowMillis
        when (calendar.get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Late night"
        }
    }

    val predApps = remember(state.predictions, state.appIndex) {
        state.predictions.mapNotNull { pred ->
            appLookup(pred.packageName)?.let { app -> pred to app }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(HomeScrimBrush)
    ) {
        // Subtle pull-down indicator rendered purely via graphicsLayer (zero recomposition per drag frame)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 6.dp)
                .graphicsLayer {
                    val p = pullDownProgress().coerceIn(0f, 1.2f)
                    alpha = (p * 1.4f).coerceIn(0f, 1f)
                    translationY = (p - 0.5f) * 28.dp.toPx()
                    val s = 0.88f + 0.12f * p.coerceAtMost(1f)
                    scaleX = s
                    scaleY = s
                }
                .clip(PillShape)
                .background(Color(0xDD0F172A))
                .border(1.dp, GlassBorder, PillShape)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = SkyAccent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = pullDownLabel() ?: "Notifications",
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // Top bar: At-a-Glance + Insights button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column {
                    Text(
                        text = timeText,
                        color = TextPrimary,
                        fontSize = 52.sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = (-1.5).sp
                    )
                    Text(
                        text = "$greeting · $dateText",
                        color = TextSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                IconButton(
                    onClick = onOpenInsights,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(GlassCard)
                        .border(1.dp, GlassBorder, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Insights,
                        contentDescription = "Insights & Settings",
                        tint = SkyAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Live context chips
            val ctx = state.contextSnapshot
            if (ctx != null && state.settings.useContextSignals) {
                val hasChip = ctx.headphonesConnected || ctx.isCharging || ctx.networkType == "WIFI"
                if (hasChip) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (ctx.headphonesConnected) {
                            ContextBadge(icon = Icons.Rounded.Headphones, label = "Audio ready", tint = EmeraldAccent)
                        }
                        if (ctx.isCharging) {
                            ContextBadge(icon = Icons.Rounded.BatteryChargingFull, label = "Charging ${ctx.batteryPercent}%", tint = SkyAccent)
                        }
                        if (ctx.networkType == "WIFI") {
                            ContextBadge(icon = Icons.Rounded.Wifi, label = "Wi-Fi", tint = TextSecondary)
                        }
                    }
                }
            }

            // One-time import success banner
            if (state.importedCountBanner != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CardShape16)
                        .background(Color(0xCC064E3B))
                        .border(1.dp, Color(0x5534D399), CardShape16)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = EmeraldAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Learned ${state.importedCountBanner} recent launches from your device.",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismissImportBanner, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            } else if (!state.hasUsageAccess) {
                // Friendly Day-1 setup card
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CardShape16)
                        .background(GlassCard)
                        .border(1.dp, Color(0x4438BDF8), CardShape16)
                        .clickable { onRequestUsageAccess() }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = SkyAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Jump-start your smart home",
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Grant Usage Access to learn your routines on day one (100% local).",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Smart Predictions Card
            if (predApps.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CardShape26)
                        .background(GlassCard)
                        .border(1.dp, GlassBorder, CardShape26)
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = SkyAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "For You Right Now",
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        val topReason = if (state.settings.showPredictionReasons) {
                            predApps.firstOrNull()?.first?.reasons?.firstOrNull()
                        } else null

                        if (topReason != null) {
                            Text(
                                text = topReason,
                                color = TextMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    val rows = remember(predApps) { predApps.chunked(4) }
                    rows.forEachIndexed { idx, rowItems ->
                        if (idx > 0) Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceAround
                        ) {
                            rowItems.forEach { (_, app) ->
                                key(app.packageName) {
                                    HomePredictionTile(
                                        app = app,
                                        onClick = { onLaunchApp(app.packageName, LaunchSource.PREDICTION) },
                                        onLongClick = { onLongPressApp(app) }
                                    )
                                }
                            }
                            repeat((4 - rowItems.size).coerceAtLeast(0)) {
                                Spacer(modifier = Modifier.width(68.dp))
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Frosted Search Pill (tap opens drawer & search)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(CardShape26)
                    .background(SearchBarBg)
                    .border(1.dp, GlassBorder, CardShape26)
                    .clickable(onClick = onOpenSearch)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search apps",
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Search apps, math, or web…",
                    color = TextMuted,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = "All apps",
                    tint = TextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Bottom Dock (supports both apps and pinned app shortcuts/services)
            if (state.dockItems.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CardShape24)
                        .background(DockBg)
                        .border(1.dp, DockBorder, CardShape24)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    state.dockItems.forEach { item ->
                        key(item.entry.storageKey) {
                            DockItemView(
                                item = item,
                                onClick = { onLaunchDockItem(item) },
                                onLongClick = { onLongPressDockItem(item) }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomePredictionTile(
    app: AppInfo,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "pred_press_scale"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(68.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(TileShape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(vertical = 4.dp)
    ) {
        AppIconView(app = app, size = 50.dp)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = app.label,
            color = TextPrimary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DockItemView(
    item: ResolvedDockItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "dock_press_scale"
    )

    val badge = if (item.entry is DockEntry.Shortcut) item.parentApp?.icon else null

    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CardShape16)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(4.dp)
    ) {
        AppIconView(
            bitmap = item.icon,
            contentDescription = item.label,
            fallbackLabel = item.label,
            badgeBitmap = badge,
            size = 54.dp
        )
    }
}

@Composable
private fun ContextBadge(
    icon: ImageVector,
    label: String,
    tint: Color
) {
    Row(
        modifier = Modifier
            .clip(PillShape)
            .background(BadgeBg)
            .border(1.dp, GlassBorder, PillShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            color = TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
