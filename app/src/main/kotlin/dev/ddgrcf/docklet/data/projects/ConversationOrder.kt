// 2026-12-23 会话与工程共用顶层排序，工程成员独立排序。
package dev.ddgrcf.docklet.data.projects

import dev.ddgrcf.docklet.core.store.SessionEntity
import kotlinx.serialization.Serializable

private const val MAX_INACTIVE_SESSIONS = 256

/** 空作用域是会话页，其余作用域使用不随工程名改变的 ID。 */
@Serializable
internal data class ConversationOrder(
    val scopes: Map<String, List<String>> = emptyMap(),
    val positions: Map<String, ManualPosition> = emptyMap(),
) {
    /** 先移除源再找相邻项，下移不会因为旧下标多跳一行。 */
    fun move(scope: String, visible: List<String>, source: String, anchor: String, after: Boolean): ConversationOrder {
        if (source == anchor || anchor !in visible) return this
        val sequence = visible.distinct().filterNot { it == source }.toMutableList()
        sequence.add(sequence.indexOf(anchor) + if (after) 1 else 0, source)
        val present = sequence.toSet()
        val saved = scopes[scope].orEmpty().filterNot { it in present }
        val next = sequence + saved
        if (next == scopes[scope]) return this
        val ordinal = (positions.values.maxOfOrNull { it.ordinal } ?: 0L) + 1
        val position = ManualPosition(scope, anchor, after, sequence.indexOf(source), ordinal)
        return copy(scopes = scopes + (scope to next), positions = positions + (source to position))
    }

    /** 暂时离线的会话保留次序，运行实例取得对话 ID 后随之迁移。 */
    fun bind(bindings: MemberBindings): ConversationOrder {
        if (scopes.isEmpty() && positions.isEmpty()) return this
        val changes = bindings.keys
        return copy(
            scopes = scopes.mapValues { (_, keys) -> keys.map { changes[it] ?: it }.distinct() },
            positions = positions.rekey(changes),
        )
    }

    /** 分组占据原目标的位置，解散后剩余成员接替工程的位置。 */
    fun replace(key: String, replacement: String): ConversationOrder {
        val order = scopes[""] ?: return this
        if (key !in order || key == replacement) return this
        return copy(
            scopes = scopes + ("" to order.filterNot { it == replacement }.map { if (it == key) replacement else it }),
            positions = (positions - replacement).rekey(mapOf(key to replacement)),
        )
    }

    /** 本机和其他设备创建工程都沿用成员原来的位置，不能先移走成员再找落点。 */
    fun regroupRoot(folders: Set<String>, ownerOf: (String) -> String?): List<String> {
        val root = scopes[""].orEmpty()
        val existing = root.toHashSet()
        // 从菜单建组时就地替换原行。移出成员跟在原工程后，显式拖放的落点优先。
        return buildList {
            for (key in root) {
                if (key.startsWith("folder:")) {
                    if (key in folders) add(key)
                    for (member in scopes[key.removePrefix("folder:")].orEmpty()) {
                        if (ownerOf(member) == null && member !in existing) add(member)
                    }
                } else {
                    val owner = ownerOf(key)
                    if (owner == null) add(key)
                    else if ("folder:$owner" !in existing) add("folder:$owner")
                }
            }
        }.distinct()
    }

    /** 只从完整会话列表吸收新成员。已知成员的顺序不再依赖活动时间、搜索或展开状态。 */
    fun reconcile(blocks: List<ProjectBlock>, owners: Map<String, ConversationProject>): ConversationOrder {
        val folders = mutableSetOf<String>()
        val next = mutableMapOf<String, List<String>>()
        val visible = mutableListOf<String>()
        for (block in blocks) {
            val folder = block.folder
            if (folder == null) {
                block.rows.mapTo(visible) { it.memberKey() }
            } else {
                folders += block.orderKey()
                visible += block.orderKey()
                val kept = scopes[folder.id].orEmpty().filter { it in folder.members }
                next[folder.id] = kept.withNewFirst(block.rows.map { it.memberKey() })
            }
        }

        val kept = regroupRoot(folders) { owners[it]?.id }
        // 断线时保留原位，也避免长期运行的工作站无限累积已关闭的实例。
        val active = visible.toHashSet()
        var inactive = 0
        next[""] = kept.filter { it in active || ++inactive <= MAX_INACTIVE_SESSIONS }.withNewFirst(visible)
        val keptPositions = positions.filter { (key, p) ->
            if (key.startsWith("folder:")) key in folders && p.scope.isEmpty()
            else owners[key]?.id.orEmpty() == p.scope
        }
        // 远端位置可能先于会话列表到达。仅在源或锚点首次出现时重排。
        val needsOrder = keptPositions.isNotEmpty() && next.any { (scope, current) ->
            val previous = scopes[scope].orEmpty()
            if (previous == current) return@any false
            val known = previous.toHashSet()
            val added = current.filterNotTo(mutableSetOf()) { it in known }
            added.isNotEmpty() && keptPositions.any { (key, p) ->
                p.scope == scope && (key in added || p.anchor in added)
            }
        }
        val result = ConversationOrder(next, keptPositions)
        return if (needsOrder) result.applyPositions() else result
    }

    private fun List<String>.withNewFirst(visible: List<String>): List<String> {
        val known = toHashSet()
        return visible.filter { known.add(it) } + this
    }

    /** 置顶只改变显示分区，取消置顶后回到原位置。 */
    fun <T> sorted(scope: String, rows: List<T>, pinned: (T) -> Boolean, key: (T) -> String): List<T> {
        val ranks = scopes[scope].orEmpty().withIndex().associate { it.value to it.index }
        return rows.sortedWith(compareByDescending<T> { pinned(it) }.thenBy { ranks[key(it)] ?: Int.MAX_VALUE })
    }
}

/** 用真实成员或工程标识落位，避免把屏幕坐标保存为序号。 */
internal data class InsertAt(val scope: String, val anchor: String, val after: Boolean)

/** 每个顶层单元单独排序，工程成员顺序不影响工程位置。 */
internal fun orderedBlocks(blocks: List<ProjectBlock>, order: ConversationOrder,
    pinned: (SessionEntity) -> Boolean): List<ProjectBlock> {
    val units = blocks.flatMap { block ->
        val folder = block.folder
        if (folder == null) block.rows.map { ProjectBlock(null, listOf(it)) }
        else listOf(block.copy(rows = order.sorted(folder.id, block.rows, pinned) { it.memberKey() }))
    }
    return order.sorted("", units, { it.folder == null && pinned(it.rows.first()) }) { it.orderKey() }
}

/** 工程采用独立前缀，避免与成员键重合。 */
internal fun ProjectBlock.orderKey() = folder?.let { "folder:${it.id}" } ?: rows.single().memberKey()
