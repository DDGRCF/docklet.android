package dev.ddgrcf.sidekick.ui

/**
 * 纯 Kotlin Mermaid 解析器，覆盖 AI 对话中最常用的 7 类图表：
 * 1. `flowchart` / `graph`（TD/TB/BT/LR/RL，含全部常用节点形状、圆柱数据库、箭头标签与嵌套 subgraph）
 * 2. `sequenceDiagram`（participant/actor、各类箭头、自调用、Note、alt/else/opt/loop/par/critical/rect 区块）
 * 3. `stateDiagram` / `stateDiagram-v2`（起止点、复合状态、多行描述、方向）
 * 4. `classDiagram`（三栏类卡片：构造型/属性/方法、继承/组合/聚合/依赖/实现关系）
 * 5. `erDiagram`（实体属性卡片与乌鸦脚关系连线）
 * 6. `pie`（标题、切片数值与占比计算）
 * 7. `mindmap`（缩进树结构）
 *
 * 遇到不支持的图表类型（如 `gantt`、`gitGraph`）或超限/空图返回 `null`，无缝回退为源码块。
 */
internal sealed interface MermaidDiagram {
    data class Flowchart(
        val direction: FlowDirection,
        val nodes: List<FlowNode>,
        val edges: List<FlowEdge>,
        val subgraphs: List<FlowSubgraph> = emptyList(),
        val isStateDiagram: Boolean = false,
    ) : MermaidDiagram

    data class Sequence(
        val participants: List<SeqParticipant>,
        val events: List<SeqEvent>,
    ) : MermaidDiagram

    data class ClassDiagram(
        val direction: FlowDirection = FlowDirection.TD,
        val classes: List<ClassNode>,
        val relations: List<ClassRelation>,
    ) : MermaidDiagram

    data class ErDiagram(
        val entities: List<ErEntity>,
        val relations: List<ErRelation>,
    ) : MermaidDiagram

    data class Pie(
        val title: String,
        val showData: Boolean,
        val slices: List<PieSlice>,
    ) : MermaidDiagram

    data class Mindmap(
        val root: MindmapNode,
    ) : MermaidDiagram
}

internal enum class FlowDirection { TD, BT, LR, RL }

internal enum class FlowShape {
    Rect,
    Round,
    Stadium,
    Cylinder,
    Diamond,
    Circle,
    DoubleCircle,
    Subroutine,
    Hexagon,
    Parallelogram,
    StartPoint,
    EndPoint,
}

internal data class FlowNode(
    val id: String,
    val label: String,
    val shape: FlowShape = FlowShape.Rect,
)

internal enum class FlowEdgeStyle { Solid, Dashed, Thick, Invisible }

internal data class FlowEdge(
    val from: String,
    val to: String,
    val label: String = "",
    val style: FlowEdgeStyle = FlowEdgeStyle.Solid,
    val hasArrow: Boolean = true,
    val hasStartArrow: Boolean = false,
)

internal data class FlowSubgraph(
    val id: String,
    val title: String,
    val nodeIds: Set<String>,
)

internal data class SeqParticipant(
    val id: String,
    val label: String,
    val isActor: Boolean = false,
)

internal enum class SeqNotePlacement { LeftOf, RightOf, Over }

internal sealed interface SeqEvent {
    data class Message(
        val from: String,
        val to: String,
        val text: String,
        val dashed: Boolean,
        val openArrow: Boolean,
        val bidirectional: Boolean = false,
    ) : SeqEvent

    data class Note(
        val placement: SeqNotePlacement,
        val actors: List<String>,
        val text: String,
    ) : SeqEvent

    data class BlockStart(val kind: String, val label: String) : SeqEvent
    data class BlockDivider(val kind: String, val label: String) : SeqEvent
    data object BlockEnd : SeqEvent
}

internal data class ClassNode(
    val id: String,
    val title: String,
    val stereotype: String = "",
    val fields: List<String> = emptyList(),
    val methods: List<String> = emptyList(),
)

internal enum class ClassRelationKind {
    Inheritance,
    Realization,
    Composition,
    Aggregation,
    Association,
    Dependency,
    Link,
}

internal data class ClassRelation(
    val from: String,
    val to: String,
    val kind: ClassRelationKind,
    val label: String = "",
    val dashed: Boolean = false,
)

internal data class ErEntity(
    val id: String,
    val attributes: List<String> = emptyList(),
)

internal data class ErRelation(
    val from: String,
    val to: String,
    val label: String = "",
    val dashed: Boolean = false,
    val leftCard: String = "",
    val rightCard: String = "",
)

internal data class PieSlice(
    val label: String,
    val value: Double,
)

internal data class MindmapNode(
    val label: String,
    val shape: FlowShape = FlowShape.Round,
    val children: List<MindmapNode> = emptyList(),
)

private const val MAX_MERMAID_NODES = 60
private const val MAX_MERMAID_EDGES = 120
private const val MAX_SEQ_PARTICIPANTS = 12
private const val MAX_SEQ_EVENTS = 80
private const val MAX_PIE_SLICES = 16
private const val MAX_MINDMAP_NODES = 60

internal fun parseMermaid(raw: String): MermaidDiagram? {
    val rawLines = raw.replace("\r\n", "\n").replace('\r', '\n').lines()
    val firstNonEmptyIdx = rawLines.indexOfFirst {
        val t = stripMermaidComment(it).trim()
        t.isNotEmpty() && !t.startsWith("%%")
    }
    if (firstNonEmptyIdx < 0) return null

    val header = stripMermaidComment(rawLines[firstNonEmptyIdx]).trim()
    val headerLower = header.lowercase()
    val remainingRaw = rawLines.drop(firstNonEmptyIdx + 1)
    if (headerLower == "mindmap" || headerLower.startsWith("mindmap ")) {
        return parseMindmap(remainingRaw)
    }

    val body = remainingRaw
        .map { stripMermaidComment(it).trim() }
        .filter { it.isNotEmpty() && !it.startsWith("%%") }
    return when {
        headerLower.startsWith("flowchart") || headerLower.startsWith("graph") -> parseFlowchart(header, body)
        headerLower.startsWith("sequencediagram") -> parseSequence(body)
        headerLower.startsWith("statediagram") -> parseStateDiagram(body)
        headerLower.startsWith("classdiagram") -> parseClassDiagram(body)
        headerLower.startsWith("erdiagram") -> parseErDiagram(body)
        headerLower == "pie" || headerLower.startsWith("pie ") -> parsePie(header, body)
        else -> null
    }
}

private fun stripMermaidComment(line: String): String {
    var inQuote = false
    var i = 0
    while (i < line.length) {
        val c = line[i]
        if (c == '"') inQuote = !inQuote
        if (!inQuote && c == '%' && i + 1 < line.length && line[i + 1] == '%') {
            return line.substring(0, i)
        }
        i++
    }
    return line
}

private fun cleanMermaidLabel(raw: String): String {
    var s = raw.trim()
    if (s.length >= 2 && ((s.startsWith('"') && s.endsWith('"')) || (s.startsWith('`') && s.endsWith('`')))) {
        s = s.substring(1, s.length - 1)
    }
    return s
        .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
        .replace("\\n", "\n")
        .replace("&quot;", "\"")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
        .trim()
}

// ---------------------------------------------------------------------------
// Flowchart / Graph parser
// ---------------------------------------------------------------------------

private fun parseFlowDirection(token: String?): FlowDirection = when (token?.uppercase()) {
    "LR" -> FlowDirection.LR
    "RL" -> FlowDirection.RL
    "BT" -> FlowDirection.BT
    else -> FlowDirection.TD
}

private fun parseFlowchart(header: String, body: List<String>): MermaidDiagram.Flowchart? {
    val headerTokens = header.split(Regex("""\s+""")).filter { it.isNotEmpty() }
    val direction = parseFlowDirection(headerTokens.getOrNull(1))
    val nodes = LinkedHashMap<String, FlowNode>()
    val edges = ArrayList<FlowEdge>()
    val subgraphStack = ArrayDeque<Pair<String, MutableSet<String>>>()
    val subgraphTitles = LinkedHashMap<String, String>()
    val completedSubgraphs = ArrayList<FlowSubgraph>()
    var subgraphSeq = 0

    fun registerNode(node: FlowNode) {
        val existing = nodes[node.id]
        if (existing == null) {
            nodes[node.id] = node
        } else {
            val upgradedLabel = if (existing.label == existing.id && node.label != node.id) node.label else existing.label
            val upgradedShape = if (existing.shape == FlowShape.Rect && node.shape != FlowShape.Rect) node.shape else existing.shape
            nodes[node.id] = existing.copy(label = upgradedLabel, shape = upgradedShape)
        }
        subgraphStack.forEach { it.second.add(node.id) }
    }

    val statements = body.flatMap { splitSemicolonsOutsideQuotes(it) }.map { it.trim() }.filter { it.isNotEmpty() }
    for (stmt in statements) {
        val lower = stmt.lowercase()
        if (lower.startsWith("classdef ") || lower.startsWith("class ") || lower.startsWith("style ") ||
            lower.startsWith("linkstyle ") || lower.startsWith("click ") || lower.startsWith("direction ") ||
            lower.startsWith("accTitle") || lower.startsWith("accDescr")
        ) {
            continue
        }
        if (lower == "end") {
            val finished = subgraphStack.removeLastOrNull()
            if (finished != null && finished.second.isNotEmpty()) {
                completedSubgraphs.add(FlowSubgraph(finished.first, subgraphTitles[finished.first] ?: finished.first, finished.second.toSet()))
            }
            continue
        }
        if (lower.startsWith("subgraph")) {
            val rest = stmt.substring("subgraph".length).trim()
            val (sgId, sgTitle) = parseSubgraphHeader(rest, ++subgraphSeq)
            subgraphTitles[sgId] = sgTitle
            subgraphStack.addLast(sgId to LinkedHashSet())
            continue
        }

        val parsed = parseFlowStatement(stmt)
        if (parsed != null) {
            for (n in parsed.nodes) registerNode(n)
            edges.addAll(parsed.edges)
        }
        if (nodes.size > MAX_MERMAID_NODES || edges.size > MAX_MERMAID_EDGES) return null
    }
    while (subgraphStack.isNotEmpty()) {
        val finished = subgraphStack.removeLast()
        if (finished.second.isNotEmpty()) {
            completedSubgraphs.add(FlowSubgraph(finished.first, subgraphTitles[finished.first] ?: finished.first, finished.second.toSet()))
        }
    }
    if (nodes.isEmpty()) return null
    return MermaidDiagram.Flowchart(
        direction = direction,
        nodes = nodes.values.toList(),
        edges = edges,
        subgraphs = completedSubgraphs,
    )
}

private fun parseSubgraphHeader(rest: String, seq: Int): Pair<String, String> {
    if (rest.isEmpty()) return "sg_$seq" to ""
    val bracketIdx = rest.indexOf('[')
    if (bracketIdx > 0 && rest.endsWith(']')) {
        val id = rest.substring(0, bracketIdx).trim()
        val title = cleanMermaidLabel(rest.substring(bracketIdx + 1, rest.length - 1))
        return id.ifEmpty { "sg_$seq" } to title
    }
    val cleaned = cleanMermaidLabel(rest)
    return "sg_$seq" to cleaned
}

private fun splitSemicolonsOutsideQuotes(line: String): List<String> {
    val result = ArrayList<String>(1)
    var inQuote = false
    var start = 0
    for (i in line.indices) {
        val c = line[i]
        if (c == '"') inQuote = !inQuote
        else if (c == ';' && !inQuote) {
            result.add(line.substring(start, i))
            start = i + 1
        }
    }
    result.add(line.substring(start))
    return result
}

private data class FlowStmtResult(val nodes: List<FlowNode>, val edges: List<FlowEdge>)

private data class EdgeToken(
    val start: Int,
    val end: Int,
    val style: FlowEdgeStyle,
    val hasArrow: Boolean,
    val hasStartArrow: Boolean,
    val label: String,
)

private fun findFlowEdges(stmt: String): List<EdgeToken> {
    val tokens = ArrayList<EdgeToken>()
    var i = 0
    var inQuote = false
    var depth = 0
    while (i < stmt.length) {
        val c = stmt[i]
        if (c == '"') {
            inQuote = !inQuote
            i++
            continue
        }
        if (!inQuote) {
            when (c) {
                '[', '(', '{' -> { depth++; i++; continue }
                ']', ')', '}' -> { if (depth > 0) depth--; i++; continue }
            }
            if (depth == 0) {
                val edge = matchEdgeAt(stmt, i)
                if (edge != null) {
                    tokens.add(edge)
                    i = edge.end
                    continue
                }
            }
        }
        i++
    }
    return tokens
}

private fun matchEdgeAt(stmt: String, start: Int): EdgeToken? {
    val rest = stmt.substring(start)
    val inlineSolid = Regex("""^--\s+(.+?)\s+(-->|---)""").find(rest)
    if (inlineSolid != null) {
        return EdgeToken(
            start = start,
            end = start + inlineSolid.value.length,
            style = FlowEdgeStyle.Solid,
            hasArrow = inlineSolid.groupValues[2].endsWith(">"),
            hasStartArrow = false,
            label = cleanMermaidLabel(inlineSolid.groupValues[1]),
        )
    }
    val inlineDashed = Regex("""^-\.\s*(.+?)\s*\.->""").find(rest)
    if (inlineDashed != null) {
        return EdgeToken(
            start = start,
            end = start + inlineDashed.value.length,
            style = FlowEdgeStyle.Dashed,
            hasArrow = true,
            hasStartArrow = false,
            label = cleanMermaidLabel(inlineDashed.groupValues[1]),
        )
    }
    val inlineThick = Regex("""^==\s+(.+?)\s+(==>|===)""").find(rest)
    if (inlineThick != null) {
        return EdgeToken(
            start = start,
            end = start + inlineThick.value.length,
            style = FlowEdgeStyle.Thick,
            hasArrow = inlineThick.groupValues[2].endsWith(">"),
            hasStartArrow = false,
            label = cleanMermaidLabel(inlineThick.groupValues[1]),
        )
    }
    val op = Regex("""^(<-->|<-\.->|<==>|o--o|x--x|~~~|-->|---|-\.->|-\.-|==>|===|--o|--x)""").find(rest) ?: return null
    val opStr = op.value
    var end = start + opStr.length
    var label = ""
    val afterOp = stmt.substring(end).trimStart()
    if (afterOp.startsWith('|')) {
        val closePipe = afterOp.indexOf('|', 1)
        if (closePipe > 0) {
            label = cleanMermaidLabel(afterOp.substring(1, closePipe))
            val leadingWs = stmt.length - end - afterOp.length
            end += leadingWs + closePipe + 1
        }
    }
    val style = when {
        opStr == "~~~" -> FlowEdgeStyle.Invisible
        opStr.contains("==") -> FlowEdgeStyle.Thick
        opStr.contains('.') -> FlowEdgeStyle.Dashed
        else -> FlowEdgeStyle.Solid
    }
    val hasArrow = opStr.endsWith(">")
    val hasStartArrow = opStr.startsWith("<")
    return EdgeToken(start, end, style, hasArrow, hasStartArrow, label)
}

private fun parseFlowStatement(stmt: String): FlowStmtResult? {
    val edgeTokens = findFlowEdges(stmt)
    if (edgeTokens.isEmpty()) {
        val single = parseFlowNodeToken(stmt) ?: return null
        return FlowStmtResult(listOf(single), emptyList())
    }
    val segments = ArrayList<String>(edgeTokens.size + 1)
    var pos = 0
    for (et in edgeTokens) {
        segments.add(stmt.substring(pos, et.start).trim())
        pos = et.end
    }
    segments.add(stmt.substring(pos).trim())

    val allNodes = ArrayList<FlowNode>()
    val allEdges = ArrayList<FlowEdge>()
    val parsedGroups = segments.map { seg ->
        seg.split('&').mapNotNull { parseFlowNodeToken(it.trim()) }
    }
    if (parsedGroups.any { it.isEmpty() }) return null
    parsedGroups.forEach { allNodes.addAll(it) }

    for (idx in edgeTokens.indices) {
        val et = edgeTokens[idx]
        for (src in parsedGroups[idx]) {
            for (dst in parsedGroups[idx + 1]) {
                allEdges.add(FlowEdge(src.id, dst.id, et.label, et.style, et.hasArrow, et.hasStartArrow))
            }
        }
    }
    return FlowStmtResult(allNodes, allEdges)
}

private val NODE_ID_PREFIX = Regex("""^([A-Za-z0-9_.\u4e00-\u9fa5-]+)""")

private fun parseFlowNodeToken(raw: String): FlowNode? {
    val token = raw.substringBefore(":::").trim()
    if (token.isEmpty()) return null
    val idMatch = NODE_ID_PREFIX.find(token) ?: return null
    val id = idMatch.groupValues[1]
    val rest = token.substring(id.length).trim()
    if (rest.isEmpty()) return FlowNode(id, id, FlowShape.Rect)

    val (shape, inner) = when {
        rest.startsWith("(((") && rest.endsWith(")))") -> FlowShape.DoubleCircle to rest.substring(3, rest.length - 3)
        rest.startsWith("([") && rest.endsWith("])") -> FlowShape.Stadium to rest.substring(2, rest.length - 2)
        rest.startsWith("[(") && rest.endsWith(")]") -> FlowShape.Cylinder to rest.substring(2, rest.length - 2)
        rest.startsWith("((") && rest.endsWith("))") -> FlowShape.Circle to rest.substring(2, rest.length - 2)
        rest.startsWith("[[") && rest.endsWith("]]") -> FlowShape.Subroutine to rest.substring(2, rest.length - 2)
        rest.startsWith("{{") && rest.endsWith("}}") -> FlowShape.Hexagon to rest.substring(2, rest.length - 2)
        rest.startsWith("[/") && rest.endsWith("/]") -> FlowShape.Parallelogram to rest.substring(2, rest.length - 2)
        rest.startsWith("[\\") && rest.endsWith("\\]") -> FlowShape.Parallelogram to rest.substring(2, rest.length - 2)
        rest.startsWith("[") && rest.endsWith("]") -> FlowShape.Rect to rest.substring(1, rest.length - 1)
        rest.startsWith("(") && rest.endsWith(")") -> FlowShape.Round to rest.substring(1, rest.length - 1)
        rest.startsWith("{") && rest.endsWith("}") -> FlowShape.Diamond to rest.substring(1, rest.length - 1)
        else -> return FlowNode(id, id, FlowShape.Rect)
    }
    val label = cleanMermaidLabel(inner).ifEmpty { id }
    return FlowNode(id, label, shape)
}

// ---------------------------------------------------------------------------
// StateDiagram parser (reuses Flowchart layout & renderer)
// ---------------------------------------------------------------------------

private fun parseStateDiagram(body: List<String>): MermaidDiagram.Flowchart? {
    var direction = FlowDirection.TD
    val nodes = LinkedHashMap<String, FlowNode>()
    val edges = ArrayList<FlowEdge>()
    val compositeStack = ArrayDeque<Pair<String, MutableSet<String>>>()
    val compositeTitles = LinkedHashMap<String, String>()
    val subgraphs = ArrayList<FlowSubgraph>()
    var startCount = 0
    var endCount = 0

    fun ensureState(id: String, label: String? = null, shape: FlowShape = FlowShape.Round): FlowNode {
        val existing = nodes[id]
        val node = if (existing == null) {
            FlowNode(id, label ?: id, shape).also { nodes[id] = it }
        } else if (label != null && existing.label == existing.id) {
            existing.copy(label = label).also { nodes[id] = it }
        } else {
            existing
        }
        compositeStack.forEach { it.second.add(id) }
        return node
    }

    val stateAliasRegex = Regex("""^state\s+"([^"]+)"\s+as\s+([A-Za-z0-9_-]+)(\s*\{)?""", RegexOption.IGNORE_CASE)
    val compositeOpenRegex = Regex("""^state\s+([A-Za-z0-9_\u4e00-\u9fa5-]+)\s*\{$""", RegexOption.IGNORE_CASE)
    val transitionRegex = Regex("""^(\[\*\]|[A-Za-z0-9_\u4e00-\u9fa5-]+)\s*-->\s*(\[\*\]|[A-Za-z0-9_\u4e00-\u9fa5-]+)(?:\s*:\s*(.*))?$""")
    val stateDescRegex = Regex("""^([A-Za-z0-9_\u4e00-\u9fa5-]+)\s*:\s*(.+)$""")

    for (line in body) {
        val lower = line.lowercase()
        if (lower.startsWith("direction ")) {
            direction = parseFlowDirection(line.substringAfter(' ').trim())
            continue
        }
        if (line == "}") {
            val closed = compositeStack.removeLastOrNull()
            if (closed != null && closed.second.isNotEmpty()) {
                subgraphs.add(FlowSubgraph(closed.first, compositeTitles[closed.first] ?: closed.first, closed.second.toSet()))
            }
            continue
        }
        if (lower.startsWith("note ") || lower == "end note" || lower.startsWith("classdef ") || lower.startsWith("class ")) {
            continue
        }
        val alias = stateAliasRegex.find(line)
        if (alias != null) {
            val title = cleanMermaidLabel(alias.groupValues[1])
            val id = alias.groupValues[2]
            if (alias.groupValues[3].contains('{')) {
                compositeTitles[id] = title
                compositeStack.addLast(id to LinkedHashSet())
            } else {
                ensureState(id, title)
            }
            continue
        }
        val comp = compositeOpenRegex.find(line)
        if (comp != null) {
            val id = comp.groupValues[1]
            compositeTitles[id] = id
            compositeStack.addLast(id to LinkedHashSet())
            continue
        }
        val trans = transitionRegex.find(line)
        if (trans != null) {
            val rawFrom = trans.groupValues[1]
            val rawTo = trans.groupValues[2]
            val label = cleanMermaidLabel(trans.groupValues[3])
            val fromId = if (rawFrom == "[*]") {
                val id = "__start_${++startCount}"
                ensureState(id, "", FlowShape.StartPoint)
                id
            } else {
                ensureState(rawFrom).id
            }
            val toId = if (rawTo == "[*]") {
                val id = "__end_${++endCount}"
                ensureState(id, "", FlowShape.EndPoint)
                id
            } else {
                ensureState(rawTo).id
            }
            edges.add(FlowEdge(fromId, toId, label, FlowEdgeStyle.Solid, hasArrow = true))
            if (nodes.size > MAX_MERMAID_NODES || edges.size > MAX_MERMAID_EDGES) return null
            continue
        }
        val desc = stateDescRegex.find(line)
        if (desc != null && !lower.startsWith("state ")) {
            val id = desc.groupValues[1]
            val text = cleanMermaidLabel(desc.groupValues[2])
            val existing = nodes[id]
            val merged = if (existing == null || existing.label == id) "$id\n$text" else "${existing.label}\n$text"
            nodes[id] = FlowNode(id, merged, FlowShape.Round)
            compositeStack.forEach { it.second.add(id) }
        }
    }
    if (nodes.isEmpty()) return null
    return MermaidDiagram.Flowchart(
        direction = direction,
        nodes = nodes.values.toList(),
        edges = edges,
        subgraphs = subgraphs,
        isStateDiagram = true,
    )
}

// ---------------------------------------------------------------------------
// SequenceDiagram parser
// ---------------------------------------------------------------------------

private val SEQ_DECL_REGEX = Regex("""^(participant|actor)\s+([^\s]+)(?:\s+as\s+(.+))?$""", RegexOption.IGNORE_CASE)
private val SEQ_MSG_REGEX = Regex("""^([^\s:]+?)\s*(<<-->>|<<->>|-->>|->>|-->|->|--x|-x|--\)|-\))[+-]?\s*([^\s:]+?)\s*:\s*(.*)$""")
private val SEQ_NOTE_REGEX = Regex("""^note\s+(left of|right of|over)\s+([^:]+)\s*:\s*(.*)$""", RegexOption.IGNORE_CASE)

private fun parseSequence(body: List<String>): MermaidDiagram.Sequence? {
    val participants = LinkedHashMap<String, SeqParticipant>()
    val events = ArrayList<SeqEvent>()

    fun ensureParticipant(id: String, label: String? = null, isActor: Boolean = false) {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return
        val existing = participants[cleanId]
        if (existing == null) {
            participants[cleanId] = SeqParticipant(cleanId, cleanMermaidLabel(label ?: cleanId), isActor)
        } else if (label != null) {
            participants[cleanId] = existing.copy(label = cleanMermaidLabel(label), isActor = isActor || existing.isActor)
        }
    }

    for (line in body) {
        val lower = line.lowercase()
        if (lower == "autonumber" || lower.startsWith("activate ") || lower.startsWith("deactivate ") ||
            lower.startsWith("title ") || lower.startsWith("box ") || lower.startsWith("create ") || lower.startsWith("destroy ")
        ) {
            continue
        }
        val decl = SEQ_DECL_REGEX.find(line)
        if (decl != null) {
            val isActor = decl.groupValues[1].equals("actor", ignoreCase = true)
            val id = decl.groupValues[2]
            val alias = decl.groupValues[3].takeIf { it.isNotBlank() }
            ensureParticipant(id, alias, isActor)
            if (participants.size > MAX_SEQ_PARTICIPANTS) return null
            continue
        }
        val note = SEQ_NOTE_REGEX.find(line)
        if (note != null) {
            val placement = when (note.groupValues[1].lowercase()) {
                "left of" -> SeqNotePlacement.LeftOf
                "right of" -> SeqNotePlacement.RightOf
                else -> SeqNotePlacement.Over
            }
            val actors = note.groupValues[2].split(',').map { it.trim() }.filter { it.isNotEmpty() }
            actors.forEach { ensureParticipant(it) }
            events.add(SeqEvent.Note(placement, actors, cleanMermaidLabel(note.groupValues[3])))
            continue
        }
        if (lower == "end") {
            events.add(SeqEvent.BlockEnd)
            continue
        }
        val blockStart = Regex("""^(alt|opt|loop|par|critical|break|rect)\b\s*(.*)$""", RegexOption.IGNORE_CASE).find(line)
        if (blockStart != null) {
            events.add(SeqEvent.BlockStart(blockStart.groupValues[1].lowercase(), cleanMermaidLabel(blockStart.groupValues[2])))
            continue
        }
        val blockDiv = Regex("""^(else|and|option)\b\s*(.*)$""", RegexOption.IGNORE_CASE).find(line)
        if (blockDiv != null) {
            events.add(SeqEvent.BlockDivider(blockDiv.groupValues[1].lowercase(), cleanMermaidLabel(blockDiv.groupValues[2])))
            continue
        }
        val msg = SEQ_MSG_REGEX.find(line)
        if (msg != null) {
            val from = msg.groupValues[1].trim()
            val arrow = msg.groupValues[2]
            val to = msg.groupValues[3].trim()
            val text = cleanMermaidLabel(msg.groupValues[4])
            ensureParticipant(from)
            ensureParticipant(to)
            events.add(
                SeqEvent.Message(
                    from = from,
                    to = to,
                    text = text,
                    dashed = arrow.contains("--"),
                    openArrow = arrow == "->" || arrow == "-->" || arrow.endsWith(")"),
                    bidirectional = arrow.startsWith("<<"),
                ),
            )
            if (participants.size > MAX_SEQ_PARTICIPANTS || events.size > MAX_SEQ_EVENTS) return null
        }
    }
    if (participants.isEmpty() || events.isEmpty()) return null
    return MermaidDiagram.Sequence(participants.values.toList(), events)
}

// ---------------------------------------------------------------------------
// ClassDiagram parser
// ---------------------------------------------------------------------------

private val CLASS_BLOCK_OPEN = Regex("""^class\s+([A-Za-z0-9_.\u4e00-\u9fa5-]+)(?:\s*\["([^"]+)"\])?(?:\s*\{)?$""")
private val CLASS_MEMBER_LINE = Regex("""^([A-Za-z0-9_.\u4e00-\u9fa5-]+)\s*:\s*(.+)$""")
private val CLASS_REL_REGEX = Regex(
    """^([A-Za-z0-9_.\u4e00-\u9fa5-]+)(?:\s+"[^"]*")?\s*(<\|\.\.|\.\.\|>|<\|--|--\|>|\*--|--\*|o--|--o|<--|-->|<\.\.|\.\.>|<\.\.>|--|\.\.)\s*(?:"[^"]*"\s+)?([A-Za-z0-9_.\u4e00-\u9fa5-]+)(?:\s*:\s*(.*))?$""",
)

private fun parseClassDiagram(body: List<String>): MermaidDiagram.ClassDiagram? {
    var direction = FlowDirection.TD
    val classes = LinkedHashMap<String, ClassNode>()
    val relations = ArrayList<ClassRelation>()
    var openClassId: String? = null

    fun ensureClass(id: String, title: String? = null): ClassNode {
        val existing = classes[id]
        if (existing == null) {
            return ClassNode(id, title ?: id).also { classes[id] = it }
        }
        if (title != null && existing.title == existing.id) {
            return existing.copy(title = title).also { classes[id] = it }
        }
        return existing
    }

    fun addMember(id: String, rawMember: String) {
        val m = rawMember.trim()
        if (m.isEmpty()) return
        val cur = ensureClass(id)
        if (m.startsWith("<<") && m.endsWith(">>")) {
            classes[id] = cur.copy(stereotype = m)
        } else if (m.contains('(')) {
            classes[id] = cur.copy(methods = cur.methods + m)
        } else {
            classes[id] = cur.copy(fields = cur.fields + m)
        }
    }

    for (line in body) {
        val lower = line.lowercase()
        if (openClassId != null) {
            if (line == "}") {
                openClassId = null
            } else {
                addMember(openClassId, line)
            }
            continue
        }
        if (lower.startsWith("direction ")) {
            direction = parseFlowDirection(line.substringAfter(' ').trim())
            continue
        }
        if (lower.startsWith("namespace ") || line == "}" || lower.startsWith("note ") || lower.startsWith("style ")) {
            continue
        }
        val rel = CLASS_REL_REGEX.find(line)
        if (rel != null) {
            val left = rel.groupValues[1]
            val op = rel.groupValues[2]
            val right = rel.groupValues[3]
            val label = cleanMermaidLabel(rel.groupValues[4])
            ensureClass(left)
            ensureClass(right)
            val (from, to, kind, dashed) = when (op) {
                "<|--" -> Quad(right, left, ClassRelationKind.Inheritance, false)
                "--|>" -> Quad(left, right, ClassRelationKind.Inheritance, false)
                "<|.." -> Quad(right, left, ClassRelationKind.Realization, true)
                "..|>" -> Quad(left, right, ClassRelationKind.Realization, true)
                "*--" -> Quad(left, right, ClassRelationKind.Composition, false)
                "--*" -> Quad(right, left, ClassRelationKind.Composition, false)
                "o--" -> Quad(left, right, ClassRelationKind.Aggregation, false)
                "--o" -> Quad(right, left, ClassRelationKind.Aggregation, false)
                "-->" -> Quad(left, right, ClassRelationKind.Association, false)
                "<--" -> Quad(right, left, ClassRelationKind.Association, false)
                "..>" -> Quad(left, right, ClassRelationKind.Dependency, true)
                "<.." -> Quad(right, left, ClassRelationKind.Dependency, true)
                ".." -> Quad(left, right, ClassRelationKind.Link, true)
                else -> Quad(left, right, ClassRelationKind.Link, false)
            }
            relations.add(ClassRelation(from, to, kind, label, dashed))
            if (classes.size > MAX_MERMAID_NODES || relations.size > MAX_MERMAID_EDGES) return null
            continue
        }
        val cls = CLASS_BLOCK_OPEN.find(line)
        if (cls != null) {
            val id = cls.groupValues[1]
            val title = cls.groupValues[2].takeIf { it.isNotBlank() }?.let(::cleanMermaidLabel)
            ensureClass(id, title)
            if (line.endsWith("{")) openClassId = id
            continue
        }
        val member = CLASS_MEMBER_LINE.find(line)
        if (member != null) {
            addMember(member.groupValues[1], member.groupValues[2])
        }
    }
    if (classes.isEmpty()) return null
    return MermaidDiagram.ClassDiagram(direction, classes.values.toList(), relations)
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

// ---------------------------------------------------------------------------
// ER Diagram parser
// ---------------------------------------------------------------------------

private val ER_REL_REGEX = Regex(
    """^([A-Za-z0-9_\u4e00-\u9fa5-]+)\s+([|o}{]{2})(--|\.\.)([|o}{]{2})\s+([A-Za-z0-9_\u4e00-\u9fa5-]+)(?:\s*:\s*(.*))?$""",
)
private val ER_ENTITY_OPEN = Regex("""^([A-Za-z0-9_\u4e00-\u9fa5-]+)\s*\{$""")

private fun parseErDiagram(body: List<String>): MermaidDiagram.ErDiagram? {
    val entities = LinkedHashMap<String, MutableList<String>>()
    val relations = ArrayList<ErRelation>()
    var openEntity: String? = null

    for (line in body) {
        if (openEntity != null) {
            if (line == "}") {
                openEntity = null
            } else {
                entities.getOrPut(openEntity) { ArrayList() }.add(line.replace(Regex("""\s+"""), " "))
            }
            continue
        }
        val open = ER_ENTITY_OPEN.find(line)
        if (open != null) {
            openEntity = open.groupValues[1]
            entities.getOrPut(openEntity) { ArrayList() }
            continue
        }
        val rel = ER_REL_REGEX.find(line)
        if (rel != null) {
            val from = rel.groupValues[1]
            val leftCard = rel.groupValues[2]
            val dashed = rel.groupValues[3] == ".."
            val rightCard = rel.groupValues[4]
            val to = rel.groupValues[5]
            val label = cleanMermaidLabel(rel.groupValues[6])
            entities.getOrPut(from) { ArrayList() }
            entities.getOrPut(to) { ArrayList() }
            relations.add(ErRelation(from, to, label, dashed, leftCard, rightCard))
            if (entities.size > MAX_MERMAID_NODES || relations.size > MAX_MERMAID_EDGES) return null
        }
    }
    if (entities.isEmpty()) return null
    return MermaidDiagram.ErDiagram(
        entities = entities.map { (id, attrs) -> ErEntity(id, attrs) },
        relations = relations,
    )
}

// ---------------------------------------------------------------------------
// Pie Chart parser
// ---------------------------------------------------------------------------

private val PIE_SLICE_REGEX = Regex("""^"([^"]+)"\s*:\s*([0-9]+(?:\.[0-9]+)?)$""")

private fun parsePie(header: String, body: List<String>): MermaidDiagram.Pie? {
    var showData = header.contains("showData", ignoreCase = true)
    var title = Regex("""title\s+(.+)$""", RegexOption.IGNORE_CASE).find(header)?.groupValues?.get(1)?.let(::cleanMermaidLabel).orEmpty()
    val slices = ArrayList<PieSlice>()

    for (line in body) {
        val lower = line.lowercase()
        if (lower == "showdata") {
            showData = true
            continue
        }
        if (lower.startsWith("title ")) {
            title = cleanMermaidLabel(line.substring(6))
            continue
        }
        val m = PIE_SLICE_REGEX.find(line) ?: continue
        val v = m.groupValues[2].toDoubleOrNull() ?: continue
        if (v > 0.0) {
            slices.add(PieSlice(cleanMermaidLabel(m.groupValues[1]), v))
        }
        if (slices.size > MAX_PIE_SLICES) return null
    }
    if (slices.isEmpty()) return null
    return MermaidDiagram.Pie(title = title, showData = showData, slices = slices)
}

// ---------------------------------------------------------------------------
// Mindmap parser (indentation tree)
// ---------------------------------------------------------------------------

private fun parseMindmap(rawLines: List<String>): MermaidDiagram.Mindmap? {
    data class MutableNode(val indent: Int, val label: String, val shape: FlowShape, val children: MutableList<MutableNode> = ArrayList())
    val stack = ArrayDeque<MutableNode>()
    var root: MutableNode? = null
    var count = 0

    for (rawLine in rawLines) {
        val cleaned = stripMermaidComment(rawLine)
        val trimmed = cleaned.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("%%") || trimmed.startsWith("::icon(") || trimmed.startsWith(":::")) continue
        val indent = cleaned.takeWhile { it == ' ' || it == '\t' }.sumOf { if (it == '\t') 4 else 1 }
        val (shape, label) = parseMindmapNodeLabel(trimmed)
        if (label.isEmpty()) continue
        count++
        if (count > MAX_MINDMAP_NODES) return null
        val node = MutableNode(indent, label, shape)
        if (root == null) {
            root = node
            stack.addLast(node)
        } else {
            while (stack.size > 1 && stack.last().indent >= indent) {
                stack.removeLast()
            }
            stack.last().children.add(node)
            stack.addLast(node)
        }
    }
    fun freeze(m: MutableNode): MindmapNode = MindmapNode(m.label, m.shape, m.children.map(::freeze))
    return root?.let { MermaidDiagram.Mindmap(freeze(it)) }
}

private fun parseMindmapNodeLabel(token: String): Pair<FlowShape, String> {
    val s = token.trim()
    val unwrapped = when {
        s.startsWith("root((") && s.endsWith("))") -> FlowShape.Circle to s.substring(6, s.length - 2)
        s.startsWith("root(") && s.endsWith(")") -> FlowShape.Stadium to s.substring(5, s.length - 1)
        s.startsWith("root[") && s.endsWith("]") -> FlowShape.Rect to s.substring(5, s.length - 1)
        s.startsWith("((") && s.endsWith("))") -> FlowShape.Circle to s.substring(2, s.length - 2)
        s.startsWith("{{") && s.endsWith("}}") -> FlowShape.Hexagon to s.substring(2, s.length - 2)
        s.startsWith("(") && s.endsWith(")") -> FlowShape.Round to s.substring(1, s.length - 1)
        s.startsWith("[") && s.endsWith("]") -> FlowShape.Rect to s.substring(1, s.length - 1)
        else -> FlowShape.Round to s
    }
    return unwrapped.first to cleanMermaidLabel(unwrapped.second)
}
