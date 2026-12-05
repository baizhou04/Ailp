package com.chayu.ainv.ui.memory

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chayu.ainv.data.model.LogItem
import com.chayu.ainv.data.model.ProfileItem
import com.chayu.ainv.data.model.RuleItem
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class StarKind { PROFILE, RULE, LOG }

/** 记忆条目在各自表里有独立自增 id，跨表会撞号，所以选中态用 (类型, id) 定位 */
data class StarKey(val kind: StarKind, val id: Long)

data class StarNode(
    val id: Long,
    val kind: StarKind,
    val label: String,
    val detail: String,
    val topic: String,
    val time: Long,
    val weight: Float,
    val keywords: List<String> = emptyList()
)

data class StarEdge(val from: Int, val to: Int, val strength: Float)

data class StarLayout(
    val nodes: List<StarNode>,
    val edges: List<StarEdge>,
    val xs: FloatArray,
    val ys: FloatArray,
    val zs: FloatArray,
    val degrees: IntArray,
    val hubs: BooleanArray
)

/** 星点着色口径：层次 = 三类记忆，主题 = 话题调色板 */
enum class StarColorMode { LAYER, TOPIC }

/** 信息条用的聚合数字，随布局算一次，绘制与重组都不再重算 */
data class StarStats(
    val total: Int = 0,
    val edgeCount: Int = 0,
    val profileCount: Int = 0,
    val ruleCount: Int = 0,
    val logCount: Int = 0,
    val startTime: Long = 0L,
    val endTime: Long = 0L,
    val isolateRatio: Float = 0f,
    val topTopics: List<Pair<String, Int>> = emptyList()
)

/** 详情卡里的相邻记忆：强度即连边权重，用于展示“为什么相关” */
data class StarNeighbor(val node: StarNode, val strength: Float)

internal object StarStyle {
    val BG_TOP = Color(0xFF0A0D15)
    val BG_MID = Color(0xFF141A28)
    val BG_GLOW = Color(0x33243A5C)
    val DUST = Color(0xFFFFFFFF)
    const val DUST_COUNT = 90
    const val DUST_ALPHA_MIN = 0.10f
    const val DUST_ALPHA_MAX = 0.35f

    val PROFILE_COLOR = Color(0xFFFFD79A)
    val RULE_COLOR = Color(0xFF7FE3C8)
    val LOG_COLOR = Color(0xFF8FB4FF)
    const val NODE_RADIUS_DP = 3.2f
    const val HALO_ALPHA = 0.25f
    const val HALO_RADIUS_FACTOR = 3.2f
    const val NODE_ALPHA_MIN = 0.32f
    const val NODE_ALPHA_SPAN = 0.58f
    const val NODE_STALE_FACTOR = 0.8f

    val EDGE_COLOR = Color(0xFFB7C7E8)
    const val EDGE_STROKE_DP = 1f
    const val EDGE_ALPHA_MIN = 0.10f
    const val EDGE_ALPHA_SPAN = 0.45f

    const val TILT_DEG = 58f
    const val PITCH_DEFAULT_DEG = -8f
    const val PITCH_LIMIT_DEG = 25f
    const val PERSPECTIVE = 0.0016f
    const val ZOOM_MIN = 0.6f
    const val ZOOM_MAX = 2.5f
    const val HIT_RADIUS_DP = 26f
    const val AUTO_ROTATE_DEG_PER_SEC = 4f
    const val MAP_FILL_FRACTION = 0.42f

    const val ENTRY_DURATION_MS = 900f
    const val ENTRY_EDGE_START = 0.6f
    const val ENTRY_START_SCALE = 0.15f
    const val ENTRY_STAGGER = 0.45f

    const val BREATHE_SPEED = 1.6f
    const val BREATHE_BASE = 0.75f
    const val BREATHE_AMPLITUDE = 0.25f
    const val DIM_ALPHA = 0.35f
    const val PULSE_STEP_DP = 6f
    const val PULSE_STROKE_DP = 1.4f

    const val HUB_RANK = 0.95f
    const val HUB_MIN_DEGREE = 3
    const val HUB_SPARK_LENGTH_FACTOR = 2.4f
    const val HUB_SPARK_STROKE_DP = 1f
    const val HUB_SPARK_ALPHA = 0.55f
    const val ISOLATE_STROKE_DP = 1.2f
    const val ISOLATE_RADIUS_FACTOR = 1.8f
    const val ISOLATE_WARN_RATIO = 0.25f
    val ISOLATE_WARN_COLOR = Color(0xFFFF9E7A)

    const val LABEL_TEXT_CHARS = 12
    const val LABEL_LIMIT = 24
    const val LABEL_FONT_SP = 10f
    const val LABEL_ALPHA = 0.9f
    const val LABEL_OFFSET_X_DP = 4f
    const val LABEL_OFFSET_Y_DP = 2f
    const val LABEL_ZOOM_MIN = 0.9f

    const val SEARCH_DIM_FACTOR = 0.2f
    const val SEARCH_HIGHLIGHT_FACTOR = 1.35f
    const val SEARCH_RING_RADIUS_FACTOR = 1.9f
    const val SEARCH_RING_STROKE_DP = 1f
    const val SEARCH_RING_ALPHA = 0.6f

    const val RESET_VIEW_DURATION_MS = 400f
    const val RELAYOUT_FADE_MS = 150f

    const val LOG_KEYWORD_LIMIT = 8
    const val DETAIL_KEYWORD_LIMIT = 5
    const val RELATED_LIMIT = 5
    const val RELATED_LABEL_CHARS = 18
    const val KEYWORD_TEXT_SP = 10f
    const val KEYWORD_CORNER_DP = 8f
    const val KEYWORD_PADDING_H_DP = 6f
    const val KEYWORD_PADDING_V_DP = 2f
    const val STAT_TEXT_SP = 11f
    const val SEARCH_BAR_HEIGHT_DP = 36f
    const val SEARCH_BAR_CORNER_DP = 12f
    const val SEARCH_BAR_ICON_DP = 16f
    const val TOOL_BUTTON_SIZE_DP = 34f
    const val TOOL_BUTTON_ICON_DP = 18f
    const val TOOL_BUTTON_GAP_DP = 8f
    val TOOL_BUTTON_BG = Color(0x990F1420)

    const val OTHER_TOPIC_LABEL = "其它"
    val TOPIC_FALLBACK_COLOR = Color(0xFF9AA6C4)
    val TOPIC_COLORS = mapOf(
        "开发日志" to Color(0xFF8FB4FF),
        "技术讨论" to Color(0xFF7FE3C8),
        "构建/编译" to Color(0xFFFFD79A),
        "注入/预算" to Color(0xFFC9A6FF),
        "插件/装载" to Color(0xFFFF9E7A),
        "路径/沙箱" to Color(0xFF9FE08A),
        "格式/编码" to Color(0xFF7FC8E8),
        "文档/行号" to Color(0xFFD6C6A0),
        "情绪判据" to Color(0xFFFF9AC6),
        "用户画像" to Color(0xFFFFC46B),
        "数据清理" to Color(0xFFA0A8C0),
        "GUI/界面" to Color(0xFF8AD9FF),
        "Git" to Color(0xFFB9E39B),
        "闲聊" to Color(0xFF9AA6C4)
    )

    fun topicColor(topic: String): Color = TOPIC_COLORS[topic] ?: TOPIC_FALLBACK_COLOR

    const val DETAIL_CARD_CORNER_DP = 14f
    const val DETAIL_CARD_PADDING_DP = 14f
    const val DETAIL_MAX_HEIGHT_FRACTION = 0.40f
    const val FLOAT_CARD_CORNER_DP = 12f
    const val FLOAT_CARD_PADDING_DP = 12f
    const val LEGEND_DOT_DP = 6f
    const val LEGEND_CORNER_DP = 10f
    const val LEGEND_PADDING_H_DP = 9f
    const val LEGEND_PADDING_V_DP = 7f
    const val LEGEND_TEXT_SP = 11f
    const val CHIP_GAP_DP = 8f
    const val MAP_MARGIN_DP = 12f
    const val STAR_KIND_LABEL_SP = 10f

    val CARD_BG = Color(0xD90F1420)
    val CARD_BORDER = Color(0x33FFFFFF)
    val CARD_TEXT = Color(0xFFE9EDF5)
    val CARD_TEXT_SECONDARY = Color(0xFF9BA6BA)
    val CARD_DELETE = Color(0xFFFF9A8F)
}

// ---- 力导向参数：这些数是针对扁盘状星云调的，改任何一个都会改变整体形态 ----
private const val ITERATIONS = 160
private const val REPULSION = 900f
private const val MAX_REPEL_DIST = 120f
private const val SPRING_LENGTH = 34f
private const val SPRING_K = 0.05f
private const val CENTER_PULL = 0.002f
private const val DAMPING = 0.006f
private const val MAX_STEP = 18f
// 只压 Y 不压 XZ，云团才会塌成一张能俯视的盘
private const val Y_COMPRESS = 0.02f
private const val GOLDEN_ANGLE = 2.399963f

private const val MIN_SHARED_IDF = 8.0f
private const val MAX_EDGES_PER_NODE = 2
private const val EDGE_STRENGTH_DIVISOR = 16f
private const val LABEL_CHARS = 24
private const val DAY_MS = 24L * 60 * 60 * 1000L
private const val DECAY_DAYS = 45f
private const val LENGTH_FACTOR_CHARS = 60f
private val DEG = PI.toFloat() / 180f

private val HAN = Regex("[\\u4e00-\\u9fa5]")
private val WORD = Regex("[A-Za-z0-9_]+")

internal fun buildStarLayout(
    profile: List<ProfileItem>,
    rules: List<RuleItem>,
    logs: List<LogItem>,
    now: Long
): StarLayout {
    val nodes = ArrayList<StarNode>(profile.size + rules.size + logs.size)
    profile.forEach { nodes += StarNode(it.id, StarKind.PROFILE, clipLabel(it.text), it.text, it.topic, it.ts, 1f) }
    rules.forEach { nodes += StarNode(it.id, StarKind.RULE, clipLabel(it.text), it.text, it.topic, it.ts, 1f) }
    logs.forEach {
        val text = it.text.ifBlank { it.summary }
        nodes += StarNode(
            id = it.id,
            kind = StarKind.LOG,
            label = it.summary,
            detail = text,
            topic = it.topic,
            time = it.ts,
            weight = logWeight(text, it.ts, now),
            keywords = splitLogKeywords(it.keywords)
        )
    }
    val tokenSets = nodes.map { starTokens(it.label + " " + it.detail) }
    val documentFrequency = HashMap<String, Int>()
    tokenSets.forEach { set -> set.forEach { term -> documentFrequency[term] = (documentFrequency[term] ?: 0) + 1 } }
    val idfOf = { term: String -> idf(term, documentFrequency[term] ?: 0, nodes.size) }
    // 画像与约定没有现成关键词，取本文 idf 最高的词：越少出现在别处越能标识这一条
    val keyworded = nodes.mapIndexed { index, node ->
        when (node.kind) {
            StarKind.LOG -> node
            else -> node.copy(keywords = topKeywords(tokenSets[index], idfOf))
        }
    }
    val edges = linkStars(keyworded, tokenSets)
    val positions = forceLayout(keyworded.size, edges)
    val degrees = degreesOf(keyworded.size, edges)
    return StarLayout(
        nodes = keyworded,
        edges = edges,
        xs = positions.xs,
        ys = positions.ys,
        zs = positions.zs,
        degrees = degrees,
        hubs = hubFlags(degrees)
    )
}

/** 重排只换位置：节点、连线、关键词都不动，详情卡与搜索态照旧 */
internal fun repositionStars(layout: StarLayout, seed: Long): StarLayout {
    val positions = forceLayout(layout.nodes.size, layout.edges, seed)
    return layout.copy(xs = positions.xs, ys = positions.ys, zs = positions.zs)
}

/** 数据指纹：id 与正文都没变就不必重算布局 */
internal fun starFingerprint(
    profile: List<ProfileItem>,
    rules: List<RuleItem>,
    logs: List<LogItem>
): Int {
    var hash = 17
    profile.forEach { hash = hash * 31 + it.id.hashCode(); hash = hash * 31 + it.text.hashCode() }
    rules.forEach { hash = hash * 31 + it.id.hashCode(); hash = hash * 31 + it.text.hashCode() }
    logs.forEach { hash = hash * 31 + it.id.hashCode(); hash = hash * 31 + it.text.hashCode() }
    return hash
}

private fun clipLabel(text: String): String = if (text.length <= LABEL_CHARS) text else text.take(LABEL_CHARS)

private fun logWeight(text: String, ts: Long, now: Long): Float {
    val days = (now - ts).coerceAtLeast(0L) / DAY_MS.toFloat()
    val decay = exp(-days / DECAY_DAYS)
    val length = min(1f, text.length / LENGTH_FACTOR_CHARS)
    return 0.25f + 0.75f * (decay * length)
}

internal fun starTokens(text: String): Set<String> {
    val result = HashSet<String>()
    HAN.findAll(text).forEach { result += it.value }
    WORD.findAll(text).forEach { result += it.value.lowercase() }
    return result
}

private fun idf(term: String, documentFrequency: Int, total: Int): Float =
    ln(1.0 + (total - documentFrequency + 0.5) / (documentFrequency + 0.5)).toFloat()

private fun topKeywords(tokens: Set<String>, idfOf: (String) -> Float): List<String> =
    tokens.sortedWith(compareByDescending<String> { idfOf(it) }.thenBy { it })
        .take(StarStyle.DETAIL_KEYWORD_LIMIT)

private fun splitLogKeywords(raw: String): List<String> =
    raw.split('｜', '|').map { it.trim() }.filter { it.isNotEmpty() }.take(StarStyle.LOG_KEYWORD_LIMIT)

private fun degreesOf(nodeCount: Int, edges: List<StarEdge>): IntArray {
    val degrees = IntArray(nodeCount)
    edges.forEach {
        degrees[it.from]++
        degrees[it.to]++
    }
    return degrees
}

// 用 95 分位而不是固定阈值：星图规模差异很大，固定值会在小图里全是枢纽、大图里一个都没有
private fun hubFlags(degrees: IntArray): BooleanArray {
    if (degrees.isEmpty()) return BooleanArray(0)
    val sorted = degrees.sortedArray()
    val rank = ((sorted.size - 1) * StarStyle.HUB_RANK).toInt()
    val threshold = max(StarStyle.HUB_MIN_DEGREE, sorted[rank])
    return BooleanArray(degrees.size) { degrees[it] >= threshold }
}

private fun linkStars(nodes: List<StarNode>, tokens: List<Set<String>>): List<StarEdge> {
    if (nodes.size < 2) return emptyList()
    val postings = HashMap<String, MutableList<Int>>()
    tokens.forEachIndexed { index, set ->
        set.forEach { term -> postings.getOrPut(term) { ArrayList() } += index }
    }
    val n = nodes.size
    val idfOf = { term: String -> idf(term, postings[term]?.size ?: 0, n) }

    val weights = HashMap<Long, Float>()
    postings.forEach { (term, list) ->
        if (list.size < 2) return@forEach
        val idfValue = idfOf(term)
        for (a in list.indices) {
            for (b in a + 1 until list.size) {
                val i = min(list[a], list[b])
                val j = max(list[a], list[b])
                val key = i.toLong() shl 32 or (j.toLong() and 0xffffffffL)
                weights[key] = (weights[key] ?: 0f) + idfValue
            }
        }
    }

    val candidates = weights
        .filterValues { it >= MIN_SHARED_IDF }
        .map { (key, weight) -> Candidate((key ushr 32).toInt(), (key and 0xffffffffL).toInt(), weight) }
        .sortedByDescending { it.weight }

    val degree = IntArray(n)
    val edges = ArrayList<StarEdge>(candidates.size)
    candidates.forEach { candidate ->
        if (degree[candidate.from] >= MAX_EDGES_PER_NODE) return@forEach
        if (degree[candidate.to] >= MAX_EDGES_PER_NODE) return@forEach
        degree[candidate.from]++
        degree[candidate.to]++
        edges += StarEdge(candidate.from, candidate.to, min(1f, candidate.weight / EDGE_STRENGTH_DIVISOR))
    }
    return edges
}

private class Candidate(val from: Int, val to: Int, val weight: Float)

private class Positions(val xs: FloatArray, val ys: FloatArray, val zs: FloatArray)

private fun forceLayout(count: Int, edges: List<StarEdge>, seed: Long = 0L): Positions {
    val xs = FloatArray(count)
    val ys = FloatArray(count)
    val zs = FloatArray(count)
    // 黄金角螺旋铺开，避免所有点从原点重合出发把斥力方向算成随机
    // 重排时用种子扰动初始半径与角度，否则同样的数据会收敛出同一个形态
    val random = if (seed == 0L) null else Random(seed)
    val phase = random?.nextFloat()?.times(PI.toFloat() * 2f) ?: 0f
    for (i in 0 until count) {
        val spread = random?.let { 1f + (it.nextFloat() - 0.5f) * 0.4f } ?: 1f
        val radius = 9f * sqrt(i + 1f) * spread
        val angle = i * GOLDEN_ANGLE + phase + (random?.nextFloat()?.times(0.5f) ?: 0f)
        xs[i] = radius * cos(angle)
        zs[i] = radius * sin(angle)
        ys[i] = ((i * 37) % 11 - 5) * 1.5f
    }
    if (count < 2) {
        for (i in 0 until count) ys[i] *= Y_COMPRESS
        return Positions(xs, ys, zs)
    }

    val vx = FloatArray(count)
    val vy = FloatArray(count)
    val vz = FloatArray(count)
    val fx = FloatArray(count)
    val fy = FloatArray(count)
    val fz = FloatArray(count)

    repeat(ITERATIONS) {
        fx.fill(0f)
        fy.fill(0f)
        fz.fill(0f)

        for (i in 0 until count) {
            for (j in i + 1 until count) {
                val dx = xs[i] - xs[j]
                val dy = ys[i] - ys[j]
                val dz = zs[i] - zs[j]
                val distance2 = dx * dx + dy * dy + dz * dz
                if (distance2 > MAX_REPEL_DIST * MAX_REPEL_DIST) continue
                val distance = max(0.01f, sqrt(distance2))
                val force = REPULSION / (distance * distance)
                val ux = dx / distance
                val uy = dy / distance
                val uz = dz / distance
                fx[i] += ux * force
                fy[i] += uy * force
                fz[i] += uz * force
                fx[j] -= ux * force
                fy[j] -= uy * force
                fz[j] -= uz * force
            }
        }

        edges.forEach { edge ->
            val dx = xs[edge.to] - xs[edge.from]
            val dy = ys[edge.to] - ys[edge.from]
            val dz = zs[edge.to] - zs[edge.from]
            val distance = max(0.01f, sqrt(dx * dx + dy * dy + dz * dz))
            val force = (distance - SPRING_LENGTH) * SPRING_K
            val ux = dx / distance
            val uy = dy / distance
            val uz = dz / distance
            fx[edge.from] += ux * force
            fy[edge.from] += uy * force
            fz[edge.from] += uz * force
            fx[edge.to] -= ux * force
            fy[edge.to] -= uy * force
            fz[edge.to] -= uz * force
        }

        for (i in 0 until count) {
            vx[i] = (vx[i] + fx[i] - xs[i] * CENTER_PULL) * (1f - DAMPING)
            vy[i] = (vy[i] + fy[i] - ys[i] * CENTER_PULL) * (1f - DAMPING)
            vz[i] = (vz[i] + fz[i] - zs[i] * CENTER_PULL) * (1f - DAMPING)
            xs[i] += vx[i].coerceIn(-MAX_STEP, MAX_STEP)
            ys[i] += vy[i].coerceIn(-MAX_STEP, MAX_STEP)
            zs[i] += vz[i].coerceIn(-MAX_STEP, MAX_STEP)
        }
    }

    for (i in 0 until count) ys[i] *= Y_COMPRESS
    return Positions(xs, ys, zs)
}

@Composable
internal fun StarMapCanvas(
    layout: StarLayout?,
    kinds: Set<StarKind>,
    selected: StarKey?,
    colorMode: StarColorMode,
    focusKind: StarKind?,
    focusTopics: Set<String>?,
    hits: BooleanArray,
    hitCount: Int,
    resetViewTick: Int,
    onResetView: () -> Unit,
    onSelect: (StarKey?) -> Unit,
    modifier: Modifier = Modifier
) {
    if (layout == null) return

    val density = LocalDensity.current
    val nodeRadiusPx = with(density) { StarStyle.NODE_RADIUS_DP.dp.toPx() }
    val hitRadiusPx = with(density) { StarStyle.HIT_RADIUS_DP.dp.toPx() }
    val edgeStrokePx = with(density) { StarStyle.EDGE_STROKE_DP.dp.toPx() }
    val pulseStepPx = with(density) { StarStyle.PULSE_STEP_DP.dp.toPx() }
    val pulseStrokePx = with(density) { StarStyle.PULSE_STROKE_DP.dp.toPx() }
    val isolateStrokePx = with(density) { StarStyle.ISOLATE_STROKE_DP.dp.toPx() }
    val hubStrokePx = with(density) { StarStyle.HUB_SPARK_STROKE_DP.dp.toPx() }
    val searchRingStrokePx = with(density) { StarStyle.SEARCH_RING_STROKE_DP.dp.toPx() }
    val labelOffsetXPx = with(density) { StarStyle.LABEL_OFFSET_X_DP.dp.toPx() }
    val labelOffsetYPx = with(density) { StarStyle.LABEL_OFFSET_Y_DP.dp.toPx() }

    val textMeasurer = rememberTextMeasurer()
    val labelStyle = remember { TextStyle(fontSize = StarStyle.LABEL_FONT_SP.sp) }
    val labelCache = remember(layout) { HashMap<String, TextLayoutResult>() }

    val timeSec = remember { mutableFloatStateOf(0f) }
    val spinDeg = remember { mutableFloatStateOf(0f) }
    val yawDeg = remember { mutableFloatStateOf(0f) }
    val pitchDeg = remember { mutableFloatStateOf(StarStyle.PITCH_DEFAULT_DEG) }
    val zoom = remember { mutableFloatStateOf(1f) }
    val entryStartSec = remember { mutableFloatStateOf(0f) }
    val fadeAlpha = remember { mutableFloatStateOf(1f) }
    val resetting = remember { mutableStateOf(false) }
    val entryStarted = remember { mutableStateOf(false) }
    val selectedNow = rememberUpdatedState(selected)
    val onSelectNow = rememberUpdatedState(onSelect)
    val onResetViewNow = rememberUpdatedState(onResetView)

    val dust = remember { buildDust() }
    val extent = remember(layout) { extentOf(layout) }
    val neighbors = remember(layout, selected) { neighborsOf(layout, selected) }
    val nodeCount = layout.nodes.size
    val searchActive = hitCount > 0 && hits.size == nodeCount
    val nodeColors = remember(layout, colorMode) { layout.nodes.map { nodeColorOf(it, colorMode) } }
    val labelIndices = remember(layout, selected, hits, searchActive) {
        labelIndicesOf(layout, selected, neighbors, hits, searchActive)
    }
    val labelTexts = remember(layout) { layout.nodes.map { labelTextOf(it.label) } }
    val screenX = remember(layout) { FloatArray(nodeCount) }
    val screenY = remember(layout) { FloatArray(nodeCount) }
    val perspective = remember(layout) { FloatArray(nodeCount) }
    val nodeAlpha = remember(layout) { FloatArray(nodeCount) }
    val projected = remember { FloatArray(3) }

    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val delta = ((now - last) / 1_000_000_000.0).toFloat()
                last = now
                timeSec.floatValue += delta
                // 归位动画期间冻结自动旋转，否则 yaw 永远回不到 0
                if (selectedNow.value == null && !resetting.value) {
                    spinDeg.floatValue += delta * StarStyle.AUTO_ROTATE_DEG_PER_SEC
                }
            }
        }
    }

    LaunchedEffect(layout) {
        if (!entryStarted.value) {
            entryStarted.value = true
            entryStartSec.floatValue = timeSec.floatValue
            return@LaunchedEffect
        }
        // 重排后先整体淡出再重播入场，位置跳变才不刺眼
        val start = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val fraction = (((now - start) / 1_000_000f) / StarStyle.RELAYOUT_FADE_MS).coerceIn(0f, 1f)
            fadeAlpha.floatValue = 1f - fraction
            if (fraction >= 1f) break
        }
        entryStartSec.floatValue = timeSec.floatValue
        fadeAlpha.floatValue = 1f
    }

    LaunchedEffect(resetViewTick) {
        if (resetViewTick == 0) return@LaunchedEffect
        val fromYaw = yawDeg.floatValue
        val fromSpin = spinDeg.floatValue
        val fromPitch = pitchDeg.floatValue
        val fromZoom = zoom.floatValue
        resetting.value = true
        val start = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val raw = (((now - start) / 1_000_000f) / StarStyle.RESET_VIEW_DURATION_MS).coerceIn(0f, 1f)
            val fraction = 1f - (1f - raw) * (1f - raw)
            yawDeg.floatValue = fromYaw * (1f - fraction)
            spinDeg.floatValue = fromSpin * (1f - fraction)
            pitchDeg.floatValue = fromPitch + (StarStyle.PITCH_DEFAULT_DEG - fromPitch) * fraction
            zoom.floatValue = fromZoom + (1f - fromZoom) * fraction
            if (raw >= 1f) break
        }
        resetting.value = false
    }

    Canvas(
        modifier = modifier
            .pointerInput(layout, kinds) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    yawDeg.floatValue += pan.x / size.width.coerceAtLeast(1) * 240f
                    pitchDeg.floatValue = (pitchDeg.floatValue + pan.y / size.height.coerceAtLeast(1) * 120f)
                        .coerceIn(-StarStyle.PITCH_LIMIT_DEG, StarStyle.PITCH_LIMIT_DEG)
                    if (gestureZoom != 1f) {
                        zoom.floatValue = (zoom.floatValue * gestureZoom)
                            .coerceIn(StarStyle.ZOOM_MIN, StarStyle.ZOOM_MAX)
                    }
                }
            }
            .pointerInput(layout, kinds) {
                detectTapGestures(
                    onTap = { tap ->
                        onSelectNow.value(
                            hitTest(
                                layout = layout,
                                kinds = kinds,
                                yawDeg = yawDeg.floatValue + spinDeg.floatValue,
                                pitchDeg = pitchDeg.floatValue,
                                zoom = zoom.floatValue,
                                entryRaw = ((timeSec.floatValue - entryStartSec.floatValue) * 1000f) /
                                    StarStyle.ENTRY_DURATION_MS,
                                extent = extent,
                                sizePx = size,
                                tap = tap,
                                hitRadiusPx = hitRadiusPx
                            )
                        )
                    },
                    onDoubleTap = { tap ->
                        val hit = hitTest(
                            layout = layout,
                            kinds = kinds,
                            yawDeg = yawDeg.floatValue + spinDeg.floatValue,
                            pitchDeg = pitchDeg.floatValue,
                            zoom = zoom.floatValue,
                            entryRaw = ((timeSec.floatValue - entryStartSec.floatValue) * 1000f) /
                                StarStyle.ENTRY_DURATION_MS,
                            extent = extent,
                            sizePx = size,
                            tap = tap,
                            hitRadiusPx = hitRadiusPx
                        )
                        if (hit == null) onResetViewNow.value()
                    }
                )
            }
    ) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas
        val t = timeSec.floatValue
        val entryRaw = ((t - entryStartSec.floatValue) * 1000f) / StarStyle.ENTRY_DURATION_MS
        val yaw = (yawDeg.floatValue + spinDeg.floatValue) * DEG
        val pitch = (StarStyle.TILT_DEG + pitchDeg.floatValue) * DEG
        val scale = zoom.floatValue
        val fit = min(width, height) * StarStyle.MAP_FILL_FRACTION / max(1f, extent)
        val centerX = width / 2f
        val centerY = height / 2f
        val nowMs = System.currentTimeMillis()
        val fade = fadeAlpha.floatValue

        drawRect(Brush.verticalGradient(0f to StarStyle.BG_TOP, 0.55f to StarStyle.BG_MID, 1f to StarStyle.BG_TOP))
        val glowRadius = max(width, height) * 0.5f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(StarStyle.BG_GLOW, Color.Transparent),
                center = Offset(centerX, centerY),
                radius = glowRadius
            ),
            radius = glowRadius,
            center = Offset(centerX, centerY)
        )
        dust.forEach { star ->
            drawCircle(
                color = StarStyle.DUST.copy(alpha = star.alpha * fade),
                radius = star.radius,
                center = Offset(star.nx * width, star.ny * height)
            )
        }

        for (i in 0 until nodeCount) {
            val node = layout.nodes[i]
            val x = layout.xs[i]
            val y = layout.ys[i]
            val z = layout.zs[i]
            val progress = entryProgress(entryRaw, hypot(x, z), extent)
            val entryScale = StarStyle.ENTRY_START_SCALE +
                (1f - StarStyle.ENTRY_START_SCALE) * progress
            project(x, y, z, yaw, pitch, centerX, centerY, fit, scale, entryScale, projected)
            screenX[i] = projected[0]
            screenY[i] = projected[1]
            perspective[i] = projected[2]
            val baseAlpha = if (node.kind in kinds) {
                var alpha = nodeAlphaAt(node, t, nowMs, selected, neighbors)
                if (searchActive) {
                    alpha *= if (hits[i]) StarStyle.SEARCH_HIGHLIGHT_FACTOR else StarStyle.SEARCH_DIM_FACTOR
                }
                if (focusKind != null && node.kind != focusKind) alpha *= StarStyle.DIM_ALPHA
                if (focusTopics != null && node.topic !in focusTopics) alpha *= StarStyle.DIM_ALPHA
                min(1f, alpha) * progress
            } else {
                0f
            }
            nodeAlpha[i] = baseAlpha * fade
        }

        val edgeEntry = ((entryRaw - StarStyle.ENTRY_EDGE_START) / (1f - StarStyle.ENTRY_EDGE_START)).coerceIn(0f, 1f)
        if (edgeEntry > 0f) {
            layout.edges.forEach { edge ->
                if (nodeAlpha[edge.from] <= 0f || nodeAlpha[edge.to] <= 0f) return@forEach
                if (searchActive && !(hits[edge.from] && hits[edge.to])) return@forEach
                var alpha = StarStyle.EDGE_ALPHA_MIN + StarStyle.EDGE_ALPHA_SPAN * edge.strength
                alpha *= edgeEntry * fade
                if (selected != null) {
                    val related = matches(layout.nodes[edge.from], selected) ||
                        matches(layout.nodes[edge.to], selected)
                    alpha = if (related) min(1f, alpha * 2.2f) else alpha * 0.6f
                }
                drawLine(
                    color = StarStyle.EDGE_COLOR.copy(alpha = alpha.coerceIn(0f, 1f)),
                    start = Offset(screenX[edge.from], screenY[edge.from]),
                    end = Offset(screenX[edge.to], screenY[edge.to]),
                    strokeWidth = edgeStrokePx
                )
            }
        }

        var selectedIndex = -1
        for (i in 0 until nodeCount) {
            val alpha = nodeAlpha[i]
            if (alpha <= 0.01f) continue
            val node = layout.nodes[i]
            val color = nodeColors[i]
            val center = Offset(screenX[i], screenY[i])
            val radius = nodeRadiusPx * (0.7f + 0.6f * node.weight) * perspective[i]
            val haloRadius = radius * StarStyle.HALO_RADIUS_FACTOR
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = StarStyle.HALO_ALPHA * alpha), Color.Transparent),
                    center = center,
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = center
            )
            val solid = color.copy(alpha = alpha.coerceIn(0f, 1f))
            if (layout.degrees[i] == 0) {
                // 孤点画空心圈，和有成边的实心点一眼区分
                drawCircle(
                    color = solid,
                    radius = radius * StarStyle.ISOLATE_RADIUS_FACTOR,
                    center = center,
                    style = Stroke(width = isolateStrokePx)
                )
            } else {
                drawCircle(color = solid, radius = radius, center = center)
            }
            if (layout.hubs[i]) {
                val spark = radius * StarStyle.HUB_SPARK_LENGTH_FACTOR
                val sparkColor = color.copy(alpha = (StarStyle.HUB_SPARK_ALPHA * alpha).coerceIn(0f, 1f))
                drawLine(
                    color = sparkColor,
                    start = Offset(center.x - spark, center.y),
                    end = Offset(center.x + spark, center.y),
                    strokeWidth = hubStrokePx
                )
                drawLine(
                    color = sparkColor,
                    start = Offset(center.x, center.y - spark),
                    end = Offset(center.x, center.y + spark),
                    strokeWidth = hubStrokePx
                )
            }
            if (searchActive && hits[i]) {
                val ringPulse = 0.5f + 0.5f * sin(t * 2.6f + i * 0.7f)
                drawCircle(
                    color = color.copy(
                        alpha = (StarStyle.SEARCH_RING_ALPHA * (0.4f + 0.6f * ringPulse)).coerceIn(0f, 1f)
                    ),
                    radius = radius * StarStyle.SEARCH_RING_RADIUS_FACTOR + pulseStepPx * ringPulse,
                    center = center,
                    style = Stroke(width = searchRingStrokePx)
                )
            }
            if (matches(node, selected)) selectedIndex = i
        }

        if (selectedIndex >= 0) {
            val radius = nodeRadiusPx * (0.7f + 0.6f * layout.nodes[selectedIndex].weight) *
                perspective[selectedIndex]
            val pulse = 0.5f + 0.5f * sin(t * 2.2f)
            drawCircle(
                color = nodeColors[selectedIndex].copy(alpha = 0.35f + 0.45f * pulse),
                radius = radius * 2.2f + pulseStepPx * pulse,
                center = Offset(screenX[selectedIndex], screenY[selectedIndex]),
                style = Stroke(width = pulseStrokePx)
            )
        }

        labelIndices.forEach { i ->
            val node = layout.nodes[i]
            val nodeAlphaValue = nodeAlpha[i]
            if (nodeAlphaValue <= 0.02f) return@forEach
            val selectedNode = matches(node, selected)
            val hitNode = searchActive && hits[i]
            if (zoom.floatValue < StarStyle.LABEL_ZOOM_MIN && !selectedNode && !hitNode) return@forEach
            val text = labelTexts[i]
            val measured = labelCache.getOrPut(text) { textMeasurer.measure(text, labelStyle) }
            val textWidth = measured.size.width.toFloat()
            val textHeight = measured.size.height.toFloat()
            val radius = nodeRadiusPx * (0.7f + 0.6f * node.weight) * perspective[i]
            var left = screenX[i] + radius + labelOffsetXPx
            var top = screenY[i] - radius - labelOffsetYPx - textHeight
            if (left + textWidth > width - labelOffsetXPx) {
                left = screenX[i] - radius - labelOffsetXPx - textWidth
            }
            if (top < labelOffsetYPx) top = screenY[i] + radius + labelOffsetYPx
            drawText(
                textLayoutResult = measured,
                color = nodeColors[i].copy(
                    alpha = (StarStyle.LABEL_ALPHA * min(1f, nodeAlphaValue * 1.5f)).coerceIn(0f, 1f)
                ),
                topLeft = Offset(left, top)
            )
        }
    }
}

private class Dust(val nx: Float, val ny: Float, val alpha: Float, val radius: Float)

private fun buildDust(): List<Dust> {
    val random = Random(20260212)
    return List(StarStyle.DUST_COUNT) {
        Dust(
            nx = random.nextFloat(),
            ny = random.nextFloat(),
            alpha = StarStyle.DUST_ALPHA_MIN +
                random.nextFloat() * (StarStyle.DUST_ALPHA_MAX - StarStyle.DUST_ALPHA_MIN),
            radius = 0.5f + random.nextFloat() * 0.5f
        )
    }
}

private fun extentOf(layout: StarLayout): Float {
    var result = 1f
    for (i in layout.nodes.indices) {
        val radius = hypot(hypot(layout.xs[i], layout.ys[i]), layout.zs[i])
        if (radius > result) result = radius
    }
    return result
}

private fun neighborsOf(layout: StarLayout, selected: StarKey?): Set<StarKey> {
    if (selected == null) return emptySet()
    val index = layout.nodes.indexOfFirst { matches(it, selected) }
    if (index < 0) return emptySet()
    val result = HashSet<StarKey>()
    layout.edges.forEach { edge ->
        when (index) {
            edge.from -> layout.nodes[edge.to].let { result += StarKey(it.kind, it.id) }
            edge.to -> layout.nodes[edge.from].let { result += StarKey(it.kind, it.id) }
        }
    }
    return result
}

private fun matches(node: StarNode, key: StarKey?): Boolean =
    key != null && node.kind == key.kind && node.id == key.id

private fun nodeAlphaAt(
    node: StarNode,
    timeSec: Float,
    nowMs: Long,
    selected: StarKey?,
    neighbors: Set<StarKey>
): Float {
    val fresh = nowMs - node.time < DAY_MS
    var alpha = (StarStyle.NODE_ALPHA_MIN + StarStyle.NODE_ALPHA_SPAN * node.weight) *
        (if (fresh) 1f else StarStyle.NODE_STALE_FACTOR)
    // 相位由 id 固定，单点轻微呼吸；振幅再大整屏就会闪
    val phase = (node.id % 97) * 0.618f
    alpha *= StarStyle.BREATHE_BASE + StarStyle.BREATHE_AMPLITUDE * sin(timeSec * StarStyle.BREATHE_SPEED + phase)
    if (selected != null && !matches(node, selected)) {
        if (StarKey(node.kind, node.id) !in neighbors) alpha *= StarStyle.DIM_ALPHA
    }
    return alpha
}

private fun entryProgress(raw: Float, distance: Float, extent: Float): Float {
    val stagger = StarStyle.ENTRY_STAGGER * (distance / max(1f, extent)).coerceIn(0f, 1f)
    return ((raw - stagger) / (1f - stagger)).coerceIn(0f, 1f)
}

internal fun starKindColor(kind: StarKind): Color = when (kind) {
    StarKind.PROFILE -> StarStyle.PROFILE_COLOR
    StarKind.RULE -> StarStyle.RULE_COLOR
    StarKind.LOG -> StarStyle.LOG_COLOR
}

// 主题模式下画像与约定看 topic 没意义，仍用各自固定色
private fun nodeColorOf(node: StarNode, mode: StarColorMode): Color = when (mode) {
    StarColorMode.LAYER -> starKindColor(node.kind)
    StarColorMode.TOPIC -> when (node.kind) {
        StarKind.PROFILE -> StarStyle.PROFILE_COLOR
        StarKind.RULE -> StarStyle.RULE_COLOR
        StarKind.LOG -> StarStyle.topicColor(node.topic)
    }
}

private fun labelTextOf(label: String): String =
    if (label.length <= StarStyle.LABEL_TEXT_CHARS) label
    else label.take(StarStyle.LABEL_TEXT_CHARS) + "…"

// 标签必须封顶：节点一多标签就互相压住，反而什么都看不清
private fun labelIndicesOf(
    layout: StarLayout,
    selected: StarKey?,
    neighbors: Set<StarKey>,
    hits: BooleanArray,
    searchActive: Boolean
): List<Int> {
    val picked = ArrayList<Int>(StarStyle.LABEL_LIMIT)
    val taken = BooleanArray(layout.nodes.size)
    layout.nodes.forEachIndexed { index, node ->
        val keep = matches(node, selected) ||
            StarKey(node.kind, node.id) in neighbors ||
            layout.hubs[index] ||
            (searchActive && hits.getOrElse(index) { false })
        if (keep && !taken[index]) {
            taken[index] = true
            picked += index
        }
    }
    if (picked.size <= StarStyle.LABEL_LIMIT) return picked
    return picked.sortedWith(
        compareByDescending<Int> { matches(layout.nodes[it], selected) }
            .thenByDescending { layout.nodes[it].weight }
    ).take(StarStyle.LABEL_LIMIT)
}

internal fun neighborsOfNode(layout: StarLayout, key: StarKey?): List<StarNeighbor> {
    if (key == null) return emptyList()
    val index = layout.nodes.indexOfFirst { matches(it, key) }
    if (index < 0) return emptyList()
    val result = ArrayList<StarNeighbor>()
    layout.edges.forEach { edge ->
        when (index) {
            edge.from -> result += StarNeighbor(layout.nodes[edge.to], edge.strength)
            edge.to -> result += StarNeighbor(layout.nodes[edge.from], edge.strength)
        }
    }
    return result.sortedByDescending { it.strength }.take(StarStyle.RELATED_LIMIT)
}

internal fun statsOf(layout: StarLayout): StarStats {
    var profile = 0
    var rule = 0
    var log = 0
    var start = Long.MAX_VALUE
    var end = Long.MIN_VALUE
    val topics = HashMap<String, Int>()
    layout.nodes.forEach { node ->
        when (node.kind) {
            StarKind.PROFILE -> profile++
            StarKind.RULE -> rule++
            StarKind.LOG -> log++
        }
        if (node.time < start) start = node.time
        if (node.time > end) end = node.time
        topics[node.topic] = (topics[node.topic] ?: 0) + 1
    }
    val topTopics = topics.entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .take(6)
        .map { it.key to it.value }
    val isolate = layout.degrees.count { it == 0 }
    return StarStats(
        total = layout.nodes.size,
        edgeCount = layout.edges.size,
        profileCount = profile,
        ruleCount = rule,
        logCount = log,
        startTime = if (layout.nodes.isEmpty()) 0L else start,
        endTime = if (layout.nodes.isEmpty()) 0L else end,
        isolateRatio = if (layout.nodes.isEmpty()) 0f else isolate.toFloat() / layout.nodes.size,
        topTopics = topTopics
    )
}

/** 搜索只标亮不改布局：命中集合与查询一起算一次，绘制时按 index 查表 */
internal fun searchStars(layout: StarLayout, query: String): Pair<BooleanArray, Int> {
    val hits = BooleanArray(layout.nodes.size)
    val terms = starTokens(query)
    if (terms.isEmpty()) return hits to 0
    var count = 0
    layout.nodes.forEachIndexed { index, node ->
        if (starTokens(node.label + " " + node.detail + " " + node.topic).any { it in terms }) {
            hits[index] = true
            count++
        }
    }
    return hits to count
}

private fun project(
    x: Float,
    y: Float,
    z: Float,
    yaw: Float,
    pitch: Float,
    centerX: Float,
    centerY: Float,
    fit: Float,
    zoom: Float,
    entryScale: Float,
    out: FloatArray
) {
    val cosYaw = cos(yaw)
    val sinYaw = sin(yaw)
    val yawX = x * cosYaw + z * sinYaw
    val yawZ = -x * sinYaw + z * cosYaw
    val cosPitch = cos(pitch)
    val sinPitch = sin(pitch)
    val tiltY = y * cosPitch - yawZ * sinPitch
    val tiltZ = y * sinPitch + yawZ * cosPitch
    val perspective = 1f / (1f + tiltZ * StarStyle.PERSPECTIVE)
    out[0] = centerX + yawX * fit * zoom * entryScale * perspective
    out[1] = centerY + tiltY * fit * zoom * entryScale * perspective
    out[2] = perspective
}

private fun hitTest(
    layout: StarLayout,
    kinds: Set<StarKind>,
    yawDeg: Float,
    pitchDeg: Float,
    zoom: Float,
    entryRaw: Float,
    extent: Float,
    sizePx: IntSize,
    tap: Offset,
    hitRadiusPx: Float
): StarKey? {
    val width = sizePx.width.toFloat()
    val height = sizePx.height.toFloat()
    if (width <= 0f || height <= 0f) return null
    val yaw = yawDeg * DEG
    val pitch = (StarStyle.TILT_DEG + pitchDeg) * DEG
    val fit = min(width, height) * StarStyle.MAP_FILL_FRACTION / max(1f, extent)
    val out = FloatArray(3)
    var best: StarKey? = null
    var bestDistance = hitRadiusPx
    for (i in layout.nodes.indices) {
        val node = layout.nodes[i]
        if (node.kind !in kinds) continue
        val x = layout.xs[i]
        val y = layout.ys[i]
        val z = layout.zs[i]
        val progress = entryProgress(entryRaw, hypot(x, z), extent)
        val entryScale = StarStyle.ENTRY_START_SCALE + (1f - StarStyle.ENTRY_START_SCALE) * progress
        project(x, y, z, yaw, pitch, width / 2f, height / 2f, fit, zoom, entryScale, out)
        val distance = hypot(out[0] - tap.x, out[1] - tap.y)
        if (distance < bestDistance) {
            bestDistance = distance
            best = StarKey(node.kind, node.id)
        }
    }
    return best
}
