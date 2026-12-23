package com.senselauncher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.senselauncher.data.apps.AppInfo
import com.senselauncher.intelligence.PredictionEngine
import com.senselauncher.ui.LauncherUiState
import com.senselauncher.ui.theme.EmeraldAccent
import com.senselauncher.ui.theme.GlassBorder
import com.senselauncher.ui.theme.GlassCard
import com.senselauncher.ui.theme.SkyAccent
import com.senselauncher.ui.theme.TextMuted
import com.senselauncher.ui.theme.TextPrimary
import com.senselauncher.ui.theme.TextSecondary

@Composable
fun InsightsScreen(
    state: LauncherUiState,
    appLookup: (String) -> AppInfo?,
    onBack: () -> Unit,
    onRequestDefaultLauncher: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onToggleContextSignals: (Boolean) -> Unit,
    onToggleSequenceLearning: (Boolean) -> Unit,
    onToggleShowReasons: (Boolean) -> Unit,
    onPredictionSlotsChanged: (Int) -> Unit,
    onUnhideApp: (String) -> Unit,
    onResetData: () -> Unit
) {
    var confirmReset by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF2020617))
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = TextPrimary
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "Insights & Intelligence",
                color = TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        // Privacy pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0x33064E3B))
                .border(1.dp, Color(0x4434D399), RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = EmeraldAccent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "All usage learning stays 100% on your device. No cloud, no tracking, no analytics.",
                color = TextSecondary,
                fontSize = 12.sp
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Setup status section
        SectionLabel("SETUP")
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(GlassCard)
                .border(1.dp, GlassBorder, RoundedCornerShape(18.dp))
        ) {
            SetupRow(
                icon = Icons.Rounded.Home,
                title = "Default Home Launcher",
                subtitle = if (state.isDefaultLauncher) "Sense is your active launcher" else "Tap to set Sense as your default",
                done = state.isDefaultLauncher,
                onClick = onRequestDefaultLauncher
            )
            HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(horizontal = 16.dp))
            SetupRow(
                icon = Icons.Rounded.QueryStats,
                title = "Usage Access History",
                subtitle = if (state.hasUsageAccess) "Connected for Day-1 smart suggestions" else "Optional: import last 21 days locally",
                done = state.hasUsageAccess,
                onClick = onOpenUsageAccess
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Learning stats section
        SectionLabel("WHAT SENSE HAS LEARNED")
        Spacer(modifier = Modifier.height(8.dp))
        val insights = state.insights
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatCard(
                label = "Launches",
                value = (insights?.totalLaunches ?: 0).toString(),
                modifier = Modifier.weight(1f)
            )
            StatCard(
                label = "Apps Learned",
                value = (insights?.activeAppsLearned ?: 0).toString(),
                modifier = Modifier.weight(1f)
            )
            StatCard(
                label = "Peak Hour",
                value = insights?.peakHour?.let { PredictionEngine.formatHour(it) } ?: "—",
                modifier = Modifier.weight(1f)
            )
        }

        // Learned sequences ("After A -> B")
        if (insights != null && insights.topTransitions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(GlassCard)
                    .border(1.dp, GlassBorder, RoundedCornerShape(18.dp))
                    .padding(16.dp)
            ) {
                Text(
                    text = "Learned App Sequences",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(10.dp))
                insights.topTransitions.take(5).forEach { trans ->
                    val fromLabel = appLookup(trans.fromPackage)?.label ?: trans.fromPackage.substringAfterLast(".")
                    val toLabel = appLookup(trans.toPackage)?.label ?: trans.toPackage.substringAfterLast(".")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = fromLabel, color = TextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "then",
                            tint = SkyAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = toLabel,
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 8.dp)
                        )
                        Text(text = "${trans.count}×", color = TextMuted, fontSize = 12.sp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Intelligence tuning
        SectionLabel("LEARNING CONTROLS")
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(GlassCard)
                .border(1.dp, GlassBorder, RoundedCornerShape(18.dp))
                .padding(vertical = 6.dp)
        ) {
            ToggleRow(
                title = "Context Signals",
                subtitle = "Factor in headphones, charging & Wi-Fi state",
                checked = state.settings.useContextSignals,
                onCheckedChange = onToggleContextSignals
            )
            HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(horizontal = 16.dp))
            ToggleRow(
                title = "Sequence Learning",
                subtitle = "Predict what app you usually open next",
                checked = state.settings.useSequenceLearning,
                onCheckedChange = onToggleSequenceLearning
            )
            HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(horizontal = 16.dp))
            ToggleRow(
                title = "Show Reasoning",
                subtitle = "Display why an app is suggested on home",
                checked = state.settings.showPredictionReasons,
                onCheckedChange = onToggleShowReasons
            )
            HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(horizontal = 16.dp))
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Suggested app slots", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("${state.settings.predictionSlots}", color = SkyAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Slider(
                    value = state.settings.predictionSlots.toFloat(),
                    onValueChange = { onPredictionSlotsChanged(it.toInt()) },
                    valueRange = 4f..8f,
                    steps = 3,
                    colors = SliderDefaults.colors(
                        thumbColor = SkyAccent,
                        activeTrackColor = SkyAccent
                    )
                )
            }
        }

        // Hidden apps management
        if (state.settings.hiddenPackages.isNotEmpty()) {
            Spacer(modifier = Modifier.height(22.dp))
            SectionLabel("HIDDEN APPS (${state.settings.hiddenPackages.size})")
            Spacer(modifier = Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(GlassCard)
                    .border(1.dp, GlassBorder, RoundedCornerShape(18.dp))
                    .padding(12.dp)
            ) {
                state.settings.hiddenPackages.forEach { pkg ->
                    val label = appLookup(pkg)?.label ?: pkg
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = label, color = TextPrimary, fontSize = 14.sp)
                        TextButton(onClick = { onUnhideApp(pkg) }) {
                            Text("Unhide", color = SkyAccent)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Reset button
        Button(
            onClick = { confirmReset = true },
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0x33EF4444),
                contentColor = Color(0xFFFCA5A5)
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .border(1.dp, Color(0x55EF4444), RoundedCornerShape(16.dp))
        ) {
            Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Reset All Learned Data", fontWeight = FontWeight.Medium)
        }

        Spacer(modifier = Modifier.height(32.dp))
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = Color(0xFF0F172A),
            title = { Text("Reset learned habits?", color = TextPrimary) },
            text = {
                Text(
                    "This clears all local launch history, sequence models, and feedback scores. Your pinned dock and hidden apps will stay intact.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    onResetData()
                }) {
                    Text("Reset", color = Color(0xFFF87171))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = TextMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 4.dp)
    )
}

@Composable
private fun SetupRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    done: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = SkyAccent, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = TextSecondary, fontSize = 12.sp)
        }
        Icon(
            imageVector = if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (done) EmeraldAccent else TextMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(GlassCard)
            .border(1.dp, GlassBorder, RoundedCornerShape(16.dp))
            .padding(vertical = 14.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = value, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = label, color = TextMuted, fontSize = 11.sp)
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = TextSecondary, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF020617),
                checkedTrackColor = SkyAccent
            )
        )
    }
}
