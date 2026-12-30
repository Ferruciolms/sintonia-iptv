package com.sintonia.iptv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sintonia.iptv.ui.theme.SintoniaColors

@Immutable
data class SidebarCategoryItem(
    val id: String?, // null = "Todas"
    val label: String,
    val count: Int? = null,
    val icon: ImageVector? = null,
    val isPinned: Boolean = false,
    val isLocked: Boolean = false
)

/**
 * Vertical OLED Category Sidebar for TV & wide screens.
 * Replaces awkward horizontal category pills with instant vertical D-pad scrolling.
 */
@Composable
fun CategorySidebar(
    title: String,
    items: List<SidebarCategoryItem>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    containerColor: Color = Color(0xFF08080B),
    /** Bump to move the TV cursor to the selected category (first Back press). */
    focusSelectedRequest: Int = 0
) {
    val listState = rememberLazyListState()
    val selectedRequester = remember { FocusRequester() }
    LaunchedEffect(focusSelectedRequest) {
        if (focusSelectedRequest == 0) return@LaunchedEffect
        val index = items.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            listState.scrollToItem(index)
        }
        withFrameNanos { }
        runCatching { selectedRequester.requestFocus() }
    }

    Column(
        modifier = modifier
            .width(if (compact) 184.dp else 228.dp)
            .fillMaxHeight()
            .background(containerColor)
            .padding(top = if (compact) 10.dp else 18.dp, bottom = 10.dp)
    ) {
        Text(
            text = title,
            style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = if (compact) 14.dp else 18.dp)
        )
        Spacer(Modifier.height(if (compact) 8.dp else 14.dp))
        HorizontalDivider(color = Color(0x14FFFFFF))
        Spacer(Modifier.height(6.dp))

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = if (compact) 8.dp else 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxHeight()
        ) {
            items(items, key = { item -> if (item.id == null) "special:all" else "cat:${item.id}" }) { item ->
                CategorySidebarRow(
                    item = item,
                    selected = item.id == selectedId,
                    onClick = { onSelect(item.id) },
                    modifier = if (item.id == selectedId) {
                        Modifier.focusRequester(selectedRequester)
                    } else Modifier
                )
            }
        }
    }
}

@Composable
private fun CategorySidebarRow(
    item: SidebarCategoryItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val bg = when {
        focused -> Color.White
        selected -> Color.White.copy(alpha = 0.14f)
        else -> Color.Transparent
    }
    val fg = when {
        focused -> Color.Black
        selected -> Color.White
        else -> SintoniaColors.TextSecondary
    }
    val countColor = when {
        focused -> Color.Black.copy(alpha = 0.65f)
        selected -> Color.White.copy(alpha = 0.8f)
        else -> SintoniaColors.TextMuted
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .rememberTvFocus()
            .focusable(interactionSource = interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (selected && !focused) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White)
            )
            Spacer(Modifier.width(8.dp))
        }
        if (item.icon != null) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = item.label,
            style = if (selected || focused) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (item.isPinned) {
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.PushPin,
                contentDescription = null,
                tint = if (focused) Color.Black else SintoniaColors.Secondary,
                modifier = Modifier.size(13.dp)
            )
        }
        if (item.isLocked) {
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = if (focused) Color.Black else SintoniaColors.Warning,
                modifier = Modifier.size(13.dp)
            )
        }
        if (item.count != null && item.count > 0) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = item.count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = countColor
            )
        }
    }
}

/**
 * Compact phone selector button that opens a clean searchable vertical category sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileCategoryDropdown(
    title: String,
    items: List<SidebarCategoryItem>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var openSheet by remember { mutableStateOf(false) }
    val selectedItem = items.firstOrNull { it.id == selectedId } ?: items.firstOrNull()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = Color.White)
        Surface(
            shape = RoundedCornerShape(50),
            color = SintoniaColors.SurfaceElevated,
            border = BorderStroke(1.dp, SintoniaColors.Border),
            modifier = Modifier.clickable { openSheet = true }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = selectedItem?.label ?: "Todas",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Categorias", tint = SintoniaColors.TextSecondary, modifier = Modifier.size(18.dp))
            }
        }
    }

    if (openSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var filterQuery by remember { mutableStateOf("") }
        val filtered = remember(filterQuery, items) {
            if (filterQuery.isBlank()) items
            else items.filter { it.label.contains(filterQuery.trim(), ignoreCase = true) }
        }

        ModalBottomSheet(
            onDismissRequest = { openSheet = false },
            sheetState = sheetState,
            containerColor = Color(0xFF0E0E12)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text("Categorias • $title", style = MaterialTheme.typography.titleLarge, color = Color.White)
                Spacer(Modifier.height(10.dp))
                if (items.size > 10) {
                    SintoniaTextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        placeholder = { Text("Filtrar categorias…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (filterQuery.isNotEmpty()) {
                                IconButton(onClick = { filterQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Limpar")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.heightIn(max = 420.dp)
                ) {
                    items(filtered, key = { item -> if (item.id == null) "special:all" else "cat:${item.id}" }) { item ->
                        CategorySidebarRow(
                            item = item,
                            selected = item.id == selectedId,
                            onClick = {
                                onSelect(item.id)
                                openSheet = false
                            }
                        )
                    }
                }
            }
        }
    }
}
