package com.chayu.ainv.ui.memory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chayu.ainv.ui.theme.DividerColor
import com.chayu.ainv.ui.theme.ErrorRed
import com.chayu.ainv.ui.theme.TeaGreen
import com.chayu.ainv.ui.theme.TeaGreenLight
import com.chayu.ainv.ui.theme.TextSecondary
import com.chayu.ainv.ui.theme.TextTertiary
import com.chayu.ainv.ui.theme.WarmBackground
import com.chayu.ainv.ui.theme.WarmSurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryScreen(
    onBack: () -> Unit,
    vm: MemoryViewModel = viewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val star by vm.star.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<MemoryCardItem?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var pendingStarDelete by remember { mutableStateOf<StarNode?>(null) }

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = WarmBackground,
        topBar = {
            TopAppBar(
                title = { Text("记忆库") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (star.viewMode == MemoryViewMode.LIST && state.count > 0) {
                        TextButton(onClick = { confirmClear = true }) {
                            Text("清空", color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    IconButton(onClick = {
                        vm.setViewMode(
                            if (star.viewMode == MemoryViewMode.STAR) MemoryViewMode.LIST else MemoryViewMode.STAR
                        )
                    }) {
                        if (star.viewMode == MemoryViewMode.STAR) {
                            Icon(Icons.AutoMirrored.Filled.List, contentDescription = "切换到列表")
                        } else {
                            Icon(Icons.Filled.Hub, contentDescription = "切换到星图")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = WarmBackground)
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (star.viewMode == MemoryViewMode.STAR) {
                StarPane(
                    state = state,
                    star = star,
                    vm = vm,
                    onRequestDelete = { pendingStarDelete = it }
                )
            } else {
                ListPane(
                    state = state,
                    vm = vm,
                    onRequestDelete = { pendingDelete = it }
                )
            }
        }
    }

    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除这条记忆") },
            text = { Text("删除后它不会再被注入到对话，也无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(item)
                    pendingDelete = null
                }) {
                    Text("删除", color = ErrorRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            }
        )
    }

    pendingStarDelete?.let { node ->
        AlertDialog(
            onDismissRequest = { pendingStarDelete = null },
            title = { Text("删除这条记忆") },
            text = { Text("只删这一条，不影响其它记忆。删除后不可恢复，它也不会再被注入到对话。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteStar(StarKey(node.kind, node.id))
                    pendingStarDelete = null
                }) {
                    Text("删除", color = ErrorRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingStarDelete = null }) { Text("取消") }
            }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空当前分类") },
            text = {
                Text(
                    if (state.tab == MemoryTab.PENDING) {
                        "将丢弃待总结队列里的 ${state.pending} 轮对话，无法恢复。"
                    } else {
                        "将删除「${state.tab.label}」下的全部 ${state.items.size} 条，同时清掉检索索引，无法恢复。"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearCurrent()
                    confirmClear = false
                }) {
                    Text("清空", color = ErrorRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun StarPane(
    state: MemoryUiState,
    star: StarUiState,
    vm: MemoryViewModel,
    onRequestDelete: (StarNode) -> Unit
) {
    val layout = star.layout
    val selectedNode = remember(star.selected, layout) {
        val key = star.selected ?: return@remember null
        layout?.nodes?.firstOrNull { it.kind == key.kind && it.id == key.id }
    }
    val neighbors = remember(layout, star.selected, star.filterKinds) {
        if (layout == null) emptyList()
        else neighborsOfNode(layout, star.selected).filter { it.node.kind in star.filterKinds }
    }
    val focusKind = remember(star.colorMode, star.legendFocus) {
        if (star.colorMode == StarColorMode.LAYER) {
            StarKind.entries.firstOrNull { it.name == star.legendFocus }
        } else {
            null
        }
    }
    val focusTopics = remember(star.colorMode, star.legendFocus, star.stats.topTopics, layout) {
        if (star.colorMode != StarColorMode.TOPIC) return@remember null
        val focus = star.legendFocus ?: return@remember null
        if (focus == StarStyle.OTHER_TOPIC_LABEL) {
            val top = star.stats.topTopics.map { it.first }.toSet()
            layout?.nodes?.map { it.topic }?.filter { it !in top }?.toSet().orEmpty()
        } else {
            setOf(focus)
        }
    }
    var resetViewTick by remember { mutableIntStateOf(0) }
    var bottomBarHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    Column(Modifier.fillMaxSize()) {
        StarStatsBar(
            stats = star.stats,
            hitCount = star.hitCount,
            searching = star.query.isNotBlank()
        )
        FilterRow(kinds = star.filterKinds, onSelect = vm::setFilter)
        StarSearchBar(
            value = star.query,
            onValueChange = vm::setStarQuery,
            onClear = { vm.setStarQuery("") }
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (layout == null) {
                StarLoading()
            } else {
                StarMapCanvas(
                    layout = layout,
                    kinds = star.filterKinds,
                    selected = star.selected,
                    colorMode = star.colorMode,
                    focusKind = focusKind,
                    focusTopics = focusTopics,
                    hits = star.hits,
                    hitCount = star.hitCount,
                    resetViewTick = resetViewTick,
                    onResetView = { resetViewTick += 1 },
                    onSelect = vm::selectStar,
                    modifier = Modifier.fillMaxSize()
                )
                if (layout.nodes.isEmpty()) {
                    EmptyStarPane(Modifier.align(Alignment.Center))
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(StarStyle.MAP_MARGIN_DP.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    if (star.rebuilding) {
                        Text(
                            text = "重排中…",
                            fontSize = StarStyle.LEGEND_TEXT_SP.sp,
                            color = StarStyle.CARD_TEXT_SECONDARY,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    StarLegend(
                        colorMode = star.colorMode,
                        focusKey = star.legendFocus,
                        topTopics = star.stats.topTopics,
                        onModeChange = vm::setColorMode,
                        onToggle = vm::toggleLegendFocus
                    )
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .onSizeChanged { bottomBarHeight = it.height }
                ) {
                    if (state.pending > 0 || state.message.isNotEmpty()) {
                        PendingBanner(
                            pending = state.pending,
                            summarizing = state.summarizing,
                            message = state.message,
                            onSummarize = vm::summarizeNow,
                            onDismissMessage = vm::dismissMessage
                        )
                    }
                    if (selectedNode != null && selectedNode.kind in star.filterKinds) {
                        SelectedNodeCard(
                            node = selectedNode,
                            neighbors = neighbors,
                            onSelectNeighbor = { vm.selectStar(StarKey(it.kind, it.id)) },
                            onRequestDelete = onRequestDelete
                        )
                    }
                }
                StarToolBar(
                    relayouting = star.rebuilding,
                    onResetView = { resetViewTick += 1 },
                    onRelayout = vm::relayoutStars,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(
                            end = StarStyle.MAP_MARGIN_DP.dp,
                            bottom = with(density) { bottomBarHeight.toDp() } + StarStyle.MAP_MARGIN_DP.dp
                        )
                )
            }
        }
    }
}

@Composable
private fun ListPane(
    state: MemoryUiState,
    vm: MemoryViewModel,
    onRequestDelete: (MemoryCardItem) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        TabRow(
            selectedTabIndex = state.tab.ordinal,
            containerColor = WarmBackground,
            contentColor = TeaGreen
        ) {
            MemoryTab.entries.forEach { tab ->
                Tab(
                    selected = state.tab == tab,
                    onClick = { vm.selectTab(tab) },
                    selectedContentColor = TeaGreen,
                    unselectedContentColor = TextSecondary,
                    text = { Text(tab.label, style = MaterialTheme.typography.bodySmall) }
                )
            }
        }

        Text(
            text = "共 ${state.count} 条",
            style = MaterialTheme.typography.bodySmall,
            color = TextTertiary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        if (state.tab == MemoryTab.LOGS) {
            OutlinedTextField(
                value = state.query,
                onValueChange = vm::setQuery,
                singleLine = true,
                placeholder = {
                    Text("按关键词搜索往事", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                },
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )
        }

        when {
            state.tab == MemoryTab.PENDING -> PendingPane(
                pending = state.pending,
                summarizing = state.summarizing,
                message = state.message,
                onSummarize = vm::summarizeNow,
                onDismissMessage = vm::dismissMessage
            )

            state.loading -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = 40.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Text("读取中…", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
            }

            state.items.isEmpty() -> EmptyPane(text = emptyText(state.tab, state.query))

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.items, key = { "${state.tab.name}-${it.id}" }) { item ->
                    MemoryCard(item = item, onDelete = { onRequestDelete(item) })
                }
            }
        }
    }
}

@Composable
private fun FilterRow(kinds: Set<StarKind>, onSelect: (Set<StarKind>) -> Unit) {
    val all = StarKind.entries.toSet()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = StarStyle.MAP_MARGIN_DP.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(StarStyle.CHIP_GAP_DP.dp)
    ) {
        FilterChip(
            selected = kinds == all,
            onClick = { onSelect(all) },
            label = { Text("全部", style = MaterialTheme.typography.bodySmall) }
        )
        StarKind.entries.forEach { kind ->
            FilterChip(
                selected = kinds == setOf(kind),
                onClick = { onSelect(setOf(kind)) },
                label = { Text(starKindLabel(kind), style = MaterialTheme.typography.bodySmall) }
            )
        }
    }
}

@Composable
private fun StarLoading() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(StarStyle.BG_TOP, StarStyle.BG_MID))),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "正在点亮星图…",
            style = MaterialTheme.typography.bodySmall,
            color = StarStyle.CARD_TEXT_SECONDARY
        )
    }
}

@Composable
private fun EmptyStarPane(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "还没有记忆。",
            style = MaterialTheme.typography.titleMedium,
            color = StarStyle.CARD_TEXT
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "聊几句之后，它们会在这里连成一片星图。",
            style = MaterialTheme.typography.bodySmall,
            color = StarStyle.CARD_TEXT_SECONDARY,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "去聊天",
            style = MaterialTheme.typography.bodySmall,
            color = TeaGreenLight
        )
    }
}

@Composable
private fun StarLegend(
    colorMode: StarColorMode,
    focusKey: String?,
    topTopics: List<Pair<String, Int>>,
    onModeChange: (StarColorMode) -> Unit,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = StarStyle.CARD_BG,
        shape = RoundedCornerShape(StarStyle.LEGEND_CORNER_DP.dp),
        border = BorderStroke(1.dp, StarStyle.CARD_BORDER),
        modifier = modifier.pointerInput(Unit) { detectTapGestures { } }
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = StarStyle.LEGEND_PADDING_H_DP.dp,
                vertical = StarStyle.LEGEND_PADDING_V_DP.dp
            )
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LegendModeTab("按层次", active = colorMode == StarColorMode.LAYER) {
                    onModeChange(StarColorMode.LAYER)
                }
                Spacer(Modifier.size(4.dp))
                LegendModeTab("按主题", active = colorMode == StarColorMode.TOPIC) {
                    onModeChange(StarColorMode.TOPIC)
                }
            }
            Spacer(Modifier.height(3.dp))
            if (colorMode == StarColorMode.LAYER) {
                StarKind.entries.forEach { kind ->
                    LegendItem(
                        color = starKindColor(kind),
                        label = starKindLabel(kind),
                        active = focusKey == kind.name
                    ) { onToggle(kind.name) }
                }
            } else {
                topTopics.forEach { (topic, _) ->
                    LegendItem(
                        color = StarStyle.topicColor(topic),
                        label = topic,
                        active = focusKey == topic
                    ) { onToggle(topic) }
                }
                LegendItem(
                    color = StarStyle.TOPIC_FALLBACK_COLOR,
                    label = StarStyle.OTHER_TOPIC_LABEL,
                    active = focusKey == StarStyle.OTHER_TOPIC_LABEL
                ) { onToggle(StarStyle.OTHER_TOPIC_LABEL) }
            }
        }
    }
}

@Composable
private fun LegendModeTab(text: String, active: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = StarStyle.LEGEND_TEXT_SP.sp,
        color = if (active) StarStyle.CARD_TEXT else StarStyle.CARD_TEXT_SECONDARY,
        maxLines = 1,
        modifier = Modifier
            .background(
                if (active) StarStyle.CARD_BORDER else Color.Transparent,
                RoundedCornerShape(6.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 5.dp, vertical = 2.dp)
    )
}

@Composable
private fun LegendItem(
    color: Color,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clickable { onClick() }
            .background(
                if (active) StarStyle.CARD_BORDER else Color.Transparent,
                RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 4.dp, vertical = 3.dp)
    ) {
        Box(
            Modifier
                .size(StarStyle.LEGEND_DOT_DP.dp)
                .background(color, CircleShape)
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = label,
            fontSize = StarStyle.LEGEND_TEXT_SP.sp,
            color = if (active) StarStyle.CARD_TEXT else StarStyle.CARD_TEXT_SECONDARY,
            maxLines = 1
        )
    }
}

@Composable
private fun PendingBanner(
    pending: Int,
    summarizing: Boolean,
    message: String,
    onSummarize: () -> Unit,
    onDismissMessage: () -> Unit
) {
    Surface(
        color = StarStyle.CARD_BG,
        shape = RoundedCornerShape(StarStyle.FLOAT_CARD_CORNER_DP.dp),
        border = BorderStroke(1.dp, StarStyle.CARD_BORDER),
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = StarStyle.MAP_MARGIN_DP.dp, vertical = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = StarStyle.FLOAT_CARD_PADDING_DP.dp,
                vertical = 4.dp
            )
        ) {
            if (pending > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "还有 $pending 轮对话没总结",
                        style = MaterialTheme.typography.bodySmall,
                        color = StarStyle.CARD_TEXT,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onSummarize, enabled = !summarizing) {
                        Text(if (summarizing) "总结中…" else "立即总结")
                    }
                }
            }
            if (message.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = StarStyle.CARD_TEXT_SECONDARY,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismissMessage) { Text("知道了") }
                }
            }
        }
    }
}

@Composable
private fun SelectedNodeCard(
    node: StarNode,
    neighbors: List<StarNeighbor>,
    onSelectNeighbor: (StarNode) -> Unit,
    onRequestDelete: (StarNode) -> Unit
) {
    val maxBodyHeight = LocalConfiguration.current.screenHeightDp.dp * StarStyle.DETAIL_MAX_HEIGHT_FRACTION
    Surface(
        color = StarStyle.CARD_BG,
        shape = RoundedCornerShape(StarStyle.DETAIL_CARD_CORNER_DP.dp),
        border = BorderStroke(1.dp, StarStyle.CARD_BORDER),
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(StarStyle.MAP_MARGIN_DP.dp)
    ) {
        Column(Modifier.padding(StarStyle.DETAIL_CARD_PADDING_DP.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = starKindLabel(node.kind),
                    fontSize = StarStyle.STAR_KIND_LABEL_SP.sp,
                    color = StarStyle.CARD_TEXT,
                    modifier = Modifier
                        .background(StarStyle.CARD_BORDER, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = formatTime(node.time),
                    style = MaterialTheme.typography.labelSmall,
                    color = StarStyle.CARD_TEXT_SECONDARY
                )
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = { onRequestDelete(node) },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "删除",
                        tint = StarStyle.CARD_DELETE,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = node.topic,
                style = MaterialTheme.typography.labelSmall,
                color = StarStyle.CARD_TEXT_SECONDARY
            )
            if (node.keywords.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                KeywordChips(keywords = node.keywords)
            }
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .heightIn(max = maxBodyHeight)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = node.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = StarStyle.CARD_TEXT
                )
            }
            if (neighbors.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "相关记忆",
                    fontSize = StarStyle.KEYWORD_TEXT_SP.sp,
                    color = StarStyle.CARD_TEXT_SECONDARY
                )
                Spacer(Modifier.height(2.dp))
                neighbors.forEach { neighbor ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectNeighbor(neighbor.node) }
                            .padding(vertical = 3.dp)
                    ) {
                        Box(
                            Modifier
                                .size(StarStyle.LEGEND_DOT_DP.dp)
                                .background(starKindColor(neighbor.node.kind), CircleShape)
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = relatedLabel(neighbor.node.label),
                            style = MaterialTheme.typography.bodySmall,
                            color = StarStyle.CARD_TEXT,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = "${(neighbor.strength * 100).roundToInt()}%",
                            fontSize = StarStyle.KEYWORD_TEXT_SP.sp,
                            color = StarStyle.CARD_TEXT_SECONDARY
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StarStatsBar(stats: StarStats, hitCount: Int, searching: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Text(
            text = "${stats.total} 颗星 · ${stats.edgeCount} 条连线 · 画像 ${stats.profileCount} / 约定 ${stats.ruleCount} / 流水 ${stats.logCount}",
            fontSize = StarStyle.STAT_TEXT_SP.sp,
            color = TextSecondary,
            maxLines = 1
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = spanText(stats.startTime, stats.endTime),
                fontSize = StarStyle.STAT_TEXT_SP.sp,
                color = TextTertiary,
                maxLines = 1
            )
            Text(
                text = "  ·  ",
                fontSize = StarStyle.STAT_TEXT_SP.sp,
                color = TextTertiary
            )
            Text(
                text = "孤点 ${(stats.isolateRatio * 100).roundToInt()}%",
                fontSize = StarStyle.STAT_TEXT_SP.sp,
                color = if (stats.isolateRatio > StarStyle.ISOLATE_WARN_RATIO) {
                    StarStyle.ISOLATE_WARN_COLOR
                } else {
                    TextTertiary
                },
                maxLines = 1
            )
            if (searching) {
                Spacer(Modifier.weight(1f))
                Text(
                    text = "命中 $hitCount 颗",
                    fontSize = StarStyle.STAT_TEXT_SP.sp,
                    color = TeaGreen,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun StarSearchBar(value: String, onValueChange: (String) -> Unit, onClear: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = StarStyle.MAP_MARGIN_DP.dp, vertical = 2.dp)
            .height(StarStyle.SEARCH_BAR_HEIGHT_DP.dp)
            .background(WarmSurface, RoundedCornerShape(StarStyle.SEARCH_BAR_CORNER_DP.dp))
            .border(1.dp, DividerColor, RoundedCornerShape(StarStyle.SEARCH_BAR_CORNER_DP.dp))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Filled.Search,
            contentDescription = null,
            tint = TextTertiary,
            modifier = Modifier.size(StarStyle.SEARCH_BAR_ICON_DP.dp)
        )
        Spacer(Modifier.size(8.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(TeaGreen),
            modifier = Modifier.weight(1f),
            decorationBox = { innerTextField ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            text = "搜正文 / 标签 / 主题",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary
                        )
                    }
                    innerTextField()
                }
            }
        )
        if (value.isNotEmpty()) {
            IconButton(onClick = onClear, modifier = Modifier.size(20.dp)) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "清除搜索",
                    tint = TextTertiary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun StarToolBar(
    relayouting: Boolean,
    onResetView: () -> Unit,
    onRelayout: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(StarStyle.TOOL_BUTTON_GAP_DP.dp)) {
        StarToolButton(Icons.Filled.CenterFocusStrong, "重置视角", true, onResetView)
        StarToolButton(Icons.Filled.Refresh, "重新布局", !relayouting, onRelayout)
    }
}

@Composable
private fun StarToolButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(StarStyle.TOOL_BUTTON_SIZE_DP.dp)
            .clip(CircleShape)
            .background(StarStyle.TOOL_BUTTON_BG)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = Color.White.copy(alpha = if (enabled) 1f else 0.4f),
            modifier = Modifier.size(StarStyle.TOOL_BUTTON_ICON_DP.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeywordChips(keywords: List<String>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        keywords.forEach { keyword ->
            Text(
                text = keyword,
                fontSize = StarStyle.KEYWORD_TEXT_SP.sp,
                color = StarStyle.CARD_TEXT_SECONDARY,
                maxLines = 1,
                modifier = Modifier
                    .background(
                        StarStyle.CARD_BORDER,
                        RoundedCornerShape(StarStyle.KEYWORD_CORNER_DP.dp)
                    )
                    .padding(
                        horizontal = StarStyle.KEYWORD_PADDING_H_DP.dp,
                        vertical = StarStyle.KEYWORD_PADDING_V_DP.dp
                    )
            )
        }
    }
}

private fun starKindLabel(kind: StarKind): String = when (kind) {
    StarKind.PROFILE -> "关于我"
    StarKind.RULE -> "约定与偏好"
    StarKind.LOG -> "记忆中"
}

private fun emptyText(tab: MemoryTab, query: String): String = when (tab) {
    MemoryTab.PROFILE -> "还没有画像，聊几轮会自动抽取"
    MemoryTab.RULES -> "还没有约定与偏好"
    MemoryTab.LOGS -> if (query.isBlank()) "还没有往事记录" else "没有匹配的往事"
    MemoryTab.PENDING -> "没有待总结的对话"
}

@Composable
private fun PendingPane(
    pending: Int,
    summarizing: Boolean,
    message: String,
    onSummarize: () -> Unit,
    onDismissMessage: () -> Unit
) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(40.dp))
            Text(
                if (pending > 0) "$pending 轮对话还没总结" else "没有待总结的对话",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "攒够轮数或隔一小时会自动总结，也可以现在手动跑一次",
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onSummarize, enabled = pending > 0 && !summarizing) {
                Text(if (summarizing) "总结中…" else "立即总结")
            }
            if (message.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(message, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Spacer(Modifier.size(8.dp))
                    TextButton(onClick = onDismissMessage) { Text("知道了") }
                }
            }
        }
    }
}

@Composable
private fun EmptyPane(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
        }
    }
}

@Composable
private fun MemoryCard(item: MemoryCardItem, onDelete: () -> Unit) {
    Surface(
        color = WarmSurface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(start = 14.dp, top = 12.dp, end = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatTime(item.time),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
                if (item.tag.isNotEmpty()) {
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = item.tag,
                        style = MaterialTheme.typography.labelSmall,
                        color = TeaGreen,
                        modifier = Modifier
                            .background(DividerColor, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "删除",
                        tint = TextTertiary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = item.topic,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                modifier = Modifier.padding(end = 10.dp)
            )

            Spacer(Modifier.height(6.dp))
            Text(
                text = item.body,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(end = 10.dp)
            )

            if (item.detail.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                    modifier = Modifier.padding(end = 10.dp)
                )
            }
        }
    }
}

private fun spanText(start: Long, end: Long): String {
    if (start <= 0L || end <= 0L) return "—"
    val full = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    val short = SimpleDateFormat("MM-dd", Locale.getDefault())
    val year = SimpleDateFormat("yyyy", Locale.getDefault())
    val sameYear = year.format(Date(start)) == year.format(Date(end))
    val tail = if (sameYear) short.format(Date(end)) else full.format(Date(end))
    return "${full.format(Date(start))} ~ $tail"
}

private fun relatedLabel(label: String): String =
    if (label.length <= StarStyle.RELATED_LABEL_CHARS) label
    else label.take(StarStyle.RELATED_LABEL_CHARS) + "…"

private fun formatTime(epochMillis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(epochMillis))
