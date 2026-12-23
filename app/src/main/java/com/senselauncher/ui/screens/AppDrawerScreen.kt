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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.senselauncher.data.apps.AppCategory
import com.senselauncher.data.apps.AppInfo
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

private val DrawerBg = Color(0xEB020617)
private val SearchInputBg = Color(0xFF1E293B)
private val DrawerSearchShape = RoundedCornerShape(24.dp)
private val CloseBtnShape = RoundedCornerShape(22.dp)
private val ChipShape = RoundedCornerShape(999.dp)
private val CardShape16 = RoundedCornerShape(16.dp)
private val CardShape18 = RoundedCornerShape(18.dp)
private val TileShape = RoundedCornerShape(14.dp)
private val HandleShape = RoundedCornerShape(999.dp)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppDrawerScreen(
    state: LauncherUiState,
    gridState: LazyGridState,
    nestedScrollConnection: NestedScrollConnection,
    appLookup: (String) -> AppInfo?,
    focusSearchOnOpen: Boolean,
    onSearchFocusConsumed: () -> Unit,
    onSearchChanged: (String) -> Unit,
    onCategorySelected: (AppCategory) -> Unit,
    onLaunchApp: (String, LaunchSource) -> Unit,
    onLongPressApp: (AppInfo) -> Unit,
    onWebSearch: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(focusSearchOnOpen) {
        if (focusSearchOnOpen) {
            // Brief delay ensures the TextField is attached and laid out before requesting IME
            delay(80L)
            runCatching { searchFocusRequester.requestFocus() }
            keyboardController?.show()
            onSearchFocusConsumed()
        }
    }

    val topStrip = remember(state.predictions, state.appIndex, state.searchQuery, state.selectedCategory) {
        if (state.searchQuery.isBlank() && state.selectedCategory == AppCategory.ALL && state.predictions.isNotEmpty()) {
            state.predictions.take(4).mapNotNull { appLookup(it.packageName) }
        } else {
            emptyList()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DrawerBg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .imePadding()
            .padding(horizontal = 16.dp)
    ) {
        // Subtle grab handle at top
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(4.dp)
                    .clip(HandleShape)
                    .background(Color(0x44FFFFFF))
            )
        }

        // Header & close button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Search input
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(DrawerSearchShape)
                    .background(SearchInputBg)
                    .border(1.dp, GlassBorder, DrawerSearchShape)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            text = "Search apps, acronyms, math…",
                            color = TextMuted,
                            fontSize = 15.sp
                        )
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChanged,
                        singleLine = true,
                        textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
                        cursorBrush = SolidColor(SkyAccent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                val topMatch = state.searchResults.firstOrNull()
                                if (topMatch != null) {
                                    onLaunchApp(topMatch.packageName, LaunchSource.SEARCH)
                                } else if (state.searchQuery.isNotBlank()) {
                                    onWebSearch(state.searchQuery)
                                }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester)
                    )
                }
                if (state.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChanged("") }, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CloseBtnShape)
                    .background(SearchInputBg)
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Back to Home",
                    tint = TextPrimary
                )
            }
        }

        // Category chips
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(
                items = AppCategory.entries,
                key = { it.name },
                contentType = { "chip" }
            ) { cat ->
                val selected = cat == state.selectedCategory
                Box(
                    modifier = Modifier
                        .clip(ChipShape)
                        .background(if (selected) SkyAccent else SearchInputBg)
                        .border(
                            width = 1.dp,
                            color = if (selected) SkyAccent else GlassBorder,
                            shape = ChipShape
                        )
                        .clickable { onCategorySelected(cat) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = cat.label,
                        color = if (selected) Color(0xFF020617) else TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Inline math answer card
        if (state.mathResult != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clip(CardShape16)
                    .background(Color(0xCC064E3B))
                    .border(1.dp, Color(0x5534D399), CardShape16)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Calculate,
                    contentDescription = null,
                    tint = EmeraldAccent,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(text = state.searchQuery, color = TextSecondary, fontSize = 12.sp)
                    Text(
                        text = "= ${state.mathResult}",
                        color = TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Apps grid with nested scroll hooked to interactive drawer close
        val launchSource = if (state.searchQuery.isNotBlank()) LaunchSource.SEARCH else LaunchSource.DRAWER

        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(4),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
            modifier = Modifier
                .weight(1f)
                .nestedScroll(nestedScrollConnection)
        ) {
            if (topStrip.isNotEmpty()) {
                item(
                    key = "suggested_strip",
                    span = { GridItemSpan(4) },
                    contentType = "suggested"
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CardShape18)
                            .background(GlassCard)
                            .border(1.dp, GlassBorder, CardShape18)
                            .padding(vertical = 10.dp, horizontal = 8.dp)
                    ) {
                        Text(
                            text = "SUGGESTED NOW",
                            color = SkyAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceAround
                        ) {
                            topStrip.forEach { app ->
                                DrawerAppTile(
                                    app = app,
                                    onClick = { onLaunchApp(app.packageName, LaunchSource.PREDICTION) },
                                    onLongClick = { onLongPressApp(app) }
                                )
                            }
                        }
                    }
                }
            }

            items(
                items = state.searchResults,
                key = { it.packageName },
                contentType = { "app" }
            ) { app ->
                DrawerAppTile(
                    app = app,
                    onClick = { onLaunchApp(app.packageName, launchSource) },
                    onLongClick = { onLongPressApp(app) },
                    modifier = Modifier.animateItem(
                        fadeInSpec = spring(stiffness = Spring.StiffnessMedium),
                        placementSpec = spring(stiffness = Spring.StiffnessMediumLow)
                    )
                )
            }

            // Web search fallback when query is entered
            if (state.searchQuery.isNotBlank()) {
                item(
                    key = "web_search",
                    span = { GridItemSpan(4) },
                    contentType = "web_search"
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(CardShape16)
                            .background(SearchInputBg)
                            .border(1.dp, GlassBorder, CardShape16)
                            .clickable { onWebSearch(state.searchQuery) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TravelExplore,
                            contentDescription = null,
                            tint = SkyAccent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Search web for \"${state.searchQuery}\"",
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawerAppTile(
    app: AppInfo,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "drawer_press_scale"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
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
            .padding(vertical = 4.dp, horizontal = 2.dp)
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
