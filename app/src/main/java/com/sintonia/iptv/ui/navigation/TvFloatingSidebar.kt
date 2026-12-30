package com.sintonia.iptv.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sintonia.iptv.BuildConfig
import com.sintonia.iptv.sync.ActiveSyncStatus
import com.sintonia.iptv.ui.theme.LocalLowPerfDevice
import com.sintonia.iptv.ui.theme.SintoniaColors
import kotlinx.coroutines.flow.StateFlow

internal val TV_SIDEBAR_COLLAPSED_WIDTH = 64.dp
internal val TV_SIDEBAR_EXPANDED_WIDTH = 236.dp
internal val TV_SIDEBAR_START_INSET = 10.dp
internal val TV_CONTENT_START_PADDING = 68.dp

private object TvSidebarPalette {
    // Pure neutral OLED charcoal glass matching SintoniaColors (Apple TV+ aesthetic)
    val CardTopExpanded = Color(0xF716161B)
    val CardBottomExpanded = Color(0xFA0B0B0E)
    val CardCollapsedBg = Color(0xF0121216)
    val CardBorderExpanded = Color(0x38FFFFFF)
    val CardBorderCollapsed = Color(0x28FFFFFF)

    val ScrimLeft = Color(0xA6000000)
    val ScrimMid = Color(0x45000000)

    val BrandBadgeBg = Color(0x1CFFFFFF)
    val BrandBadgeBorder = Color(0x2EFFFFFF)

    val ItemFocusedBg = Color(0xFFFFFFFF)
    val ItemFocusedFg = Color(0xFF000000)

    val ItemSelectedBg = Color(0x22FFFFFF)
    val ItemSelectedAccent = Color(0xFFFFFFFF)

    val ItemDefaultFg = Color(0xFFEBEBF0)
    val ItemDefaultIconExpanded = Color(0xFFD1D1D6)
    val ItemDefaultIconCollapsed = Color(0x9EFFFFFF)

    val Divider = Color(0x1AFFFFFF)
}

internal val TvSidebarDestinations = listOf(
    TopDestination.SEARCH,
    TopDestination.HOME,
    TopDestination.LIVE,
    TopDestination.EPG,
    TopDestination.MOVIES,
    TopDestination.SERIES,
    TopDestination.FAVORITES,
    TopDestination.SETTINGS
)

private fun TopDestination.tvSidebarLabel(): String = when (this) {
    TopDestination.SEARCH -> "Pesquisar"
    TopDestination.HOME -> "Início"
    TopDestination.LIVE -> "TV"
    TopDestination.EPG -> "Guia"
    TopDestination.MOVIES -> "Filmes"
    TopDestination.SERIES -> "Séries"
    TopDestination.FAVORITES -> "Minha lista"
    TopDestination.SETTINGS -> "Configurações"
}

private fun TopDestination.tvSidebarIcon(highlighted: Boolean): ImageVector = when (this) {
    TopDestination.SEARCH -> Icons.Rounded.Search
    TopDestination.HOME -> Icons.Rounded.Home
    TopDestination.LIVE -> Icons.Rounded.LiveTv
    TopDestination.EPG -> Icons.Rounded.CalendarMonth
    TopDestination.MOVIES -> Icons.Rounded.Movie
    TopDestination.SERIES -> Icons.Rounded.VideoLibrary
    TopDestination.FAVORITES -> if (highlighted) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder
    TopDestination.SETTINGS -> Icons.Rounded.Settings
}

/**
 * OLED sidebar for Android TV:
 * - Minimized (unfocused): icon rail attached to the left edge, from top to bottom.
 * - Expanded (focused): floats as a rounded card over content, only while it is being used.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TvFloatingSidebarOverlay(
    expanded: Boolean,
    currentRoute: String?,
    activeProfileName: String,
    syncStatusFlow: StateFlow<ActiveSyncStatus>,
    itemRequesters: Map<TopDestination, FocusRequester>,
    onExpandedChanged: (Boolean) -> Unit,
    onSelectDestination: (TopDestination) -> Unit,
    onOpenProfiles: () -> Unit,
    onTriggerSync: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lowPerf = LocalLowPerfDevice.current
    val dismissInteraction = remember { MutableInteractionSource() }
    val cardWidth = if (lowPerf) {
        if (expanded) TV_SIDEBAR_EXPANDED_WIDTH else TV_SIDEBAR_COLLAPSED_WIDTH
    } else {
        animateDpAsState(
            targetValue = if (expanded) TV_SIDEBAR_EXPANDED_WIDTH else TV_SIDEBAR_COLLAPSED_WIDTH,
            animationSpec = tween(150),
            label = "tv_floating_sidebar_width"
        ).value
    }
    val showLabels = expanded && (lowPerf || cardWidth >= 132.dp)
    val cardShape = if (expanded) RoundedCornerShape(20.dp) else RectangleShape

    Box(modifier = modifier.fillMaxSize()) {
        // Subtle dark scrim only while expanded so content remains visible behind the floating card
        AnimatedVisibility(
            visible = expanded,
            enter = if (lowPerf) EnterTransition.None else fadeIn(tween(130)),
            exit = if (lowPerf) ExitTransition.None else fadeOut(tween(100)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to TvSidebarPalette.ScrimLeft,
                            0.42f to TvSidebarPalette.ScrimMid,
                            1.0f to Color.Transparent
                        )
                    )
                    .clickable(
                        interactionSource = dismissInteraction,
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        // Persistent: edge-to-edge icon rail when unfocused, floating card when focused
        Surface(
            shape = cardShape,
            color = Color.Transparent,
            border = if (expanded) BorderStroke(1.dp, TvSidebarPalette.CardBorderExpanded) else null,
            shadowElevation = if (expanded && !lowPerf) 18.dp else 0.dp,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .then(
                    if (expanded) {
                        Modifier.padding(start = TV_SIDEBAR_START_INSET, top = 16.dp, bottom = 16.dp)
                    } else Modifier
                )
                .width(cardWidth)
                .then(if (expanded) Modifier.wrapContentHeight() else Modifier.fillMaxHeight())
                .onFocusChanged { focusState ->
                    onExpandedChanged(focusState.hasFocus)
                }
        ) {
            val bgModifier = if (expanded) {
                Modifier.background(
                    Brush.verticalGradient(
                        listOf(
                            TvSidebarPalette.CardTopExpanded,
                            TvSidebarPalette.CardBottomExpanded
                        )
                    )
                )
            } else {
                Modifier.background(TvSidebarPalette.CardCollapsedBg)
            }

            // Items stay centred, so they do not move when the rail turns into the card
            Box(contentAlignment = Alignment.Center, modifier = bgModifier) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(
                            horizontal = if (expanded) 10.dp else 7.dp,
                            vertical = 12.dp
                        )
                ) {
                    TvSidebarBrandHeader(
                        showFullBrand = showLabels,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(30.dp)
                            .padding(bottom = 4.dp)
                    )

                    TvSidebarDestinations.forEachIndexed { index, dest ->
                        val selected = currentRoute == dest.route
                        val isFirst = index == 0
                        val requester = itemRequesters.getValue(dest)
                        FloatingSidebarItem(
                            icon = dest.tvSidebarIcon(highlighted = selected),
                            focusedIcon = dest.tvSidebarIcon(highlighted = true),
                            label = dest.tvSidebarLabel(),
                            selected = selected,
                            expanded = expanded,
                            showLabel = showLabels,
                            height = 36.dp,
                            iconSize = 20.dp,
                            modifier = Modifier
                                .focusRequester(requester)
                                .focusProperties {
                                    left = FocusRequester.Cancel
                                    if (isFirst) up = FocusRequester.Cancel
                                }
                                .onPreviewKeyEvent { keyEvent ->
                                    if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.DirectionRight) {
                                        onDismiss()
                                        true
                                    } else {
                                        false
                                    }
                                },
                            onClick = { onSelectDestination(dest) }
                        )
                    }

                    HorizontalDivider(
                        color = TvSidebarPalette.Divider,
                        modifier = Modifier.padding(
                            horizontal = if (expanded) 8.dp else 4.dp,
                            vertical = 4.dp
                        )
                    )

                    FloatingSidebarItem(
                        icon = Icons.Rounded.Person,
                        focusedIcon = Icons.Rounded.Person,
                        label = activeProfileName,
                        selected = false,
                        expanded = expanded,
                        showLabel = showLabels,
                        height = 34.dp,
                        iconSize = 18.dp,
                        modifier = Modifier
                            .focusProperties {
                                left = FocusRequester.Cancel
                            }
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.DirectionRight) {
                                    onDismiss()
                                    true
                                } else {
                                    false
                                }
                            },
                        onClick = onOpenProfiles
                    )

                    IsolatedFloatingSyncItem(
                        syncStatusFlow = syncStatusFlow,
                        expanded = expanded,
                        showLabel = showLabels,
                        onTriggerSync = onTriggerSync,
                        onDismiss = onDismiss
                    )
                }
                if (!expanded) {
                    Box(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(TvSidebarPalette.CardBorderCollapsed)
                    )
                }
            }
        }
    }
}

@Composable
private fun TvSidebarBrandHeader(
    showFullBrand: Boolean,
    modifier: Modifier = Modifier
) {
    if (showFullBrand) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = modifier.padding(horizontal = 10.dp)
        ) {
            Text(
                text = "Sintonia",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                color = Color.White,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = "IPTV",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = SintoniaColors.TextSecondary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(bottom = 2.dp)
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = SintoniaColors.TextSecondary.copy(alpha = 0.8f),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(TvSidebarPalette.BrandBadgeBg)
                    .border(0.75.dp, TvSidebarPalette.BrandBadgeBorder, RoundedCornerShape(8.dp))
            ) {
                Text(
                    text = "S",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun IsolatedFloatingSyncItem(
    syncStatusFlow: StateFlow<ActiveSyncStatus>,
    expanded: Boolean,
    showLabel: Boolean,
    onTriggerSync: () -> Unit,
    onDismiss: () -> Unit
) {
    val syncStatus by syncStatusFlow.collectAsStateWithLifecycle()
    FloatingSidebarItem(
        icon = Icons.Rounded.Sync,
        focusedIcon = Icons.Rounded.Sync,
        label = if (syncStatus.isRunning) "Atualizando…" else "Atualizar",
        selected = syncStatus.isRunning,
        expanded = expanded,
        showLabel = showLabel,
        height = 34.dp,
        iconSize = 18.dp,
        accentTint = if (syncStatus.isRunning) SintoniaColors.Secondary else null,
        modifier = Modifier
            .focusProperties {
                left = FocusRequester.Cancel
                down = FocusRequester.Cancel
            }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.DirectionRight) {
                    onDismiss()
                    true
                } else {
                    false
                }
            },
        onClick = {
            if (!syncStatus.isRunning) onTriggerSync()
        }
    )
}

@Composable
private fun FloatingSidebarItem(
    icon: ImageVector,
    focusedIcon: ImageVector,
    label: String,
    selected: Boolean,
    expanded: Boolean,
    showLabel: Boolean,
    height: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentTint: Color? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val itemShape = RoundedCornerShape(11.dp)

    val bg = when {
        focused -> TvSidebarPalette.ItemFocusedBg
        selected -> TvSidebarPalette.ItemSelectedBg
        else -> Color.Transparent
    }
    val fg = when {
        focused -> TvSidebarPalette.ItemFocusedFg
        accentTint != null -> accentTint
        selected -> Color.White
        else -> TvSidebarPalette.ItemDefaultFg
    }
    val iconTint = when {
        focused -> TvSidebarPalette.ItemFocusedFg
        accentTint != null -> accentTint
        selected -> Color.White
        expanded -> TvSidebarPalette.ItemDefaultIconExpanded
        else -> TvSidebarPalette.ItemDefaultIconCollapsed
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(itemShape)
            .background(bg)
            .focusable(interactionSource = interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = if (expanded) 11.dp else 0.dp)
    ) {
        if (expanded && selected && !focused) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accentTint ?: TvSidebarPalette.ItemSelectedAccent)
            )
            Spacer(Modifier.width(8.dp))
        }
        Icon(
            imageVector = if (focused) focusedIcon else icon,
            contentDescription = label,
            tint = iconTint,
            modifier = Modifier.size(iconSize)
        )
        if (showLabel) {
            Spacer(Modifier.width(13.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
