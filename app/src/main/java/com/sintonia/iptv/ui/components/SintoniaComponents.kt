package com.sintonia.iptv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.sintonia.iptv.SintoniaImages
import com.sintonia.iptv.data.local.CategoryEntity
import com.sintonia.iptv.ui.theme.LocalIsTv
import com.sintonia.iptv.ui.theme.LocalLowPerfDevice
import com.sintonia.iptv.ui.theme.SintoniaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FocusableCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(14.dp),
    containerColor: Color = SintoniaColors.SurfaceElevated,
    /** Holding OK on the remote, or a long touch. */
    onLongClick: (() -> Unit)? = null,
    /** Off for cells that sit edge to edge, where growing would cover the neighbours. */
    zoomOnFocus: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val isTv = LocalIsTv.current
    val lowPerf = LocalLowPerfDevice.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale = if (!zoomOnFocus) {
        1f
    } else if (lowPerf) {
        if (isFocused) 1.015f else 1f
    } else {
        animateFloatAsState(
            targetValue = if (isFocused) (if (isTv) 1.035f else 1.015f) else 1f,
            animationSpec = tween(120),
            label = "focus_scale"
        ).value
    }
    val borderColor = if (isFocused) SintoniaColors.FocusRing else Color.Transparent
    val borderWidth = if (isFocused) 2.dp else 0.dp

    Box(
        modifier = modifier
            .then(
                if (scale != 1f) Modifier.graphicsLayer { scaleX = scale; scaleY = scale }
                else Modifier
            )
            .then(
                if (isFocused && !lowPerf && !isTv) {
                    Modifier.shadow(
                        elevation = 10.dp,
                        shape = shape,
                        ambientColor = Color.White.copy(alpha = 0.2f),
                        spotColor = Color.White.copy(alpha = 0.28f)
                    )
                } else Modifier
            )
            .clip(shape)
            .background(if (isFocused) SintoniaColors.SurfaceHighlight else containerColor)
            .then(
                if (borderWidth > 0.dp) Modifier.border(borderWidth, borderColor, shape)
                else Modifier
            )
            .onFocusChanged { if (it.isFocused) onFocused?.invoke() }
            .rememberTvFocus()
            .then(
                if (onLongClick == null) {
                    Modifier.clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
                } else {
                    Modifier
                        .dpadPress(onClick, onLongClick)
                        .combinedClickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onClick,
                            onLongClick = onLongClick
                        )
                }
            ),
        content = content
    )
}

@Composable
fun TvPrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    val bg = when {
        !enabled -> SintoniaColors.SurfaceHighlight
        focused -> Color.White
        else -> Color.White.copy(alpha = 0.90f)
    }
    val fg = if (enabled) Color.Black else SintoniaColors.TextMuted

    Surface(
        shape = shape,
        color = bg,
        border = if (focused) BorderStroke(2.5.dp, SintoniaColors.Secondary) else null,
        modifier = modifier
            .rememberTvFocus()
            .clickable(enabled = enabled, interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(7.dp))
            }
            Text(label, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
        }
    }
}

@Composable
fun TvSecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    val bg = when {
        focused -> Color.White
        else -> Color(0x8818181D)
    }
    val fg = when {
        !enabled -> SintoniaColors.TextMuted
        focused -> Color.Black
        else -> Color.White
    }

    Surface(
        shape = shape,
        color = bg,
        border = BorderStroke(
            width = if (focused) 2.dp else 1.dp,
            color = if (focused) Color.White else SintoniaColors.Border
        ),
        modifier = modifier
            .rememberTvFocus()
            .clickable(enabled = enabled, interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (focused) Color.Black else (iconTint ?: fg),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(7.dp))
            }
            Text(label, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Full-row D-pad friendly toggle switch for Settings screens.
 * Pressing OK/Enter anywhere on the row toggles the switch with clear white focus feedback.
 */
@Composable
fun TvToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) Color.White else Color.Transparent)
            .then(
                if (focused) Modifier.border(2.dp, Color.White, shape)
                else Modifier
            )
            .rememberTvFocus()
            .clickable(interactionSource = interactionSource, indication = null) {
                onCheckedChange(!checked)
            }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (focused) Color.Black else SintoniaColors.TextPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (focused) Color.Black.copy(alpha = 0.72f) else SintoniaColors.TextSecondary
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = null, // handled by row click/OK for clean single TV focus stop
            colors = SwitchDefaults.colors(
                checkedThumbColor = if (focused) Color.White else Color.Black,
                checkedTrackColor = if (focused) SintoniaColors.Primary else Color.White,
                uncheckedThumbColor = SintoniaColors.TextSecondary,
                uncheckedTrackColor = SintoniaColors.SurfaceHighlight
            )
        )
    }
}

/**
 * D-pad focusable dialog option row used in Player Track/Speed/Source/Collection/EPG dialogs.
 */
@Composable
fun TvSelectableDialogRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    val bg = when {
        focused -> Color.White
        selected -> Color.White.copy(alpha = 0.18f)
        else -> SintoniaColors.SurfaceHighlight
    }
    val fg = when {
        focused -> Color.Black
        else -> Color.White
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .then(
                if (focused) Modifier.border(2.dp, SintoniaColors.Secondary, shape)
                else if (selected) Modifier.border(1.dp, Color.White.copy(alpha = 0.4f), shape)
                else Modifier
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!trailing.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelLarge,
                color = if (focused) Color.Black else SintoniaColors.Secondary
            )
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(
    title: String,
    posterUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    badge: String? = null,
    rating: Double = 0.0,
    progressFraction: Float? = null,
    width: Dp = 152.dp,
    onFocused: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val isTv = LocalIsTv.current
    val lowPerf = LocalLowPerfDevice.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale = if (lowPerf) {
        if (isFocused) 1.02f else 1f
    } else {
        animateFloatAsState(
            targetValue = if (isFocused) (if (isTv) 1.045f else 1.02f) else 1f,
            animationSpec = tween(120),
            label = "poster_scale"
        ).value
    }
    val artShape = RoundedCornerShape(12.dp)
    val imageModel = remember(posterUrl) {
        if (posterUrl.isNotBlank()) SintoniaImages.poster(context, posterUrl) else null
    }

    Column(
        modifier = modifier
            .width(width)
            .onFocusChanged { if (it.isFocused) onFocused?.invoke() }
            .rememberTvFocus()
            .focusable(interactionSource = interactionSource)
            .then(
                if (onLongClick != null) {
                    var longPressConsumed by remember { mutableStateOf(false) }
                    Modifier.onPreviewKeyEvent { keyEvent ->
                        val key = keyEvent.key
                        val isConfirmKey = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter
                        when {
                            isConfirmKey && keyEvent.type == KeyEventType.KeyDown -> {
                                val native = keyEvent.nativeKeyEvent
                                if (native.repeatCount == 0) {
                                    longPressConsumed = false
                                    false
                                } else if (!longPressConsumed && (native.isLongPress || native.repeatCount >= 1)) {
                                    longPressConsumed = true
                                    onLongClick()
                                    true
                                } else {
                                    longPressConsumed
                                }
                            }
                            isConfirmKey && keyEvent.type == KeyEventType.KeyUp && longPressConsumed -> {
                                longPressConsumed = false
                                true
                            }
                            else -> false
                        }
                    }
                } else Modifier
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .then(
                    if (scale != 1f) Modifier.graphicsLayer { scaleX = scale; scaleY = scale }
                    else Modifier
                )
                .clip(artShape)
                .background(SintoniaColors.SurfaceElevated)
                .then(
                    if (isFocused) Modifier.border(2.5.dp, SintoniaColors.FocusRing, artShape)
                    else Modifier
                )
        ) {
            if (imageModel != null) {
                AsyncImage(
                    model = imageModel,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = SintoniaColors.TextMuted,
                    modifier = Modifier
                        .size(40.dp)
                        .align(Alignment.Center)
                )
            }
            if (!badge.isNullOrBlank()) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xBF000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            if (rating > 0.0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xBF000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = SintoniaColors.Warning,
                        modifier = Modifier.size(11.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = String.format(Locale.US, "%.1f", rating),
                        style = MaterialTheme.typography.labelSmall,
                        color = SintoniaColors.TextPrimary
                    )
                }
            }
            if (progressFraction != null && progressFraction > 0f) {
                LinearProgressIndicator(
                    progress = { progressFraction.coerceIn(0f, 1f) },
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.25f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = if (isFocused) Color.White else SintoniaColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = SintoniaColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LandscapeMediaCard(
    title: String,
    subtitle: String,
    imageUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    isLive: Boolean = false,
    progressFraction: Float? = null,
    width: Dp = 252.dp,
    onFocused: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val isTv = LocalIsTv.current
    val lowPerf = LocalLowPerfDevice.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale = if (lowPerf) {
        if (isFocused) 1.02f else 1f
    } else {
        animateFloatAsState(
            targetValue = if (isFocused) (if (isTv) 1.04f else 1.02f) else 1f,
            animationSpec = tween(120),
            label = "landscape_scale"
        ).value
    }
    val artShape = RoundedCornerShape(14.dp)
    // Live logos sit inside 20 dp of padding on each side of a 16:9 card
    val density = LocalDensity.current
    val logoWidthPx = with(density) { (width - 40.dp).roundToPx() }
    val logoHeightPx = with(density) { (width * 9f / 16f - 40.dp).roundToPx() }
    val imageModel = remember(imageUrl, isLive, logoWidthPx) {
        if (imageUrl.isBlank()) null
        else if (isLive) SintoniaImages.logoCard(context, imageUrl, logoWidthPx, logoHeightPx)
        else SintoniaImages.landscape(context, imageUrl)
    }

    Column(
        modifier = modifier
            .width(width)
            .onFocusChanged { if (it.isFocused) onFocused?.invoke() }
            .rememberTvFocus()
            .focusable(interactionSource = interactionSource)
            .then(
                if (onLongClick != null) {
                    var longPressConsumed by remember { mutableStateOf(false) }
                    Modifier.onPreviewKeyEvent { keyEvent ->
                        val key = keyEvent.key
                        val isConfirmKey = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter
                        when {
                            isConfirmKey && keyEvent.type == KeyEventType.KeyDown -> {
                                val native = keyEvent.nativeKeyEvent
                                if (native.repeatCount == 0) {
                                    longPressConsumed = false
                                    false
                                } else if (!longPressConsumed && (native.isLongPress || native.repeatCount >= 1)) {
                                    longPressConsumed = true
                                    onLongClick()
                                    true
                                } else {
                                    longPressConsumed
                                }
                            }
                            isConfirmKey && keyEvent.type == KeyEventType.KeyUp && longPressConsumed -> {
                                longPressConsumed = false
                                true
                            }
                            else -> false
                        }
                    }
                } else Modifier
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .then(
                    if (scale != 1f) Modifier.graphicsLayer { scaleX = scale; scaleY = scale }
                    else Modifier
                )
                .clip(artShape)
                .background(SintoniaColors.SurfaceElevated)
                .then(
                    if (isFocused) Modifier.border(2.5.dp, SintoniaColors.FocusRing, artShape)
                    else Modifier
                )
        ) {
            if (imageModel != null) {
                AsyncImage(
                    model = imageModel,
                    contentDescription = title,
                    contentScale = if (isLive) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (isLive) 20.dp else 0.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.LiveTv,
                    contentDescription = null,
                    tint = SintoniaColors.TextMuted,
                    modifier = Modifier
                        .size(36.dp)
                        .align(Alignment.Center)
                )
            }
            if (isLive || !badge.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(9.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isLive) SintoniaColors.LiveRed else Color(0xBF000000))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    if (isLive) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        text = badge ?: "AO VIVO",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
            if (progressFraction != null && progressFraction > 0f) {
                LinearProgressIndicator(
                    progress = { progressFraction.coerceIn(0f, 1f) },
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.25f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = if (isFocused) Color.White else SintoniaColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = SintoniaColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CategoryFilterRow(
    categories: List<CategoryEntity>,
    selectedCategoryId: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "all") {
            CategoryPill(
                label = "Todas",
                selected = selectedCategoryId == null,
                onClick = { onSelect(null) }
            )
        }
        items(categories, key = { it.categoryId }) { cat ->
            CategoryPill(
                label = cat.name,
                selected = selectedCategoryId == cat.categoryId,
                onClick = { onSelect(cat.categoryId) }
            )
        }
    }
}

@Composable
fun CategoryPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val pillShape = RoundedCornerShape(50)
    val bg = when {
        focused -> Color.White
        selected -> Color.White.copy(alpha = 0.18f)
        else -> SintoniaColors.SurfaceElevated
    }
    val textColor = when {
        focused -> Color.Black
        selected -> Color.White
        else -> SintoniaColors.TextSecondary
    }
    val border = when {
        focused -> BorderStroke(2.dp, Color.White)
        selected -> BorderStroke(1.dp, Color.White.copy(alpha = 0.45f))
        else -> null
    }

    Surface(
        shape = pillShape,
        color = bg,
        border = border,
        modifier = modifier
            .rememberTvFocus()
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = textColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 8.dp)
        )
    }
}

object Formatters {
    private val ptBr = Locale("pt", "BR")

    private val timeFormat = ThreadLocal.withInitial { SimpleDateFormat("HH:mm", ptBr) }
    private val dateFormat = ThreadLocal.withInitial { SimpleDateFormat("dd/MM/yyyy", ptBr) }

    fun formatTime(epochMs: Long): String =
        timeFormat.get()!!.format(Date(epochMs))

    fun formatDate(epochSec: Long): String {
        if (epochSec <= 0L) return "Sem expiração"
        return dateFormat.get()!!.format(Date(epochSec * 1000L))
    }

    fun formatDurationMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600
        val mins = (totalSec % 3600) / 60
        val secs = totalSec % 60
        return if (hours > 0) String.format(ptBr, "%d:%02d:%02d", hours, mins, secs)
        else String.format(ptBr, "%02d:%02d", mins, secs)
    }

    fun formatRelativeTime(epochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (epochMs <= 0L) return "Nunca sincronizado"
        val diffMin = ((nowMs - epochMs) / 60_000L).coerceAtLeast(0L)
        return when {
            diffMin < 1 -> "agora mesmo"
            diffMin < 60 -> "há $diffMin min"
            diffMin < 24 * 60 -> "há ${diffMin / 60} h"
            else -> "há ${diffMin / (24 * 60)} d"
        }
    }
}

/**
 * TV-safe text input wrapper.
 * On touch devices (phone/tablet), behaves identically to [OutlinedTextField].
 * On Android TV / Fire TV Stick, D-pad focus rests on a focusable preview surface without
 * popping up the full-screen keyboard — the IME only opens when the user presses OK/Enter or clicks it.
 */
@Composable
fun SintoniaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    singleLine: Boolean = true,
    shape: Shape = RoundedCornerShape(12.dp),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    val isTv = LocalIsTv.current
    if (!isTv) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            label = label,
            placeholder = placeholder,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            singleLine = singleLine,
            shape = shape,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = visualTransformation
        )
        return
    }

    var isEditing by remember { mutableStateOf(false) }
    var restoreWrapperFocus by remember { mutableStateOf(false) }
    val wrapperFocusRequester = remember { FocusRequester() }
    val editorFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    fun finishEditing() {
        keyboardController?.hide()
        isEditing = false
        restoreWrapperFocus = true
    }

    LaunchedEffect(isEditing, restoreWrapperFocus) {
        if (isEditing) {
            runCatching { editorFocusRequester.requestFocus() }
            keyboardController?.show()
        } else if (restoreWrapperFocus) {
            restoreWrapperFocus = false
            runCatching { wrapperFocusRequester.requestFocus() }
        }
    }

    if (isEditing) {
        var hadFocus by remember { mutableStateOf(false) }
        val wrappedActions = KeyboardActions(
            onDone = {
                keyboardActions.onDone?.invoke(this)
                finishEditing()
            },
            onGo = {
                keyboardActions.onGo?.invoke(this)
                finishEditing()
            },
            onNext = {
                keyboardActions.onNext?.invoke(this)
                finishEditing()
            },
            onPrevious = {
                keyboardActions.onPrevious?.invoke(this)
                finishEditing()
            },
            onSearch = {
                keyboardActions.onSearch?.invoke(this)
                finishEditing()
            },
            onSend = {
                keyboardActions.onSend?.invoke(this)
                finishEditing()
            }
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier
                .focusRequester(editorFocusRequester)
                .onFocusChanged { state ->
                    if (state.isFocused) {
                        hadFocus = true
                    } else if (hadFocus) {
                        hadFocus = false
                        keyboardController?.hide()
                        isEditing = false
                    }
                }
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyUp &&
                        (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)
                    ) {
                        finishEditing()
                        true
                    } else {
                        false
                    }
                },
            enabled = enabled,
            label = label,
            placeholder = placeholder,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            singleLine = singleLine,
            shape = shape,
            keyboardOptions = keyboardOptions,
            keyboardActions = wrappedActions,
            visualTransformation = visualTransformation
        )
    } else {
        val interactionSource = remember { MutableInteractionSource() }
        val isFocused by interactionSource.collectIsFocusedAsState()
        val isPassword = visualTransformation is PasswordVisualTransformation
        val displayValue = if (isPassword && value.isNotEmpty()) "•".repeat(value.length.coerceAtMost(24)) else value

        Surface(
            shape = shape,
            color = SintoniaColors.SurfaceElevated.copy(alpha = if (enabled) 0.72f else 0.4f),
            border = BorderStroke(
                width = if (isFocused) 2.dp else 1.dp,
                color = when {
                    isFocused -> SintoniaColors.FocusRing
                    !enabled -> SintoniaColors.Border.copy(alpha = 0.4f)
                    else -> SintoniaColors.Border
                }
            ),
            modifier = modifier
                .focusRequester(wrapperFocusRequester)
                .rememberTvFocus()
                .onPreviewKeyEvent { keyEvent ->
                    if (enabled && keyEvent.type == KeyEventType.KeyUp &&
                        (keyEvent.key == Key.DirectionCenter || keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter)
                    ) {
                        isEditing = true
                        true
                    } else {
                        false
                    }
                }
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = { isEditing = true }
                )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (leadingIcon != null) {
                    Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                        leadingIcon()
                    }
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (label != null) {
                        Box {
                            androidx.compose.material3.ProvideTextStyle(
                                MaterialTheme.typography.labelSmall.copy(
                                    color = if (isFocused) SintoniaColors.FocusRing else SintoniaColors.TextSecondary
                                )
                            ) {
                                label()
                            }
                        }
                    }
                    if (displayValue.isNotEmpty()) {
                        Text(
                            text = displayValue,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (enabled) Color.White else SintoniaColors.TextMuted,
                            maxLines = if (singleLine) 1 else 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (placeholder != null) {
                        androidx.compose.material3.ProvideTextStyle(
                            MaterialTheme.typography.bodyLarge.copy(color = SintoniaColors.TextMuted)
                        ) {
                            placeholder()
                        }
                    } else if (label == null) {
                        Text(
                            text = " ",
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
                if (isFocused && enabled) {
                    Text(
                        text = "OK p/ editar",
                        style = MaterialTheme.typography.labelSmall,
                        color = SintoniaColors.TextSecondary
                    )
                }
                if (trailingIcon != null) {
                    trailingIcon()
                }
            }
        }
    }
}

/**
 * Monochrome OLED context menu opened on long-press (holding OK on Fire TV / Android TV
 * or pressing and holding on touch) for History items across Biblioteca, Filmes and Séries.
 */
@Composable
fun HistoryItemOptionsDialog(
    title: String,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val isTv = LocalIsTv.current
    val removeFocus = remember { FocusRequester() }
    // Swallow trailing KeyDown repeats and KeyUp from the long-press OK that opened this dialog
    var readyForConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (isTv) {
            runCatching { removeFocus.requestFocus() }
        }
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xF5121216),
            border = BorderStroke(1.dp, SintoniaColors.Border),
            modifier = Modifier.onPreviewKeyEvent { keyEvent ->
                val key = keyEvent.key
                val isConfirmKey = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter
                if (!isConfirmKey) return@onPreviewKeyEvent false
                when (keyEvent.type) {
                    KeyEventType.KeyDown -> {
                        if (keyEvent.nativeKeyEvent.repeatCount == 0) {
                            readyForConfirm = true
                            false
                        } else {
                            !readyForConfirm
                        }
                    }
                    KeyEventType.KeyUp -> {
                        if (!readyForConfirm) {
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                TvSecondaryButton(
                    label = "Remover do histórico",
                    icon = Icons.Rounded.DeleteOutline,
                    iconTint = SintoniaColors.LiveRed,
                    onClick = {
                        onDismiss()
                        onRemove()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(removeFocus)
                )
            }
        }
    }
}

/** Runs [action] when [key] changes, but not when the screen is merely shown again. */
@Composable
fun OnValueChanged(key: String, action: suspend () -> Unit) {
    var applied by rememberSaveable { mutableStateOf(key) }
    LaunchedEffect(key) {
        if (key != applied) {
            applied = key
            action()
        }
    }
}

/** TV shows 5 posters per row, so two whole rows fit on a 960x540 dp screen. */
fun vodGridCells(isTv: Boolean): GridCells =
    if (isTv) GridCells.Fixed(5) else GridCells.Adaptive(minSize = 148.dp)
