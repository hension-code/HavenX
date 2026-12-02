package sh.haven.feature.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import sh.haven.core.data.preferences.ToolbarItem
import sh.haven.core.data.preferences.ToolbarKey
import sh.haven.core.data.preferences.ToolbarLayout

private val NAVIGATION_TOOLBAR_KEYS = setOf(
    ToolbarKey.ARROW_LEFT,
    ToolbarKey.ARROW_UP,
    ToolbarKey.ARROW_DOWN,
    ToolbarKey.ARROW_RIGHT,
    ToolbarKey.HOME,
    ToolbarKey.END,
    ToolbarKey.PGUP,
    ToolbarKey.PGDN,
)

private data class EditableToolbarItem(
    val uid: Long,
    val item: ToolbarItem,
)

private fun toolbarKeyDisplayLabel(key: ToolbarKey): String = when (key) {
    ToolbarKey.ARROW_UP -> "↑"
    ToolbarKey.ARROW_DOWN -> "↓"
    ToolbarKey.ARROW_LEFT -> "←"
    ToolbarKey.ARROW_RIGHT -> "→"
    else -> key.label
}

private fun toolbarItemDisplayLabel(item: ToolbarItem): String = when (item) {
    is ToolbarItem.BuiltIn -> toolbarKeyDisplayLabel(item.key)
    is ToolbarItem.Custom -> item.label
}

@Composable
internal fun ToolbarConfigDialog(
    layout: ToolbarLayout,
    layoutJson: String,
    zh: Boolean,
    onDismiss: () -> Unit,
    onSaveLayout: (ToolbarLayout) -> Unit,
    onSaveJson: (String) -> Unit,
) {
    var advancedMode by remember { mutableStateOf(false) }
    var draftLayout by remember(layout) { mutableStateOf(layout) }
    var draftJson by remember(layoutJson) { mutableStateOf(layoutJson) }

    if (advancedMode) {
        ToolbarJsonEditor(
            json = draftJson,
            zh = zh,
            onDismiss = onDismiss,
            onSave = onSaveJson,
            onSimpleMode = { currentJson ->
                if (ToolbarLayout.validate(currentJson) == null) {
                    draftLayout = ToolbarLayout.fromJson(currentJson)
                }
                draftJson = currentJson
                advancedMode = false
            },
        )
    } else {
        ToolbarVisualEditor(
            layout = draftLayout,
            onDismiss = onDismiss,
            onSave = onSaveLayout,
            onAdvancedMode = { currentLayout ->
                draftLayout = currentLayout
                draftJson = currentLayout.toJson()
                advancedMode = true
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolbarVisualEditor(
    layout: ToolbarLayout,
    onDismiss: () -> Unit,
    onSave: (ToolbarLayout) -> Unit,
    onAdvancedMode: (ToolbarLayout) -> Unit,
) {
    var nextUid by remember(layout) { mutableStateOf(0L) }
    fun wrapItems(items: List<ToolbarItem>): List<EditableToolbarItem> =
        items.map { EditableToolbarItem(uid = nextUid++, item = it) }

    var row1 by remember(layout) { mutableStateOf(wrapItems(layout.row1)) }
    var row2 by remember(layout) { mutableStateOf(wrapItems(layout.row2)) }
    // Preserve any extra rows configured via JSON (> 2 rows)
    val extraRows = remember(layout) {
        if (layout.rows.size > 2) layout.rows.drop(2) else emptyList()
    }

    // 0 = Row 1, 1 = Row 2, 2 = Add keys
    var selectedTab by remember { mutableIntStateOf(0) }
    // Target row when adding keys from the "Add keys" tab (0 = Row 1, 1 = Row 2)
    var addTargetRow by remember { mutableIntStateOf(0) }

    fun buildCurrentLayout(): ToolbarLayout =
        ToolbarLayout(listOf(row1.map { it.item }, row2.map { it.item }) + extraRows)

    val hapticFeedback = LocalHapticFeedback.current

    val row1ListState = rememberLazyListState()
    val row1ReorderableState = rememberReorderableLazyListState(row1ListState) { from, to ->
        row1 = row1.toMutableList().apply {
            add(to.index, removeAt(from.index))
        }
    }

    val row2ListState = rememberLazyListState()
    val row2ReorderableState = rememberReorderableLazyListState(row2ListState) { from, to ->
        row2 = row2.toMutableList().apply {
            add(to.index, removeAt(from.index))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.keyboard_toolbar)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(460.dp),
            ) {
                // Live two-row preview strip
                ToolbarPreviewCard(
                    row1 = row1.map { it.item },
                    row2 = row2.map { it.item },
                    activeRow = when (selectedTab) {
                        0 -> 0
                        1 -> 1
                        else -> addTargetRow
                    },
                    onSelectRow = { target ->
                        if (selectedTab == 2) {
                            addTargetRow = target
                        } else {
                            selectedTab = target
                            addTargetRow = target
                        }
                    },
                )

                Spacer(modifier = Modifier.height(6.dp))

                PrimaryTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = Color.Transparent,
                    divider = {},
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = {
                            selectedTab = 0
                            addTargetRow = 0
                        },
                        text = {
                            Text(
                                "${stringResource(R.string.toolbar_row_1)} (${row1.size})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 12.sp,
                            )
                        },
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = {
                            selectedTab = 1
                            addTargetRow = 1
                        },
                        text = {
                            Text(
                                "${stringResource(R.string.toolbar_row_2)} (${row2.size})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 12.sp,
                            )
                        },
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = {
                            Text(
                                stringResource(R.string.toolbar_add_keys),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 12.sp,
                            )
                        },
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                when (selectedTab) {
                    0, 1 -> {
                        val isRow1 = selectedTab == 0
                        val currentItems = if (isRow1) row1 else row2
                        val listState = if (isRow1) row1ListState else row2ListState
                        val reorderableState = if (isRow1) row1ReorderableState else row2ReorderableState

                        Text(
                            text = stringResource(R.string.toolbar_drag_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )

                        if (currentItems.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.toolbar_row_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                            ) {
                                items(currentItems, key = { it.uid }) { entry ->
                                    ReorderableItem(reorderableState, key = entry.uid) { isDragging ->
                                        val animatedElevation by animateDpAsState(
                                            targetValue = if (isDragging) 6.dp else 0.dp,
                                            animationSpec = tween(150),
                                        )
                                        val animatedScale by animateFloatAsState(
                                            targetValue = if (isDragging) 1.02f else 1f,
                                            animationSpec = tween(150),
                                        )

                                        Card(
                                            colors = CardDefaults.cardColors(
                                                containerColor = if (isDragging) {
                                                    MaterialTheme.colorScheme.surfaceVariant
                                                } else {
                                                    Color.Transparent
                                                },
                                            ),
                                            elevation = CardDefaults.cardElevation(defaultElevation = animatedElevation),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .animateItem()
                                                .graphicsLayer {
                                                    scaleX = animatedScale
                                                    scaleY = animatedScale
                                                },
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 2.dp, horizontal = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.DragHandle,
                                                    contentDescription = stringResource(R.string.toolbar_drag_to_reorder),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .padding(4.dp)
                                                        .draggableHandle(
                                                            onDragStarted = {
                                                                hapticFeedback.performHapticFeedback(
                                                                    HapticFeedbackType.GestureThresholdActivate,
                                                                )
                                                            },
                                                            onDragStopped = {
                                                                hapticFeedback.performHapticFeedback(
                                                                    HapticFeedbackType.GestureEnd,
                                                                )
                                                            },
                                                        ),
                                                )

                                                Spacer(modifier = Modifier.width(4.dp))

                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = toolbarItemDisplayLabel(entry.item),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    if (entry.item is ToolbarItem.Custom) {
                                                        Text(
                                                            text = entry.item.send,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            fontFamily = FontFamily.Monospace,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }

                                                TextButton(
                                                    onClick = {
                                                        if (isRow1) {
                                                            row1 = row1.filterNot { it.uid == entry.uid }
                                                            row2 = row2 + entry
                                                        } else {
                                                            row2 = row2.filterNot { it.uid == entry.uid }
                                                            row1 = row1 + entry
                                                        }
                                                    },
                                                ) {
                                                    Text(
                                                        text = if (isRow1) {
                                                            stringResource(R.string.toolbar_move_to_row2)
                                                        } else {
                                                            stringResource(R.string.toolbar_move_to_row1)
                                                        },
                                                        fontSize = 11.sp,
                                                    )
                                                }

                                                IconButton(
                                                    onClick = {
                                                        if (isRow1) {
                                                            row1 = row1.filterNot { it.uid == entry.uid }
                                                        } else {
                                                            row2 = row2.filterNot { it.uid == entry.uid }
                                                        }
                                                    },
                                                    modifier = Modifier.size(32.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = stringResource(R.string.toolbar_remove_key),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            }
                                            if (!isDragging && entry.uid != currentItems.last().uid) {
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(horizontal = 8.dp),
                                                    thickness = 0.5.dp,
                                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        val row1Keys = remember(row1) {
                            row1.mapNotNull { (it.item as? ToolbarItem.BuiltIn)?.key }.toSet()
                        }
                        val row2Keys = remember(row2) {
                            row2.mapNotNull { (it.item as? ToolbarItem.BuiltIn)?.key }.toSet()
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.toolbar_add_to_row),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FilterChip(
                                selected = addTargetRow == 0,
                                onClick = { addTargetRow = 0 },
                                label = { Text(stringResource(R.string.toolbar_row_1), fontSize = 12.sp) },
                            )
                            FilterChip(
                                selected = addTargetRow == 1,
                                onClick = { addTargetRow = 1 },
                                label = { Text(stringResource(R.string.toolbar_row_2), fontSize = 12.sp) },
                            )
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val functionKeys = ToolbarKey.entries.filter {
                                (it.isAction || it.isModifier) && it !in NAVIGATION_TOOLBAR_KEYS
                            }
                            val navKeys = ToolbarKey.entries.filter { it in NAVIGATION_TOOLBAR_KEYS }
                            val symbolKeys = ToolbarKey.entries.filter { !it.isAction && !it.isModifier }

                            fun toggleKey(key: ToolbarKey) {
                                when {
                                    key in row1Keys -> row1 = row1.filterNot {
                                        (it.item as? ToolbarItem.BuiltIn)?.key == key
                                    }
                                    key in row2Keys -> row2 = row2.filterNot {
                                        (it.item as? ToolbarItem.BuiltIn)?.key == key
                                    }
                                    addTargetRow == 0 -> row1 = row1 + EditableToolbarItem(
                                        uid = nextUid++,
                                        item = ToolbarItem.BuiltIn(key),
                                    )
                                    else -> row2 = row2 + EditableToolbarItem(
                                        uid = nextUid++,
                                        item = ToolbarItem.BuiltIn(key),
                                    )
                                }
                            }

                            ToolbarKeyPickerSection(
                                title = stringResource(R.string.function_keys),
                                keys = functionKeys,
                                row1Keys = row1Keys,
                                row2Keys = row2Keys,
                                onToggle = ::toggleKey,
                            )
                            ToolbarKeyPickerSection(
                                title = stringResource(R.string.toolbar_navigation_keys),
                                keys = navKeys,
                                row1Keys = row1Keys,
                                row2Keys = row2Keys,
                                onToggle = ::toggleKey,
                            )
                            ToolbarKeyPickerSection(
                                title = stringResource(R.string.symbols),
                                keys = symbolKeys,
                                row1Keys = row1Keys,
                                row2Keys = row2Keys,
                                onToggle = ::toggleKey,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(onClick = {
                    row1 = wrapItems(ToolbarLayout.DEFAULT.row1)
                    row2 = wrapItems(ToolbarLayout.DEFAULT.row2)
                }) {
                    Text(stringResource(R.string.reset))
                }
                TextButton(onClick = { onAdvancedMode(buildCurrentLayout()) }) {
                    Text(stringResource(R.string.edit_json))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
                TextButton(onClick = { onSave(buildCurrentLayout()) }) {
                    Text(stringResource(R.string.save))
                }
            }
        },
    )
}

@Composable
private fun ToolbarPreviewCard(
    row1: List<ToolbarItem>,
    row2: List<ToolbarItem>,
    activeRow: Int,
    onSelectRow: (Int) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ToolbarPreviewRow(
                tag = "R1",
                items = row1,
                highlighted = activeRow == 0,
                onClick = { onSelectRow(0) },
            )
            ToolbarPreviewRow(
                tag = "R2",
                items = row2,
                highlighted = activeRow == 1,
                onClick = { onSelectRow(1) },
            )
        }
    }
}

@Composable
private fun ToolbarPreviewRow(
    tag: String,
    items: List<ToolbarItem>,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val borderColor = if (highlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, borderColor, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        Text(
            text = tag,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (highlighted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.width(22.dp),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (items.isEmpty()) {
                Text(
                    text = "—",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                items.forEach { item ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = toolbarItemDisplayLabel(item),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolbarKeyPickerSection(
    title: String,
    keys: List<ToolbarKey>,
    row1Keys: Set<ToolbarKey>,
    row2Keys: Set<ToolbarKey>,
    onToggle: (ToolbarKey) -> Unit,
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            keys.forEach { key ->
                val rowTag = when {
                    key in row1Keys -> "R1"
                    key in row2Keys -> "R2"
                    else -> null
                }
                val label = toolbarKeyDisplayLabel(key)
                FilterChip(
                    selected = rowTag != null,
                    onClick = { onToggle(key) },
                    label = {
                        Text(
                            text = if (rowTag != null) "$label · $rowTag" else label,
                            fontSize = 12.sp,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun ToolbarJsonEditor(
    json: String,
    zh: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onSimpleMode: (String) -> Unit,
) {
    var text by remember(json) { mutableStateOf(json) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_toolbar_json)) },
        text = {
            Column(
                modifier = Modifier
                    .height(300.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = if (zh) {
                        "字符串 = 内置按键 ID，对象 = 自定义按键 {\"label\": \"...\", \"send\": \"...\"}"
                    } else {
                        "String = built-in key ID, Object = custom key {\"label\": \"...\", \"send\": \"...\"}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )

                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        error = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                    ),
                    isError = error != null,
                    supportingText = error?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = if (zh) {
                        "内置 ID：keyboard, esc, tab, shift, ctrl, alt, arrow_left, arrow_up, arrow_down, arrow_right, home, end, pgup, pgdn, sym_pipe, sym_tilde, sym_slash, sym_dash, sym_underscore, sym_equals, sym_plus, sym_backslash, sym_squote, sym_dquote, sym_semicolon, sym_colon, sym_bang, sym_question, sym_at, sym_hash, sym_dollar, sym_percent, sym_caret, sym_amp, sym_star, sym_lparen, sym_rparen, sym_lbracket, sym_rbracket, sym_lbrace, sym_rbrace, sym_lt, sym_gt, sym_backtick"
                    } else {
                        "Built-in IDs: keyboard, esc, tab, shift, ctrl, alt, arrow_left, arrow_up, arrow_down, arrow_right, home, end, pgup, pgdn, sym_pipe, sym_tilde, sym_slash, sym_dash, sym_underscore, sym_equals, sym_plus, sym_backslash, sym_squote, sym_dquote, sym_semicolon, sym_colon, sym_bang, sym_question, sym_at, sym_hash, sym_dollar, sym_percent, sym_caret, sym_amp, sym_star, sym_lparen, sym_rparen, sym_lbracket, sym_rbracket, sym_lbrace, sym_rbrace, sym_lt, sym_gt, sym_backtick"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 9.sp,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val validationError = ToolbarLayout.validate(text)
                if (validationError != null) {
                    error = validationError
                } else {
                    onSave(text)
                }
            }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    text = ToolbarLayout.DEFAULT.toJson()
                    error = null
                }) {
                    Text(stringResource(R.string.reset))
                }
                TextButton(onClick = { onSimpleMode(text) }) {
                    Text(stringResource(R.string.simple))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
            }
        },
    )
}
