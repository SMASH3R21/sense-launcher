package com.senselauncher.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.senselauncher.data.apps.AppInfo
import com.senselauncher.data.apps.AppShortcutItem
import com.senselauncher.data.apps.ResolvedDockItem
import com.senselauncher.data.prefs.DockEntry
import com.senselauncher.intelligence.PredictionResult
import com.senselauncher.ui.theme.EmeraldAccent
import com.senselauncher.ui.theme.GlassBorder
import com.senselauncher.ui.theme.GlassCard
import com.senselauncher.ui.theme.SkyAccent
import com.senselauncher.ui.theme.TextMuted
import com.senselauncher.ui.theme.TextPrimary
import com.senselauncher.ui.theme.TextSecondary

private val SheetCardShape = RoundedCornerShape(14.dp)
private val ActionRowShape = RoundedCornerShape(12.dp)
private val ChipShape = RoundedCornerShape(999.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppContextSheet(
    app: AppInfo,
    isPinned: Boolean,
    isHidden: Boolean,
    prediction: PredictionResult?,
    shortcuts: List<AppShortcutItem>,
    shortcutsLoading: Boolean,
    hasShortcutAccess: Boolean,
    dockStorageKeys: Set<String>,
    onDismiss: () -> Unit,
    onTogglePin: () -> Unit,
    onLaunchShortcut: (AppShortcutItem) -> Unit,
    onToggleShortcutInDock: (AppShortcutItem) -> Unit,
    onRequestDefaultLauncher: () -> Unit,
    onToggleHide: () -> Unit,
    onAppInfo: () -> Unit,
    onUninstall: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF0F172A),
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconView(app = app, size = 48.dp)
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.label,
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = app.category.label,
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                }
            }

            if (prediction != null && prediction.reasons.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(SheetCardShape)
                        .background(GlassCard)
                        .padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = SkyAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Why Sense suggested this (${(prediction.confidence * 100).toInt()}%)",
                            color = SkyAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    prediction.reasons.forEach { reason ->
                        Text(
                            text = "• $reason",
                            color = TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }

            // App shortcuts & services section
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "SHORTCUTS & SERVICES",
                color = TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
            )

            when {
                !hasShortcutAccess -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(SheetCardShape)
                            .background(GlassCard)
                            .border(1.dp, GlassBorder, SheetCardShape)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Set Sense as your default launcher to view and pin app shortcuts & services.",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onRequestDefaultLauncher) {
                            Text("Set Default", color = SkyAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                shortcutsLoading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = SkyAccent
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(text = "Loading shortcuts…", color = TextSecondary, fontSize = 13.sp)
                    }
                }
                shortcuts.isEmpty() -> {
                    Text(
                        text = "This app doesn't expose extra shortcuts.",
                        color = TextMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                    )
                }
                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(SheetCardShape)
                            .background(GlassCard)
                            .border(1.dp, GlassBorder, SheetCardShape)
                    ) {
                        shortcuts.forEachIndexed { idx, shortcut ->
                            val storageKey = DockEntry.Shortcut(
                                packageName = shortcut.packageName,
                                shortcutId = shortcut.id,
                                label = shortcut.label
                            ).storageKey
                            val inDock = storageKey in dockStorageKeys

                            if (idx > 0) {
                                HorizontalDivider(
                                    color = Color(0x1AFFFFFF),
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onLaunchShortcut(shortcut) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppIconView(
                                    bitmap = shortcut.icon ?: app.icon,
                                    contentDescription = shortcut.label,
                                    fallbackLabel = shortcut.label,
                                    size = 34.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = shortcut.label,
                                    color = TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Row(
                                    modifier = Modifier
                                        .clip(ChipShape)
                                        .background(if (inDock) Color(0x3334D399) else Color(0x2638BDF8))
                                        .border(
                                            1.dp,
                                            if (inDock) Color(0x6634D399) else Color(0x5538BDF8),
                                            ChipShape
                                        )
                                        .clickable { onToggleShortcutInDock(shortcut) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (inDock) Icons.Rounded.Check else Icons.Rounded.Add,
                                        contentDescription = if (inDock) "Remove service from dock" else "Add service to dock",
                                        tint = if (inDock) EmeraldAccent else SkyAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (inDock) "In Dock" else "Add to Dock",
                                        color = if (inDock) EmeraldAccent else SkyAccent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = Color(0x22FFFFFF))
            Spacer(modifier = Modifier.height(6.dp))

            SheetActionRow(
                icon = Icons.Rounded.PushPin,
                label = if (isPinned) "Remove App from Dock" else "Add App to Dock",
                onClick = onTogglePin
            )
            SheetActionRow(
                icon = Icons.Rounded.VisibilityOff,
                label = if (isHidden) "Unhide App" else "Hide from Drawer & Suggestions",
                onClick = onToggleHide
            )
            SheetActionRow(
                icon = Icons.Rounded.Info,
                label = "App Info",
                onClick = onAppInfo
            )
            SheetActionRow(
                icon = Icons.Rounded.DeleteOutline,
                label = "Uninstall",
                tint = Color(0xFFF87171),
                onClick = onUninstall
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DockShortcutContextSheet(
    item: ResolvedDockItem,
    onDismiss: () -> Unit,
    onLaunchShortcut: () -> Unit,
    onOpenParentApp: () -> Unit,
    onRemoveFromDock: () -> Unit,
    onAppInfo: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF0F172A),
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconView(
                    bitmap = item.icon,
                    contentDescription = item.label,
                    fallbackLabel = item.label,
                    badgeBitmap = item.parentApp?.icon,
                    size = 48.dp
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = item.label,
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Shortcut from ${item.parentApp?.label ?: item.entry.packageName}",
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = Color(0x22FFFFFF))
            Spacer(modifier = Modifier.height(6.dp))

            SheetActionRow(
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                label = "Open ${item.label}",
                onClick = onLaunchShortcut
            )
            if (item.parentApp != null) {
                SheetActionRow(
                    icon = Icons.Rounded.PushPin,
                    label = "Open ${item.parentApp.label}",
                    onClick = onOpenParentApp
                )
            }
            SheetActionRow(
                icon = Icons.Rounded.RemoveCircleOutline,
                label = "Remove from Dock",
                tint = Color(0xFFF87171),
                onClick = onRemoveFromDock
            )
            SheetActionRow(
                icon = Icons.Rounded.Info,
                label = "App Info",
                onClick = onAppInfo
            )
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    tint: Color = TextPrimary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ActionRowShape)
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
