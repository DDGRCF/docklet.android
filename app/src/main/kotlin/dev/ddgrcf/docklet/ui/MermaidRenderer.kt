package dev.ddgrcf.docklet.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

private data class MermaidPalette(
    val canvasBg: Color,
    val nodeFill: Color,
    val nodeStroke: Color,
    val decisionFill: Color,
    val accentStroke: Color,
    val accentFill: Color,
    val onAccent: Color,
    val subgraphFill: Color,
    val subgraphStroke: Color,
    val noteFill: Color,
    val noteStroke: Color,
    val edgeStroke: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val seriesColors: List<Color>,
)

@Composable
private fun rememberMermaidPalette(fullscreen: Boolean = false): MermaidPalette {
    val cs = MaterialTheme.colorScheme
    val extras = DockletThemeExtras.colors
    val series = if (extras.isDark) {
        listOf(
            Color(0xFF8FA8FF),
            Color(0xFF6DD3A8),
            Color(0xFFF3B86B),
            Color(0xFFEF8A8A),
            Color(0xFFC19BF5),
            Color(0xFF6EC8D9),
            Color(0xFFD9C373),
            Color(0xFFF29EC3),
        )
    } else {
        listOf(
            Color(0xFF404D83),
            Color(0xFF388464),
            Color(0xFFC97B2D),
            Color(0xFFC25252),
            Color(0xFF7B5EA7),
            Color(0xFF2F7E91),
            Color(0xFF9C8128),
            Color(0xFFB55682),
        )
    }
    return MermaidPalette(
        canvasBg = if (fullscreen) cs.background else extras.codeBg,
        nodeFill = if (extras.isDark) cs.surfaceContainerHigh else cs.surface,
        nodeStroke = cs.outlineVariant,
        decisionFill = cs.primaryContainer.copy(alpha = if (extras.isDark) 0.42f else 0.52f),
        accentStroke = cs.primary.copy(alpha = 0.65f),
        accentFill = cs.primary,
        onAccent = cs.onPrimary,
        subgraphFill = cs.surfaceContainerLow.copy(alpha = if (extras.isDark) 0.65f else 0.72f),
        subgraphStroke = cs.outlineVariant.copy(alpha = 0.9f),
        noteFill = cs.secondaryContainer.copy(alpha = if (extras.isDark) 0.45f else 0.55f),
        noteStroke = cs.secondary.copy(alpha = 0.35f),
        edgeStroke = cs.onSurfaceVariant.copy(alpha = 0.78f),
        textPrimary = cs.onSurface,
        textSecondary = cs.onSurfaceVariant,
        seriesColors = series,
    )
}

@Composable
internal fun MermaidDiagramView(
    diagram: MermaidDiagram,
    onOpenFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = rememberMermaidPalette(fullscreen = false)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val layout = remember(diagram, density, palette.textPrimary, palette.textSecondary) {
        layoutMermaid(diagram, measurer, density.density, palette)
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 320.dp)
            .clickable(onClickLabel = tr(R.string.docklet_full_screen_preview), onClick = onOpenFullscreen),
    ) {
        val availWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val fitScale = if (layout.widthPx > availWidthPx) (availWidthPx / layout.widthPx).coerceAtLeast(0.76f) else 1f
        val drawWidthDp = with(density) { (layout.widthPx * fitScale).toDp() }
        val drawHeightDp = with(density) { (layout.heightPx * fitScale).toDp() }
        val hScroll = rememberScrollState()
        val vScroll = rememberScrollState()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(vScroll)
                .horizontalScroll(hScroll)
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(drawWidthDp, drawHeightDp)) {
                drawMermaidLayout(layout, palette, scale = fitScale)
            }
        }
        Surface(
            onClick = onOpenFullscreen,
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            border = BorderStroke(0.5.dp, DockletThemeExtras.colors.hairline),
            shadowElevation = 1.dp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Fullscreen,
                    contentDescription = tr(R.string.docklet_full_screen_preview),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = tr(R.string.docklet_full_screen_preview),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MermaidFullscreenDialog(
    diagram: MermaidDiagram,
    source: String,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showSource by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val extras = DockletThemeExtras.colors
        val view = LocalView.current
        val palette = rememberMermaidPalette(fullscreen = true)
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val layout = remember(diagram, density, palette.textPrimary, palette.textSecondary) {
            layoutMermaid(diagram, measurer, density.density, palette)
        }
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                TopAppBar(
                    windowInsets = WindowInsets(0),
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    navigationIcon = {
                        IconButton(onClick = {
                            DockletHaptics.tick(view)
                            onDismiss()
                        }) {
                            Icon(
                                Icons.Rounded.Close,
                                tr(R.string.docklet_close_preview),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    title = {
                        Text(
                            text = "Mermaid",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    actions = {
                        TextButton(onClick = {
                            DockletHaptics.tick(view)
                            showSource = !showSource
                        }) {
                            Text(tr(if (showSource) R.string.docklet_preview else R.string.docklet_source))
                        }
                        IconButton(onClick = {
                            DockletHaptics.tick(view)
                            onCopy()
                            copied = true
                        }) {
                            Icon(
                                imageVector = if (copied) Icons.Rounded.Check else ActionIcons.Copy,
                                contentDescription = tr(R.string.docklet_copy_source),
                                tint = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = extras.hairline)
                if (showSource) {
                    SelectionContainer {
                        Text(
                            text = source,
                            color = extras.codeText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .horizontalScroll(rememberScrollState())
                                .padding(16.dp),
                        )
                    }
                } else {
                    var scale by remember { mutableFloatStateOf(1f) }
                    var offset by remember { mutableStateOf(Offset.Zero) }
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds()
                            .pointerInput(Unit) {
                                detectTapGestures(onDoubleTap = {
                                    DockletHaptics.tick(view)
                                    scale = 1f
                                    offset = Offset.Zero
                                })
                            }
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val next = (scale * zoom).coerceIn(0.5f, 4f)
                                    scale = next
                                    offset += pan
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        val availW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                        val availH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                        val baseScale = min(1.15f, min(availW / layout.widthPx, availH / layout.heightPx)).coerceAtLeast(0.4f)
                        val drawW = with(density) { (layout.widthPx * baseScale).toDp() }
                        val drawH = with(density) { (layout.heightPx * baseScale).toDp() }
                        Canvas(
                            modifier = Modifier
                                .size(drawW, drawH)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offset.x
                                    translationY = offset.y
                                },
                        ) {
                            drawMermaidLayout(layout, palette, scale = baseScale)
                        }
                        if (abs(scale - 1f) > 0.04f || offset != Offset.Zero) {
                            Surface(
                                onClick = {
                                    DockletHaptics.tick(view)
                                    scale = 1f
                                    offset = Offset.Zero
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                border = BorderStroke(0.5.dp, extras.hairline),
                                shadowElevation = 2.dp,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(14.dp),
                            ) {
                                Text(
                                    text = "${(scale * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Layout IR & computation
// ---------------------------------------------------------------------------

private sealed interface MermaidLayout {
    val widthPx: Float
    val heightPx: Float

    data class Flow(
        override val widthPx: Float,
        override val heightPx: Float,
        val direction: FlowDirection,
        val nodes: List<PlacedFlowNode>,
        val edges: List<PlacedFlowEdge>,
        val subgraphs: List<PlacedSubgraph>,
    ) : MermaidLayout

    data class Seq(
        override val widthPx: Float,
        override val heightPx: Float,
        val participants: List<PlacedParticipant>,
        val lifelineTop: Float,
        val lifelineBottom: Float,
        val showBottomHeaders: Boolean,
        val blocks: List<PlacedSeqBlock>,
        val notes: List<PlacedSeqNote>,
        val messages: List<PlacedSeqMessage>,
    ) : MermaidLayout

    data class Cards(
        override val widthPx: Float,
        override val heightPx: Float,
        val direction: FlowDirection,
        val cards: List<PlacedCard>,
        val edges: List<PlacedCardEdge>,
    ) : MermaidLayout

    data class Pie(
        override val widthPx: Float,
        override val heightPx: Float,
        val titleLayout: TextLayoutResult?,
        val titlePos: Offset,
        val center: Offset,
        val radius: Float,
        val slices: List<PlacedPieSlice>,
        val legendStart: Offset,
        val legendRowH: Float,
    ) : MermaidLayout

    data class Mindmap(
        override val widthPx: Float,
        override val heightPx: Float,
        val nodes: List<PlacedMindmapNode>,
        val links: List<Pair<Offset, Offset>>,
    ) : MermaidLayout
}

private data class PlacedFlowNode(val node: FlowNode, val rect: Rect, val text: TextLayoutResult?, val rank: Int)
private data class PlacedFlowEdge(
    val edge: FlowEdge,
    val fromRect: Rect,
    val toRect: Rect,
    val isBackEdge: Boolean,
    val isSelfLoop: Boolean,
    val labelLayout: TextLayoutResult?,
)
private data class PlacedSubgraph(val title: String, val rect: Rect, val titleLayout: TextLayoutResult?)

private data class PlacedParticipant(
    val participant: SeqParticipant,
    val centerX: Float,
    val headerRect: Rect,
    val text: TextLayoutResult,
)
private data class PlacedSeqBlock(
    val kind: String,
    val label: String,
    val rect: Rect,
    val dividers: List<Pair<Float, TextLayoutResult?>>,
    val headerLayout: TextLayoutResult,
)
private data class PlacedSeqNote(val rect: Rect, val text: TextLayoutResult)
private data class PlacedSeqMessage(
    val message: SeqEvent.Message,
    val fromX: Float,
    val toX: Float,
    val y: Float,
    val labelLayout: TextLayoutResult?,
)

private data class PlacedCard(
    val id: String,
    val rect: Rect,
    val stereotype: TextLayoutResult?,
    val title: TextLayoutResult,
    val headerBottom: Float,
    val section1: List<TextLayoutResult>,
    val section1Bottom: Float,
    val section2: List<TextLayoutResult>,
)

private enum class CardEdgeEnd { None, Arrow, HollowTriangle, FilledDiamond, HollowDiamond }

private data class PlacedCardEdge(
    val fromRect: Rect,
    val toRect: Rect,
    val dashed: Boolean,
    val endMarker: CardEdgeEnd,
    val isBackEdge: Boolean,
    val labelLayout: TextLayoutResult?,
)

private data class PlacedPieSlice(
    val startAngle: Float,
    val sweepAngle: Float,
    val colorIndex: Int,
    val legendLayout: TextLayoutResult,
)

private data class PlacedMindmapNode(
    val rect: Rect,
    val text: TextLayoutResult,
    val depth: Int,
    val shape: FlowShape,
)

private fun layoutMermaid(
    diagram: MermaidDiagram,
    measurer: TextMeasurer,
    density: Float,
    palette: MermaidPalette,
): MermaidLayout = when (diagram) {
    is MermaidDiagram.Flowchart -> layoutFlowchart(diagram, measurer, density, palette)
    is MermaidDiagram.Sequence -> layoutSequence(diagram, measurer, density, palette)
    is MermaidDiagram.ClassDiagram -> layoutClassDiagram(diagram, measurer, density, palette)
    is MermaidDiagram.ErDiagram -> layoutErDiagram(diagram, measurer, density, palette)
    is MermaidDiagram.Pie -> layoutPie(diagram, measurer, density, palette)
    is MermaidDiagram.Mindmap -> layoutMindmap(diagram, measurer, density, palette)
}

// ---------------------------------------------------------------------------
// Shared topological rank layout helper
// ---------------------------------------------------------------------------

private fun computeNodeRanks(ids: List<String>, edges: List<Pair<String, String>>): Map<String, Int> {
    val idSet = ids.toHashSet()
    val outgoing = HashMap<String, MutableList<String>>()
    val inDegree = HashMap<String, Int>()
    for (id in ids) {
        outgoing[id] = ArrayList()
        inDegree[id] = 0
    }
    for ((u, v) in edges) {
        if (u != v && u in idSet && v in idSet) {
            outgoing[u]?.add(v)
            inDegree[v] = (inDegree[v] ?: 0) + 1
        }
    }
    val rank = HashMap<String, Int>()
    val roots = ids.filter { (inDegree[it] ?: 0) == 0 }.ifEmpty { listOf(ids.first()) }
    val queue = ArrayDeque<String>()
    roots.forEach {
        rank[it] = 0
        queue.addLast(it)
    }
    val visits = HashMap<String, Int>()
    val maxVisits = ids.size + 2
    while (queue.isNotEmpty()) {
        val cur = queue.removeFirst()
        val curRank = rank[cur] ?: 0
        for (nxt in outgoing[cur].orEmpty()) {
            val count = (visits[nxt] ?: 0) + 1
            if (count > maxVisits) continue
            visits[nxt] = count
            val nextRank = curRank + 1
            if (nextRank > (rank[nxt] ?: -1) && nextRank < ids.size) {
                rank[nxt] = nextRank
                queue.addLast(nxt)
            }
        }
    }
    for (id in ids) {
        if (id !in rank) rank[id] = 0
    }
    return rank
}

private fun placeRankedRects(
    ids: List<String>,
    sizes: Map<String, Size>,
    edges: List<Pair<String, String>>,
    direction: FlowDirection,
    rankGap: Float,
    siblingGap: Float,
    margin: Float,
    extraTopPad: Float = 0f,
): Pair<Map<String, Rect>, Map<String, Int>> {
    val rank = computeNodeRanks(ids, edges)
    val orderIndex = ids.withIndex().associate { it.value to it.index }
    val maxRank = rank.values.maxOrNull() ?: 0
    val ranks = Array(maxRank + 1) { ArrayList<String>() }
    for (id in ids) ranks[rank[id] ?: 0].add(id)

    val parents = HashMap<String, MutableList<String>>()
    for ((u, v) in edges) {
        if (u != v && (rank[u] ?: 0) < (rank[v] ?: 0)) {
            parents.getOrPut(v) { ArrayList() }.add(u)
        }
    }
    val posInRank = HashMap<String, Int>()
    ranks[0].forEachIndexed { i, id -> posInRank[id] = i }
    for (r in 1..maxRank) {
        ranks[r].sortBy { id ->
            val ps = parents[id].orEmpty()
            if (ps.isEmpty()) (orderIndex[id] ?: 0).toDouble()
            else ps.mapNotNull { posInRank[it] }.average()
        }
        ranks[r].forEachIndexed { i, id -> posInRank[id] = i }
    }

    val horizontal = direction == FlowDirection.LR || direction == FlowDirection.RL
    val reversed = direction == FlowDirection.BT || direction == FlowDirection.RL
    val orderedRanks = if (reversed) ranks.reversed() else ranks.toList()

    val rankMajorSizes = orderedRanks.map { group ->
        group.maxOfOrNull { id ->
            val s = sizes.getValue(id)
            if (horizontal) s.width else s.height
        } ?: 0f
    }
    val rankMinorTotals = orderedRanks.map { group ->
        if (group.isEmpty()) 0f
        else group.sumOf { id ->
            val s = sizes.getValue(id)
            (if (horizontal) s.height else s.width).toDouble()
        }.toFloat() + siblingGap * (group.size - 1)
    }
    val maxMinor = rankMinorTotals.maxOrNull() ?: 0f

    val rects = HashMap<String, Rect>()
    var majorCursor = margin + if (!horizontal) extraTopPad else 0f
    for ((ri, group) in orderedRanks.withIndex()) {
        val majorSize = rankMajorSizes[ri]
        val minorTotal = rankMinorTotals[ri]
        var minorCursor = margin + (maxMinor - minorTotal) / 2f + if (horizontal) extraTopPad else 0f
        for (id in group) {
            val s = sizes.getValue(id)
            val rect = if (horizontal) {
                val left = majorCursor + (majorSize - s.width) / 2f
                val top = minorCursor
                minorCursor += s.height + siblingGap
                Rect(left, top, left + s.width, top + s.height)
            } else {
                val left = minorCursor
                val top = majorCursor + (majorSize - s.height) / 2f
                minorCursor += s.width + siblingGap
                Rect(left, top, left + s.width, top + s.height)
            }
            rects[id] = rect
        }
        majorCursor += majorSize + rankGap
    }
    return rects to rank
}

// ---------------------------------------------------------------------------
// Flowchart / State layout
// ---------------------------------------------------------------------------

private fun layoutFlowchart(
    chart: MermaidDiagram.Flowchart,
    measurer: TextMeasurer,
    density: Float,
    palette: MermaidPalette,
): MermaidLayout.Flow {
    val nodeStyle = TextStyle(
        color = palette.textPrimary,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
    )
    val edgeStyle = TextStyle(color = palette.textSecondary, fontSize = 11.sp, lineHeight = 14.sp, textAlign = TextAlign.Center)
    val sgStyle = TextStyle(color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)

    val padX = 14f * density
    val padY = 9f * density
    val maxTextW = (160f * density).toInt()
    val minNodeW = 54f * density
    val minNodeH = 34f * density

    val textLayouts = HashMap<String, TextLayoutResult?>()
    val nodeSizes = HashMap<String, Size>()
    for (node in chart.nodes) {
        if (node.shape == FlowShape.StartPoint || node.shape == FlowShape.EndPoint) {
            textLayouts[node.id] = null
            val d = (if (node.shape == FlowShape.EndPoint) 20f else 14f) * density
            nodeSizes[node.id] = Size(d, d)
            continue
        }
        val tl = measurer.measure(node.label, style = nodeStyle, constraints = Constraints(maxWidth = maxTextW))
        textLayouts[node.id] = tl
        val w = max(minNodeW, tl.size.width + padX * 2)
        val h = max(minNodeH, tl.size.height + padY * 2)
        nodeSizes[node.id] = when (node.shape) {
            FlowShape.Diamond -> Size(w * 1.32f, h * 1.36f)
            FlowShape.Circle, FlowShape.DoubleCircle -> {
                val side = max(w, h) * 1.14f
                Size(side, side)
            }
            FlowShape.Cylinder -> Size(w + 6f * density, h + 14f * density)
            FlowShape.Hexagon, FlowShape.Parallelogram -> Size(w + 18f * density, h)
            FlowShape.Subroutine -> Size(w + 14f * density, h)
            else -> Size(w, h)
        }
    }

    val margin = 20f * density
    val (rects, rank) = placeRankedRects(
        ids = chart.nodes.map { it.id },
        sizes = nodeSizes,
        edges = chart.edges.map { it.from to it.to },
        direction = chart.direction,
        rankGap = 44f * density,
        siblingGap = 22f * density,
        margin = margin,
        extraTopPad = if (chart.subgraphs.isNotEmpty()) 26f * density else 0f,
    )

    val sgPad = 14f * density
    val sgTitleH = 22f * density
    val placedSubgraphs = chart.subgraphs.mapNotNull { sg ->
        val memberRects = sg.nodeIds.mapNotNull { rects[it] }
        if (memberRects.isEmpty()) return@mapNotNull null
        val minL = memberRects.minOf { it.left } - sgPad
        val minT = memberRects.minOf { it.top } - sgPad - (if (sg.title.isNotEmpty()) sgTitleH else 0f)
        val maxR = memberRects.maxOf { it.right } + sgPad
        val maxB = memberRects.maxOf { it.bottom } + sgPad
        val titleLayout = sg.title.takeIf { it.isNotEmpty() }?.let {
            measurer.measure(it, style = sgStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PlacedSubgraph(sg.title, Rect(minL, minT, maxR, maxB), titleLayout)
    }

    val allLefts = rects.values.map { it.left } + placedSubgraphs.map { it.rect.left }
    val allTops = rects.values.map { it.top } + placedSubgraphs.map { it.rect.top }
    val shiftX = margin - (allLefts.minOrNull() ?: margin)
    val shiftY = margin - (allTops.minOrNull() ?: margin)
    val shiftedRects = rects.mapValues { (_, r) -> r.translate(shiftX, shiftY) }
    val shiftedSubgraphs = placedSubgraphs.map { it.copy(rect = it.rect.translate(shiftX, shiftY)) }

    val placedNodes = chart.nodes.map { n ->
        PlacedFlowNode(n, shiftedRects.getValue(n.id), textLayouts[n.id], rank[n.id] ?: 0)
    }
    var hasBackOrSelf = false
    val placedEdges = chart.edges.mapNotNull { e ->
        if (e.style == FlowEdgeStyle.Invisible) return@mapNotNull null
        val fr = shiftedRects[e.from] ?: return@mapNotNull null
        val tr = shiftedRects[e.to] ?: return@mapNotNull null
        val self = e.from == e.to
        val back = !self && (rank[e.from] ?: 0) >= (rank[e.to] ?: 0)
        if (self || back) hasBackOrSelf = true
        val labelLayout = e.label.takeIf { it.isNotEmpty() }?.let {
            measurer.measure(it, style = edgeStyle, constraints = Constraints(maxWidth = (120f * density).toInt()))
        }
        PlacedFlowEdge(e, fr, tr, isBackEdge = back, isSelfLoop = self, labelLayout = labelLayout)
    }

    val extraRight = if (hasBackOrSelf) 30f * density else 0f
    val maxR = max(
        shiftedRects.values.maxOfOrNull { it.right } ?: 0f,
        shiftedSubgraphs.maxOfOrNull { it.rect.right } ?: 0f,
    ) + margin + extraRight
    val maxB = max(
        shiftedRects.values.maxOfOrNull { it.bottom } ?: 0f,
        shiftedSubgraphs.maxOfOrNull { it.rect.bottom } ?: 0f,
    ) + margin

    return MermaidLayout.Flow(
        widthPx = max(maxR, 140f * density),
        heightPx = max(maxB, 90f * density),
        direction = chart.direction,
        nodes = placedNodes,
        edges = placedEdges,
        subgraphs = shiftedSubgraphs,
    )
}

// ---------------------------------------------------------------------------
// ClassDiagram & ErDiagram card layout
// ---------------------------------------------------------------------------

private fun layoutClassDiagram(
    diagram: MermaidDiagram.ClassDiagram,
    measurer: TextMeasurer,
    density: Float,
    palette: MermaidPalette,
): MermaidLayout.Cards {
    val stereoStyle = TextStyle(color = palette.textSecondary, fontSize = 10.sp, fontStyle = FontStyle.Italic, textAlign = TextAlign.Center)
    val titleStyle = TextStyle(color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    val memberStyle = TextStyle(color = palette.textPrimary, fontSize = 11.sp, lineHeight = 15.sp, fontFamily = FontFamily.Monospace)
    val edgeStyle = TextStyle(color = palette.textSecondary, fontSize = 11.sp, textAlign = TextAlign.Center)

    val padX = 12f * density
    val padV = 7f * density
    val maxW = (200f * density).toInt()

    data class Measured(
        val stereo: TextLayoutResult?,
        val title: TextLayoutResult,
        val fields: List<TextLayoutResult>,
        val methods: List<TextLayoutResult>,
        val headerH: Float,
        val s1H: Float,
        val size: Size,
    )
    val measured = HashMap<String, Measured>()
    val sizes = HashMap<String, Size>()
    for (cls in diagram.classes) {
        val st = cls.stereotype.takeIf { it.isNotEmpty() }?.let { measurer.measure(it, style = stereoStyle, maxLines = 1) }
        val tt = measurer.measure(cls.title, style = titleStyle, constraints = Constraints(maxWidth = maxW))
        val fs = cls.fields.map { measurer.measure(it, style = memberStyle, constraints = Constraints(maxWidth = maxW)) }
        val ms = cls.methods.map { measurer.measure(it, style = memberStyle, constraints = Constraints(maxWidth = maxW)) }
        val contentW = maxOf(
            st?.size?.width ?: 0,
            tt.size.width,
            fs.maxOfOrNull { it.size.width } ?: 0,
            ms.maxOfOrNull { it.size.width } ?: 0,
        )
        val w = max(96f * density, contentW + padX * 2)
        val headerH = padV * 2 + tt.size.height + (st?.size?.height?.plus(2f * density) ?: 0f)
        val s1H = if (fs.isEmpty()) 0f else padV * 1.4f + fs.sumOf { it.size.height } + (fs.size - 1) * 3f * density
        val s2H = if (ms.isEmpty()) 0f else padV * 1.4f + ms.sumOf { it.size.height } + (ms.size - 1) * 3f * density
        val sz = Size(w, headerH + s1H + s2H)
        measured[cls.id] = Measured(st, tt, fs, ms, headerH, s1H, sz)
        sizes[cls.id] = sz
    }

    val margin = 20f * density
    val (rects, rank) = placeRankedRects(
        ids = diagram.classes.map { it.id },
        sizes = sizes,
        edges = diagram.relations.map { it.from to it.to },
        direction = diagram.direction,
        rankGap = 48f * density,
        siblingGap = 24f * density,
        margin = margin,
    )
    val cards = diagram.classes.map { cls ->
        val r = rects.getValue(cls.id)
        val m = measured.getValue(cls.id)
        PlacedCard(
            id = cls.id,
            rect = r,
            stereotype = m.stereo,
            title = m.title,
            headerBottom = r.top + m.headerH,
            section1 = m.fields,
            section1Bottom = r.top + m.headerH + m.s1H,
            section2 = m.methods,
        )
    }
    var hasBack = false
    val edges = diagram.relations.mapNotNull { rel ->
        val fr = rects[rel.from] ?: return@mapNotNull null
        val tr = rects[rel.to] ?: return@mapNotNull null
        val back = (rank[rel.from] ?: 0) >= (rank[rel.to] ?: 0)
        if (back) hasBack = true
        val marker = when (rel.kind) {
            ClassRelationKind.Inheritance, ClassRelationKind.Realization -> CardEdgeEnd.HollowTriangle
            ClassRelationKind.Composition -> CardEdgeEnd.FilledDiamond
            ClassRelationKind.Aggregation -> CardEdgeEnd.HollowDiamond
            ClassRelationKind.Association, ClassRelationKind.Dependency -> CardEdgeEnd.Arrow
            ClassRelationKind.Link -> CardEdgeEnd.None
        }
        val ll = rel.label.takeIf { it.isNotEmpty() }?.let { measurer.measure(it, style = edgeStyle, constraints = Constraints(maxWidth = (120f * density).toInt())) }
        PlacedCardEdge(fr, tr, rel.dashed, marker, back, ll)
    }
    val maxR = (rects.values.maxOfOrNull { it.right } ?: 0f) + margin + (if (hasBack) 30f * density else 0f)
    val maxB = (rects.values.maxOfOrNull { it.bottom } ?: 0f) + margin
    return MermaidLayout.Cards(max(maxR, 160f * density), max(maxB, 100f * density), diagram.direction, cards, edges)
}

private fun layoutErDiagram(
    diagram: MermaidDiagram.ErDiagram,
    measurer: TextMeasurer,
    density: Float,
    palette: MermaidPalette,
): MermaidLayout.Cards {
    val titleStyle = TextStyle(color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    val attrStyle = TextStyle(color = palette.textPrimary, fontSize = 11.sp, lineHeight = 15.sp, fontFamily = FontFamily.Monospace)
    val edgeStyle = TextStyle(color = palette.textSecondary, fontSize = 11.sp, textAlign = TextAlign.Center)

    val padX = 12f * density
    val padV = 7f * density
    val maxW = (200f * density).toInt()

    val measured = HashMap<String, Triple<TextLayoutResult, List<TextLayoutResult>, Float>>()
    val sizes = HashMap<String, Size>()
    for (ent in diagram.entities) {
        val tt = measurer.measure(ent.id, style = titleStyle, constraints = Constraints(maxWidth = maxW))
        val attrs = ent.attributes.map { measurer.measure(it, style = attrStyle, constraints = Constraints(maxWidth = maxW)) }
        val contentW = max(tt.size.width, attrs.maxOfOrNull { it.size.width } ?: 0)
        val w = max(92f * density, contentW + padX * 2)
        val headerH = padV * 2 + tt.size.height
        val bodyH = if (attrs.isEmpty()) 0f else padV * 1.4f + attrs.sumOf { it.size.height } + (attrs.size - 1) * 3f * density
        measured[ent.id] = Triple(tt, attrs, headerH)
        sizes[ent.id] = Size(w, headerH + bodyH)
    }

    val margin = 20f * density
    val (rects, rank) = placeRankedRects(
        ids = diagram.entities.map { it.id },
        sizes = sizes,
        edges = diagram.relations.map { it.from to it.to },
        direction = FlowDirection.TD,
        rankGap = 52f * density,
        siblingGap = 24f * density,
        margin = margin,
    )
    val cards = diagram.entities.map { ent ->
        val r = rects.getValue(ent.id)
        val (tt, attrs, headerH) = measured.getValue(ent.id)
        PlacedCard(
            id = ent.id,
            rect = r,
            stereotype = null,
            title = tt,
            headerBottom = r.top + headerH,
            section1 = attrs,
            section1Bottom = r.bottom,
            section2 = emptyList(),
        )
    }
    var hasBack = false
    val edges = diagram.relations.mapNotNull { rel ->
        val fr = rects[rel.from] ?: return@mapNotNull null
        val tr = rects[rel.to] ?: return@mapNotNull null
        val back = (rank[rel.from] ?: 0) >= (rank[rel.to] ?: 0)
        if (back) hasBack = true
        val cardHint = listOf(rel.leftCard, rel.label, rel.rightCard).filter { it.isNotBlank() }.joinToString(" ")
        val ll = cardHint.takeIf { it.isNotEmpty() }?.let { measurer.measure(it, style = edgeStyle, constraints = Constraints(maxWidth = (150f * density).toInt())) }
        PlacedCardEdge(fr, tr, rel.dashed, CardEdgeEnd.None, back, ll)
    }
    val maxR = (rects.values.maxOfOrNull { it.right } ?: 0f) + margin + (if (hasBack) 30f * density else 0f)
    val maxB = (rects.values.maxOfOrNull { it.bottom } ?: 0f) + margin
    return MermaidLayout.Cards(max(maxR, 160f * density), max(maxB, 100f * density), FlowDirection.TD, cards, edges)
}

// ---------------------------------------------------------------------------
// Pie chart layout
// ---------------------------------------------------------------------------

private fun layoutPie(
    pie: MermaidDiagram.Pie,
    measurer: TextMeasurer,
    density: Float,
    palette: MermaidPalette,
): MermaidLayout.Pie {
    val titleStyle = TextStyle(color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    val legendStyle = TextStyle(
        color = palette.textPrimary,
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    )
    val margin = 16f * density
    val titleLayout = pie.title.takeIf { it.isNotEmpty() }?.let {
        measurer.measure(it, style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val topAfterTitle = margin + (titleLayout?.size?.height?.plus(12f * density) ?: 0f)
    val total = pie.slices.sumOf { it.value }.coerceAtLeast(1e-9)
    val radius = 64f * density
    val center = Offset(margin + radius, topAfterTitle + radius)

    var angle = -90f
    val placed = pie.slices.mapIndexed { idx, slice ->
        val sweep = ((slice.value / total) * 360.0).toFloat()
        val pct = (slice.value / total * 100.0).roundToInt()
        val valueSuffix = if (pie.showData) {
            val formatted = if (slice.value % 1.0 == 0.0) slice.value.toLong().toString() else String.format(Locale.US, "%.1f", slice.value)
            " ($formatted · $pct%)"
        } else {
            " ($pct%)"
        }
        val tl = measurer.measure(
            text = "${slice.label}$valueSuffix",
            style = legendStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            constraints = Constraints(maxWidth = (180f * density).toInt()),
        )
        val item = PlacedPieSlice(angle, sweep, idx % palette.seriesColors.size, tl)
        angle += sweep
        item
    }

    val legendRowH = 22f * density
    val legendTotalH = placed.size * legendRowH
    val legendX = center.x + radius + 22f * density
    val legendY = topAfterTitle + max(0f, (radius * 2 - legendTotalH) / 2f)
    val maxLegendW = placed.maxOfOrNull { it.legendLayout.size.width }?.toFloat() ?: 0f
    val totalW = legendX + 16f * density + maxLegendW + margin
    val totalH = max(center.y + radius, legendY + legendTotalH) + margin

    return MermaidLayout.Pie(
        widthPx = max(totalW, 240f * density),
        heightPx = max(totalH, 160f * density),
        titleLayout = titleLayout,
        titlePos = Offset(margin, margin),
        center = center,
        radius = radius,
        slices = placed,
        legendStart = Offset(legendX, legendY),
        legendRowH = legendRowH,
    )
}

// ---------------------------------------------------------------------------
// Mindmap horizontal tree layout
// ---------------------------------------------------------------------------

private fun layoutMindmap(
    mindmap: MermaidDiagram.Mindmap,
    measurer: TextMeasurer,
    density: Float,
    palette: MermaidPalette,
): MermaidLayout.Mindmap {
    val rootStyle = TextStyle(color = palette.onAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    val branchStyle = TextStyle(color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    val leafStyle = TextStyle(color = palette.textPrimary, fontSize = 11.5.sp, textAlign = TextAlign.Center)

    val padX = 12f * density
    val padY = 7f * density
    val colGap = 32f * density
    val rowGap = 12f * density
    val maxTextW = (150f * density).toInt()

    class MeasuredTree(
        val node: MindmapNode,
        val depth: Int,
        val text: TextLayoutResult,
        val size: Size,
        val children: List<MeasuredTree>,
        var subtreeH: Float = 0f,
    )

    fun measure(node: MindmapNode, depth: Int): MeasuredTree {
        val style = when (depth) {
            0 -> rootStyle
            1 -> branchStyle
            else -> leafStyle
        }
        val tl = measurer.measure(node.label, style = style, constraints = Constraints(maxWidth = maxTextW))
        val w = max(54f * density, tl.size.width + padX * 2)
        val h = max(30f * density, tl.size.height + padY * 2)
        val kids = node.children.map { measure(it, depth + 1) }
        val mt = MeasuredTree(node, depth, tl, Size(w, h), kids)
        mt.subtreeH = if (kids.isEmpty()) h
        else max(h, kids.sumOf { it.subtreeH.toDouble() }.toFloat() + rowGap * (kids.size - 1))
        return mt
    }

    val measuredRoot = measure(mindmap.root, 0)
    val margin = 18f * density
    val placedNodes = ArrayList<PlacedMindmapNode>()
    val links = ArrayList<Pair<Offset, Offset>>()

    fun place(tree: MeasuredTree, left: Float, topBound: Float) {
        val nodeTop = topBound + (tree.subtreeH - tree.size.height) / 2f
        val rect = Rect(left, nodeTop, left + tree.size.width, nodeTop + tree.size.height)
        placedNodes.add(PlacedMindmapNode(rect, tree.text, tree.depth, tree.node.shape))
        if (tree.children.isNotEmpty()) {
            val totalKidsH = tree.children.sumOf { it.subtreeH.toDouble() }.toFloat() + rowGap * (tree.children.size - 1)
            var cursorY = topBound + (tree.subtreeH - totalKidsH) / 2f
            val childLeft = rect.right + colGap
            for (kid in tree.children) {
                val kidCenterY = cursorY + kid.subtreeH / 2f
                links.add(Offset(rect.right, rect.center.y) to Offset(childLeft, kidCenterY))
                place(kid, childLeft, cursorY)
                cursorY += kid.subtreeH + rowGap
            }
        }
    }
    place(measuredRoot, margin, margin)

    val totalW = (placedNodes.maxOfOrNull { it.rect.right } ?: 0f) + margin
    val totalH = (placedNodes.maxOfOrNull { it.rect.bottom } ?: 0f) + margin
    return MermaidLayout.Mindmap(max(totalW, 160f * density), max(totalH, 80f * density), placedNodes, links)
}

// ---------------------------------------------------------------------------
// SequenceDiagram layout
// ---------------------------------------------------------------------------

private fun layoutSequence(
    seq: MermaidDiagram.Sequence,
    measurer: TextMeasurer,
    density: Float,
    palette: MermaidPalette,
): MermaidLayout.Seq {
    val headerStyle = TextStyle(
        color = palette.textPrimary,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
    )
    val msgStyle = TextStyle(color = palette.textPrimary, fontSize = 11.5.sp, lineHeight = 15.sp, textAlign = TextAlign.Center)
    val blockStyle = TextStyle(color = palette.textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)

    val margin = 16f * density
    val headerPadX = 12f * density
    val headerPadY = 8f * density
    val minColGap = 104f * density

    val headerLayouts = seq.participants.map { p ->
        measurer.measure(p.label, style = headerStyle, constraints = Constraints(maxWidth = (116f * density).toInt()))
    }
    val headerWidths = headerLayouts.map { max(64f * density, it.size.width + headerPadX * 2) }
    val hasActor = seq.participants.any { it.isActor }
    val actorExtraH = if (hasActor) 18f * density else 0f
    val headerHeight = max(34f * density, (headerLayouts.maxOfOrNull { it.size.height } ?: 0) + headerPadY * 2 + actorExtraH)

    val pIndex = seq.participants.withIndex().associate { it.value.id to it.index }
    val colGaps = FloatArray((seq.participants.size - 1).coerceAtLeast(0)) { i ->
        max(minColGap, (headerWidths[i] + headerWidths[i + 1]) / 2f + 18f * density)
    }
    for (ev in seq.events) {
        if (ev is SeqEvent.Message && ev.from != ev.to && ev.text.isNotEmpty()) {
            val a = pIndex[ev.from] ?: continue
            val b = pIndex[ev.to] ?: continue
            val lo = min(a, b)
            val hi = max(a, b)
            if (hi == lo + 1) {
                val tl = measurer.measure(ev.text, style = msgStyle, constraints = Constraints(maxWidth = (170f * density).toInt()))
                colGaps[lo] = max(colGaps[lo], tl.size.width + 28f * density)
            }
        }
    }

    val centers = FloatArray(seq.participants.size)
    if (seq.participants.isNotEmpty()) {
        centers[0] = margin + headerWidths[0] / 2f
        for (i in 1 until seq.participants.size) {
            centers[i] = centers[i - 1] + colGaps[i - 1]
        }
    }
    val placedParticipants = seq.participants.mapIndexed { i, p ->
        val w = headerWidths[i]
        val rect = Rect(centers[i] - w / 2f, margin, centers[i] + w / 2f, margin + headerHeight)
        PlacedParticipant(p, centers[i], rect, headerLayouts[i])
    }

    val lifelineTop = margin + headerHeight
    var y = lifelineTop + 22f * density
    val messages = ArrayList<PlacedSeqMessage>()
    val notes = ArrayList<PlacedSeqNote>()
    val blocks = ArrayList<PlacedSeqBlock>()

    data class OpenBlock(
        val kind: String,
        val label: String,
        val top: Float,
        val headerLayout: TextLayoutResult,
        val dividers: MutableList<Pair<Float, TextLayoutResult?>>,
    )
    val openBlocks = ArrayDeque<OpenBlock>()

    val leftBound = if (placedParticipants.isNotEmpty()) placedParticipants.first().headerRect.left else margin
    val rightBound = if (placedParticipants.isNotEmpty()) placedParticipants.last().headerRect.right else margin + 120f * density

    for (ev in seq.events) {
        when (ev) {
            is SeqEvent.BlockStart -> {
                val headerText = if (ev.label.isNotEmpty()) "${ev.kind}  [${ev.label}]" else ev.kind
                val hl = measurer.measure(headerText, style = blockStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                openBlocks.addLast(OpenBlock(ev.kind, ev.label, y, hl, ArrayList()))
                y += hl.size.height + 16f * density
            }
            is SeqEvent.BlockDivider -> {
                val cur = openBlocks.lastOrNull()
                if (cur != null) {
                    val divText = if (ev.label.isNotEmpty()) "${ev.kind} [${ev.label}]" else ev.kind
                    val dl = measurer.measure(divText, style = blockStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    cur.dividers.add(y to dl)
                    y += dl.size.height + 14f * density
                }
            }
            SeqEvent.BlockEnd -> {
                val closed = openBlocks.removeLastOrNull()
                if (closed != null) {
                    val inset = openBlocks.size * 6f * density
                    blocks.add(
                        PlacedSeqBlock(
                            kind = closed.kind,
                            label = closed.label,
                            rect = Rect(leftBound - 6f * density + inset, closed.top, rightBound + 6f * density - inset, y + 6f * density),
                            dividers = closed.dividers,
                            headerLayout = closed.headerLayout,
                        ),
                    )
                    y += 14f * density
                }
            }
            is SeqEvent.Note -> {
                val tl = measurer.measure(ev.text, style = msgStyle, constraints = Constraints(maxWidth = (160f * density).toInt()))
                val w = tl.size.width + 18f * density
                val h = tl.size.height + 12f * density
                val actorXs = ev.actors.mapNotNull { pIndex[it]?.let { idx -> centers[idx] } }
                val cx = when {
                    actorXs.isEmpty() -> (leftBound + rightBound) / 2f
                    ev.placement == SeqNotePlacement.LeftOf -> actorXs.first() - w / 2f - 10f * density
                    ev.placement == SeqNotePlacement.RightOf -> actorXs.first() + w / 2f + 10f * density
                    else -> (actorXs.min() + actorXs.max()) / 2f
                }
                notes.add(PlacedSeqNote(Rect(cx - w / 2f, y, cx + w / 2f, y + h), tl))
                y += h + 16f * density
            }
            is SeqEvent.Message -> {
                val fromIdx = pIndex[ev.from] ?: continue
                val toIdx = pIndex[ev.to] ?: continue
                val fromX = centers[fromIdx]
                val toX = centers[toIdx]
                val maxLabelW = if (fromIdx == toIdx) (140f * density).toInt()
                else max((96f * density).toInt(), (abs(toX - fromX) - 18f * density).toInt())
                val tl = ev.text.takeIf { it.isNotEmpty() }?.let {
                    measurer.measure(it, style = msgStyle, constraints = Constraints(maxWidth = maxLabelW))
                }
                val labelH = tl?.size?.height?.toFloat() ?: 0f
                val arrowY = y + labelH + 6f * density
                messages.add(PlacedSeqMessage(ev, fromX, toX, arrowY, tl))
                y = arrowY + if (fromIdx == toIdx) 34f * density else 20f * density
            }
        }
    }
    while (openBlocks.isNotEmpty()) {
        val closed = openBlocks.removeLast()
        blocks.add(
            PlacedSeqBlock(
                kind = closed.kind,
                label = closed.label,
                rect = Rect(leftBound - 6f * density, closed.top, rightBound + 6f * density, y + 4f * density),
                dividers = closed.dividers,
                headerLayout = closed.headerLayout,
            ),
        )
    }

    val lifelineBottom = y + 8f * density
    val showBottom = messages.size >= 4
    val totalH = lifelineBottom + (if (showBottom) headerHeight else 0f) + margin
    val maxNoteR = notes.maxOfOrNull { it.rect.right } ?: 0f
    val maxSelfR = messages.filter { it.fromX == it.toX }.maxOfOrNull { it.fromX + 52f * density + (it.labelLayout?.size?.width ?: 0) } ?: 0f
    val totalW = max(max(rightBound, maxNoteR), maxSelfR) + margin

    return MermaidLayout.Seq(
        widthPx = max(totalW, 180f * density),
        heightPx = max(totalH, 120f * density),
        participants = placedParticipants,
        lifelineTop = lifelineTop,
        lifelineBottom = lifelineBottom,
        showBottomHeaders = showBottom,
        blocks = blocks,
        notes = notes,
        messages = messages,
    )
}

// ---------------------------------------------------------------------------
// Canvas drawing
// ---------------------------------------------------------------------------

private fun DrawScope.drawMermaidLayout(layout: MermaidLayout, palette: MermaidPalette, scale: Float) {
    drawContext.canvas.save()
    drawContext.canvas.scale(scale, scale)
    when (layout) {
        is MermaidLayout.Flow -> drawFlowchart(layout, palette)
        is MermaidLayout.Seq -> drawSequence(layout, palette)
        is MermaidLayout.Cards -> drawCards(layout, palette)
        is MermaidLayout.Pie -> drawPie(layout, palette)
        is MermaidLayout.Mindmap -> drawMindmap(layout, palette)
    }
    drawContext.canvas.restore()
}

private fun DrawScope.drawFlowchart(layout: MermaidLayout.Flow, palette: MermaidPalette) {
    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
    val horizontal = layout.direction == FlowDirection.LR || layout.direction == FlowDirection.RL

    for (sg in layout.subgraphs) {
        val cr = CornerRadius(10.dp.toPx())
        drawRoundRect(palette.subgraphFill, sg.rect.topLeft, sg.rect.size, cr)
        drawRoundRect(
            color = palette.subgraphStroke,
            topLeft = sg.rect.topLeft,
            size = sg.rect.size,
            cornerRadius = cr,
            style = Stroke(width = 1.dp.toPx(), pathEffect = dashEffect),
        )
        sg.titleLayout?.let { tl ->
            drawText(tl, topLeft = Offset(sg.rect.left + 10.dp.toPx(), sg.rect.top + 6.dp.toPx()))
        }
    }

    for (pe in layout.edges) {
        val strokeWidth = if (pe.edge.style == FlowEdgeStyle.Thick) 2.4.dp.toPx() else 1.4.dp.toPx()
        val strokeColor = if (pe.edge.style == FlowEdgeStyle.Thick) palette.accentStroke else palette.edgeStroke
        val pathEffect = if (pe.edge.style == FlowEdgeStyle.Dashed) dashEffect else null
        val path = Path()
        val labelCenter: Offset
        val tip: Offset
        val tipAngle: Float
        var startTip: Offset? = null
        var startAngle = 0f

        if (pe.isSelfLoop) {
            val r = pe.fromRect
            val start = Offset(r.right, r.center.y - r.height * 0.2f)
            val end = Offset(r.right, r.center.y + r.height * 0.2f)
            val bulge = 28.dp.toPx()
            path.moveTo(start.x, start.y)
            path.cubicTo(start.x + bulge, start.y - 12.dp.toPx(), end.x + bulge, end.y + 12.dp.toPx(), end.x, end.y)
            labelCenter = Offset(r.right + bulge * 0.85f, r.center.y)
            tip = end
            tipAngle = PI.toFloat()
        } else if (pe.isBackEdge) {
            val start = if (horizontal) Offset(pe.fromRect.center.x, pe.fromRect.bottom) else Offset(pe.fromRect.right, pe.fromRect.center.y)
            val end = if (horizontal) Offset(pe.toRect.center.x, pe.toRect.bottom) else Offset(pe.toRect.right, pe.toRect.center.y)
            val bow = 26.dp.toPx()
            val c1 = if (horizontal) Offset(start.x, max(start.y, end.y) + bow) else Offset(max(start.x, end.x) + bow, start.y)
            val c2 = if (horizontal) Offset(end.x, max(start.y, end.y) + bow) else Offset(max(start.x, end.x) + bow, end.y)
            path.moveTo(start.x, start.y)
            path.cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y)
            labelCenter = Offset((c1.x + c2.x) / 2f, (c1.y + c2.y) / 2f)
            tip = end
            tipAngle = atan2(end.y - c2.y, end.x - c2.x)
            if (pe.edge.hasStartArrow) {
                startTip = start
                startAngle = atan2(start.y - c1.y, start.x - c1.x)
            }
        } else {
            val (start, end, c1, c2) = if (horizontal) {
                val forward = pe.toRect.center.x >= pe.fromRect.center.x
                val sx = if (forward) pe.fromRect.right else pe.fromRect.left
                val ex = if (forward) pe.toRect.left else pe.toRect.right
                val midX = (sx + ex) / 2f
                listOf(Offset(sx, pe.fromRect.center.y), Offset(ex, pe.toRect.center.y), Offset(midX, pe.fromRect.center.y), Offset(midX, pe.toRect.center.y))
            } else {
                val downward = pe.toRect.center.y >= pe.fromRect.center.y
                val sy = if (downward) pe.fromRect.bottom else pe.fromRect.top
                val ey = if (downward) pe.toRect.top else pe.toRect.bottom
                val midY = (sy + ey) / 2f
                listOf(Offset(pe.fromRect.center.x, sy), Offset(pe.toRect.center.x, ey), Offset(pe.fromRect.center.x, midY), Offset(pe.toRect.center.x, midY))
            }
            path.moveTo(start.x, start.y)
            path.cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y)
            labelCenter = Offset(
                0.125f * start.x + 0.375f * c1.x + 0.375f * c2.x + 0.125f * end.x,
                0.125f * start.y + 0.375f * c1.y + 0.375f * c2.y + 0.125f * end.y,
            )
            tip = end
            tipAngle = atan2(end.y - c2.y, end.x - c2.x)
            if (pe.edge.hasStartArrow) {
                startTip = start
                startAngle = atan2(start.y - c1.y, start.x - c1.x)
            }
        }

        drawPath(path, strokeColor, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = pathEffect))
        if (pe.edge.hasArrow) drawArrowHead(tip, tipAngle, strokeColor, sizePx = 7.dp.toPx(), filled = true)
        startTip?.let { drawArrowHead(it, startAngle, strokeColor, sizePx = 7.dp.toPx(), filled = true) }
        drawEdgeLabelPill(pe.labelLayout, labelCenter, palette.canvasBg)
    }

    val strokePx = 1.dp.toPx()
    for (pn in layout.nodes) {
        val r = pn.rect
        when (pn.node.shape) {
            FlowShape.StartPoint -> drawCircle(palette.accentFill, radius = r.width / 2f, center = r.center)
            FlowShape.EndPoint -> {
                drawCircle(palette.canvasBg, radius = r.width / 2f, center = r.center)
                drawCircle(palette.accentFill, radius = r.width / 2f, center = r.center, style = Stroke(width = 1.5.dp.toPx()))
                drawCircle(palette.accentFill, radius = r.width * 0.28f, center = r.center)
            }
            FlowShape.Diamond -> {
                val p = Path().apply {
                    moveTo(r.center.x, r.top); lineTo(r.right, r.center.y); lineTo(r.center.x, r.bottom); lineTo(r.left, r.center.y); close()
                }
                drawPath(p, palette.decisionFill, style = Fill)
                drawPath(p, palette.accentStroke, style = Stroke(width = strokePx, join = StrokeJoin.Round))
            }
            FlowShape.Circle -> {
                val rad = min(r.width, r.height) / 2f
                drawCircle(palette.nodeFill, radius = rad, center = r.center)
                drawCircle(palette.accentStroke, radius = rad, center = r.center, style = Stroke(width = strokePx))
            }
            FlowShape.DoubleCircle -> {
                val rad = min(r.width, r.height) / 2f
                drawCircle(palette.nodeFill, radius = rad, center = r.center)
                drawCircle(palette.accentStroke, radius = rad, center = r.center, style = Stroke(width = strokePx))
                drawCircle(palette.accentStroke, radius = rad - 3.5.dp.toPx(), center = r.center, style = Stroke(width = strokePx))
            }
            FlowShape.Cylinder -> {
                val capH = 9.dp.toPx()
                val bodyTop = r.top + capH / 2f
                val bodyBottom = r.bottom - capH / 2f
                drawRect(palette.nodeFill, Offset(r.left, bodyTop), Size(r.width, bodyBottom - bodyTop))
                drawOval(palette.nodeFill, Offset(r.left, r.bottom - capH), Size(r.width, capH))
                drawOval(palette.nodeStroke, Offset(r.left, r.bottom - capH), Size(r.width, capH), style = Stroke(width = strokePx))
                drawRect(palette.nodeFill, Offset(r.left + strokePx / 2f, bodyTop), Size(r.width - strokePx, bodyBottom - bodyTop))
                drawLine(palette.nodeStroke, Offset(r.left, bodyTop), Offset(r.left, bodyBottom), strokeWidth = strokePx)
                drawLine(palette.nodeStroke, Offset(r.right, bodyTop), Offset(r.right, bodyBottom), strokeWidth = strokePx)
                drawOval(palette.decisionFill, Offset(r.left, r.top), Size(r.width, capH))
                drawOval(palette.accentStroke, Offset(r.left, r.top), Size(r.width, capH), style = Stroke(width = strokePx))
            }
            FlowShape.Hexagon -> {
                val cut = 10.dp.toPx()
                val p = Path().apply {
                    moveTo(r.left + cut, r.top); lineTo(r.right - cut, r.top); lineTo(r.right, r.center.y)
                    lineTo(r.right - cut, r.bottom); lineTo(r.left + cut, r.bottom); lineTo(r.left, r.center.y); close()
                }
                drawPath(p, palette.nodeFill, style = Fill)
                drawPath(p, palette.nodeStroke, style = Stroke(width = strokePx, join = StrokeJoin.Round))
            }
            FlowShape.Parallelogram -> {
                val skew = 10.dp.toPx()
                val p = Path().apply {
                    moveTo(r.left + skew, r.top); lineTo(r.right, r.top); lineTo(r.right - skew, r.bottom); lineTo(r.left, r.bottom); close()
                }
                drawPath(p, palette.nodeFill, style = Fill)
                drawPath(p, palette.nodeStroke, style = Stroke(width = strokePx, join = StrokeJoin.Round))
            }
            FlowShape.Subroutine -> {
                val cr = CornerRadius(6.dp.toPx())
                drawRoundRect(palette.nodeFill, r.topLeft, r.size, cr)
                drawRoundRect(palette.nodeStroke, r.topLeft, r.size, cr, style = Stroke(width = strokePx))
                val inset = 7.dp.toPx()
                drawLine(palette.nodeStroke, Offset(r.left + inset, r.top), Offset(r.left + inset, r.bottom), strokeWidth = strokePx)
                drawLine(palette.nodeStroke, Offset(r.right - inset, r.top), Offset(r.right - inset, r.bottom), strokeWidth = strokePx)
            }
            FlowShape.Stadium -> {
                val cr = CornerRadius(r.height / 2f)
                drawRoundRect(palette.nodeFill, r.topLeft, r.size, cr)
                drawRoundRect(palette.accentStroke, r.topLeft, r.size, cr, style = Stroke(width = strokePx))
            }
            FlowShape.Round -> {
                val cr = CornerRadius(12.dp.toPx())
                drawRoundRect(palette.nodeFill, r.topLeft, r.size, cr)
                drawRoundRect(palette.nodeStroke, r.topLeft, r.size, cr, style = Stroke(width = strokePx))
            }
            FlowShape.Rect -> {
                val cr = CornerRadius(6.dp.toPx())
                drawRoundRect(palette.nodeFill, r.topLeft, r.size, cr)
                drawRoundRect(palette.nodeStroke, r.topLeft, r.size, cr, style = Stroke(width = strokePx))
            }
        }
        pn.text?.let { tl ->
            val yOffset = if (pn.node.shape == FlowShape.Cylinder) 3.dp.toPx() else 0f
            drawText(tl, topLeft = Offset(r.center.x - tl.size.width / 2f, r.center.y - tl.size.height / 2f + yOffset))
        }
    }
}

private fun DrawScope.drawCards(layout: MermaidLayout.Cards, palette: MermaidPalette) {
    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
    val horizontal = layout.direction == FlowDirection.LR || layout.direction == FlowDirection.RL
    val edgeWidth = 1.35.dp.toPx()

    for (e in layout.edges) {
        val effect = if (e.dashed) dashEffect else null
        val path = Path()
        val labelCenter: Offset
        val tip: Offset
        val tipAngle: Float
        if (e.isBackEdge) {
            val start = Offset(e.fromRect.right, e.fromRect.center.y)
            val end = Offset(e.toRect.right, e.toRect.center.y)
            val bow = 26.dp.toPx()
            val c1 = Offset(max(start.x, end.x) + bow, start.y)
            val c2 = Offset(max(start.x, end.x) + bow, end.y)
            path.moveTo(start.x, start.y)
            path.cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y)
            labelCenter = Offset((c1.x + c2.x) / 2f, (c1.y + c2.y) / 2f)
            tip = end
            tipAngle = atan2(end.y - c2.y, end.x - c2.x)
        } else {
            val (start, end, c1, c2) = if (horizontal) {
                val fwd = e.toRect.center.x >= e.fromRect.center.x
                val sx = if (fwd) e.fromRect.right else e.fromRect.left
                val ex = if (fwd) e.toRect.left else e.toRect.right
                val mx = (sx + ex) / 2f
                listOf(Offset(sx, e.fromRect.center.y), Offset(ex, e.toRect.center.y), Offset(mx, e.fromRect.center.y), Offset(mx, e.toRect.center.y))
            } else {
                val dn = e.toRect.center.y >= e.fromRect.center.y
                val sy = if (dn) e.fromRect.bottom else e.fromRect.top
                val ey = if (dn) e.toRect.top else e.toRect.bottom
                val my = (sy + ey) / 2f
                listOf(Offset(e.fromRect.center.x, sy), Offset(e.toRect.center.x, ey), Offset(e.fromRect.center.x, my), Offset(e.toRect.center.x, my))
            }
            path.moveTo(start.x, start.y)
            path.cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y)
            labelCenter = Offset(
                0.125f * start.x + 0.375f * c1.x + 0.375f * c2.x + 0.125f * end.x,
                0.125f * start.y + 0.375f * c1.y + 0.375f * c2.y + 0.125f * end.y,
            )
            tip = end
            tipAngle = atan2(end.y - c2.y, end.x - c2.x)
        }
        drawPath(path, palette.edgeStroke, style = Stroke(width = edgeWidth, cap = StrokeCap.Round, pathEffect = effect))
        when (e.endMarker) {
            CardEdgeEnd.None -> Unit
            CardEdgeEnd.Arrow -> drawArrowHead(tip, tipAngle, palette.edgeStroke, 7.dp.toPx(), filled = true)
            CardEdgeEnd.HollowTriangle -> {
                drawArrowHead(tip, tipAngle, palette.canvasBg, 8.dp.toPx(), filled = true)
                drawArrowHead(tip, tipAngle, palette.accentStroke, 8.dp.toPx(), filled = false)
            }
            CardEdgeEnd.FilledDiamond, CardEdgeEnd.HollowDiamond -> {
                val len = 7.dp.toPx()
                val half = 4.dp.toPx()
                val back = Offset(tip.x - len * 2 * cos(tipAngle), tip.y - len * 2 * sin(tipAngle))
                val mid = Offset(tip.x - len * cos(tipAngle), tip.y - len * sin(tipAngle))
                val perpX = -sin(tipAngle) * half
                val perpY = cos(tipAngle) * half
                val p = Path().apply {
                    moveTo(tip.x, tip.y)
                    lineTo(mid.x + perpX, mid.y + perpY)
                    lineTo(back.x, back.y)
                    lineTo(mid.x - perpX, mid.y - perpY)
                    close()
                }
                drawPath(p, if (e.endMarker == CardEdgeEnd.FilledDiamond) palette.accentFill else palette.canvasBg, style = Fill)
                drawPath(p, palette.accentStroke, style = Stroke(width = 1.2.dp.toPx(), join = StrokeJoin.Round))
            }
        }
        drawEdgeLabelPill(e.labelLayout, labelCenter, palette.canvasBg)
    }

    val strokePx = 1.dp.toPx()
    val cr = CornerRadius(8.dp.toPx())
    val padX = 12.dp.toPx()
    val padV = 6.dp.toPx()
    for (c in layout.cards) {
        drawRoundRect(palette.nodeFill, c.rect.topLeft, c.rect.size, cr)
        drawRoundRect(palette.nodeStroke, c.rect.topLeft, c.rect.size, cr, style = Stroke(width = strokePx))
        var cursorY = c.rect.top + padV
        c.stereotype?.let { st ->
            drawText(st, topLeft = Offset(c.rect.center.x - st.size.width / 2f, cursorY))
            cursorY += st.size.height + 2.dp.toPx()
        }
        drawText(c.title, topLeft = Offset(c.rect.center.x - c.title.size.width / 2f, cursorY))
        if (c.section1.isNotEmpty() || c.section2.isNotEmpty()) {
            drawLine(palette.nodeStroke, Offset(c.rect.left, c.headerBottom), Offset(c.rect.right, c.headerBottom), strokeWidth = 0.75.dp.toPx())
        }
        if (c.section1.isNotEmpty()) {
            var y = c.headerBottom + padV * 0.7f
            for (tl in c.section1) {
                drawText(tl, topLeft = Offset(c.rect.left + padX, y))
                y += tl.size.height + 3.dp.toPx()
            }
        }
        if (c.section2.isNotEmpty()) {
            if (c.section1.isNotEmpty()) {
                drawLine(palette.nodeStroke, Offset(c.rect.left, c.section1Bottom), Offset(c.rect.right, c.section1Bottom), strokeWidth = 0.75.dp.toPx())
            }
            var y = c.section1Bottom + padV * 0.7f
            for (tl in c.section2) {
                drawText(tl, topLeft = Offset(c.rect.left + padX, y))
                y += tl.size.height + 3.dp.toPx()
            }
        }
    }
}

private fun DrawScope.drawPie(layout: MermaidLayout.Pie, palette: MermaidPalette) {
    layout.titleLayout?.let { drawText(it, topLeft = layout.titlePos) }
    val pieTopLeft = Offset(layout.center.x - layout.radius, layout.center.y - layout.radius)
    val pieSize = Size(layout.radius * 2, layout.radius * 2)
    for (s in layout.slices) {
        val color = palette.seriesColors[s.colorIndex % palette.seriesColors.size]
        drawArc(color = color, startAngle = s.startAngle, sweepAngle = s.sweepAngle, useCenter = true, topLeft = pieTopLeft, size = pieSize)
        drawArc(
            color = palette.canvasBg,
            startAngle = s.startAngle,
            sweepAngle = s.sweepAngle,
            useCenter = true,
            topLeft = pieTopLeft,
            size = pieSize,
            style = Stroke(width = 1.5.dp.toPx()),
        )
    }
    val dotSize = 9.dp.toPx()
    layout.slices.forEachIndexed { i, s ->
        val color = palette.seriesColors[s.colorIndex % palette.seriesColors.size]
        val rowTop = layout.legendStart.y + i * layout.legendRowH
        val rowCenterY = rowTop + layout.legendRowH / 2f
        drawRoundRect(
            color = color,
            topLeft = Offset(layout.legendStart.x, rowCenterY - dotSize / 2f),
            size = Size(dotSize, dotSize),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
        drawText(
            s.legendLayout,
            topLeft = Offset(layout.legendStart.x + dotSize + 7.dp.toPx(), rowCenterY - s.legendLayout.size.height / 2f),
        )
    }
}

private fun DrawScope.drawMindmap(layout: MermaidLayout.Mindmap, palette: MermaidPalette) {
    val lineW = 1.4.dp.toPx()
    for ((start, end) in layout.links) {
        val midX = (start.x + end.x) / 2f
        val p = Path().apply {
            moveTo(start.x, start.y)
            cubicTo(midX, start.y, midX, end.y, end.x, end.y)
        }
        drawPath(p, palette.edgeStroke, style = Stroke(width = lineW, cap = StrokeCap.Round))
    }
    val strokePx = 1.dp.toPx()
    for (n in layout.nodes) {
        val cr = CornerRadius(if (n.depth == 0 || n.shape == FlowShape.Stadium) n.rect.height / 2f else 9.dp.toPx())
        val fill = when (n.depth) {
            0 -> palette.accentFill
            1 -> palette.decisionFill
            else -> palette.nodeFill
        }
        val border = when (n.depth) {
            0 -> palette.accentFill
            1 -> palette.accentStroke
            else -> palette.nodeStroke
        }
        drawRoundRect(fill, n.rect.topLeft, n.rect.size, cr)
        drawRoundRect(border, n.rect.topLeft, n.rect.size, cr, style = Stroke(width = strokePx))
        drawText(n.text, topLeft = Offset(n.rect.center.x - n.text.size.width / 2f, n.rect.center.y - n.text.size.height / 2f))
    }
}

private fun DrawScope.drawSequence(layout: MermaidLayout.Seq, palette: MermaidPalette) {
    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
    val strokePx = 1.dp.toPx()

    for (p in layout.participants) {
        drawLine(palette.nodeStroke, Offset(p.centerX, layout.lifelineTop), Offset(p.centerX, layout.lifelineBottom), strokeWidth = strokePx, pathEffect = dashEffect)
    }

    for (b in layout.blocks) {
        val cr = CornerRadius(8.dp.toPx())
        drawRoundRect(palette.subgraphFill, b.rect.topLeft, b.rect.size, cr)
        drawRoundRect(palette.subgraphStroke, b.rect.topLeft, b.rect.size, cr, style = Stroke(width = strokePx, pathEffect = dashEffect))
        val tagW = b.headerLayout.size.width + 12.dp.toPx()
        val tagH = b.headerLayout.size.height + 6.dp.toPx()
        drawRoundRect(palette.nodeFill, b.rect.topLeft, Size(tagW, tagH), CornerRadius(6.dp.toPx()))
        drawRoundRect(palette.subgraphStroke, b.rect.topLeft, Size(tagW, tagH), CornerRadius(6.dp.toPx()), style = Stroke(width = 0.75.dp.toPx()))
        drawText(b.headerLayout, topLeft = Offset(b.rect.left + 6.dp.toPx(), b.rect.top + 3.dp.toPx()))
        for ((divY, dl) in b.dividers) {
            drawLine(palette.subgraphStroke, Offset(b.rect.left, divY), Offset(b.rect.right, divY), strokeWidth = strokePx, pathEffect = dashEffect)
            dl?.let { drawText(it, topLeft = Offset(b.rect.left + 8.dp.toPx(), divY + 3.dp.toPx())) }
        }
    }

    for (n in layout.notes) {
        val cr = CornerRadius(6.dp.toPx())
        drawRoundRect(palette.noteFill, n.rect.topLeft, n.rect.size, cr)
        drawRoundRect(palette.noteStroke, n.rect.topLeft, n.rect.size, cr, style = Stroke(width = 0.75.dp.toPx()))
        drawText(n.text, topLeft = Offset(n.rect.center.x - n.text.size.width / 2f, n.rect.center.y - n.text.size.height / 2f))
    }

    val arrowStroke = 1.35.dp.toPx()
    for (m in layout.messages) {
        val effect = if (m.message.dashed) dashEffect else null
        if (m.fromX == m.toX) {
            val loopW = 28.dp.toPx()
            val loopH = 22.dp.toPx()
            val p = Path().apply {
                moveTo(m.fromX, m.y); lineTo(m.fromX + loopW, m.y); lineTo(m.fromX + loopW, m.y + loopH); lineTo(m.fromX, m.y + loopH)
            }
            drawPath(p, palette.edgeStroke, style = Stroke(width = arrowStroke, join = StrokeJoin.Round, pathEffect = effect))
            drawArrowHead(Offset(m.fromX, m.y + loopH), PI.toFloat(), palette.edgeStroke, 6.5.dp.toPx(), !m.message.openArrow)
            m.labelLayout?.let { tl -> drawText(tl, topLeft = Offset(m.fromX + 8.dp.toPx(), m.y - tl.size.height - 3.dp.toPx())) }
        } else {
            drawLine(palette.edgeStroke, Offset(m.fromX, m.y), Offset(m.toX, m.y), strokeWidth = arrowStroke, pathEffect = effect)
            val angle = if (m.toX > m.fromX) 0f else PI.toFloat()
            drawArrowHead(Offset(m.toX, m.y), angle, palette.edgeStroke, 6.5.dp.toPx(), !m.message.openArrow)
            if (m.message.bidirectional) {
                drawArrowHead(Offset(m.fromX, m.y), if (m.toX > m.fromX) PI.toFloat() else 0f, palette.edgeStroke, 6.5.dp.toPx(), !m.message.openArrow)
            }
            m.labelLayout?.let { tl ->
                val midX = (m.fromX + m.toX) / 2f
                drawText(tl, topLeft = Offset(midX - tl.size.width / 2f, m.y - tl.size.height - 4.dp.toPx()))
            }
        }
    }

    fun drawHeader(p: PlacedParticipant, rect: Rect) {
        val cr = CornerRadius(if (p.participant.isActor) rect.height / 2f else 8.dp.toPx())
        drawRoundRect(palette.nodeFill, rect.topLeft, rect.size, cr)
        drawRoundRect(palette.accentStroke, rect.topLeft, rect.size, cr, style = Stroke(width = strokePx))
        if (p.participant.isActor) {
            val headR = 3.5.dp.toPx()
            val headCy = rect.top + 8.dp.toPx()
            drawCircle(palette.accentStroke, radius = headR, center = Offset(rect.center.x, headCy), style = Stroke(width = 1.2.dp.toPx()))
            drawLine(palette.accentStroke, Offset(rect.center.x - 5.dp.toPx(), headCy + 6.dp.toPx()), Offset(rect.center.x + 5.dp.toPx(), headCy + 6.dp.toPx()), strokeWidth = 1.2.dp.toPx())
            drawText(p.text, topLeft = Offset(rect.center.x - p.text.size.width / 2f, rect.bottom - p.text.size.height - 5.dp.toPx()))
        } else {
            drawText(p.text, topLeft = Offset(rect.center.x - p.text.size.width / 2f, rect.center.y - p.text.size.height / 2f))
        }
    }
    for (p in layout.participants) {
        drawHeader(p, p.headerRect)
        if (layout.showBottomHeaders) {
            drawHeader(p, p.headerRect.translate(0f, layout.lifelineBottom - p.headerRect.top))
        }
    }
}

private fun DrawScope.drawEdgeLabelPill(labelLayout: TextLayoutResult?, center: Offset, bgColor: Color) {
    if (labelLayout == null) return
    val padH = 5.dp.toPx()
    val padV = 2.dp.toPx()
    val boxW = labelLayout.size.width + padH * 2
    val boxH = labelLayout.size.height + padV * 2
    val boxTopLeft = Offset(center.x - boxW / 2f, center.y - boxH / 2f)
    drawRoundRect(bgColor, boxTopLeft, Size(boxW, boxH), CornerRadius(4.dp.toPx()))
    drawText(labelLayout, topLeft = Offset(boxTopLeft.x + padH, boxTopLeft.y + padV))
}

private fun DrawScope.drawArrowHead(tip: Offset, angleRad: Float, color: Color, sizePx: Float, filled: Boolean) {
    val spread = 0.44f
    val left = Offset(tip.x - sizePx * cos(angleRad - spread), tip.y - sizePx * sin(angleRad - spread))
    val right = Offset(tip.x - sizePx * cos(angleRad + spread), tip.y - sizePx * sin(angleRad + spread))
    val path = Path().apply {
        moveTo(left.x, left.y)
        lineTo(tip.x, tip.y)
        lineTo(right.x, right.y)
        if (filled) close()
    }
    if (filled) {
        drawPath(path, color, style = Fill)
    } else {
        drawPath(path, color, style = Stroke(width = 1.35.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
