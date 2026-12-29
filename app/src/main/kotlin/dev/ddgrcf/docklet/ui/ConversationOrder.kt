// 2026-12-23 会话与工程共用顶层排序，工程成员独立排序。
package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.core.store.SessionEntity
import kotlinx.serialization.Serializable

private const val MAX_INACTIVE_SESSIONS = 256

/** 空作用域是会话页，其余作用域使用不随工程名改变的 ID。 */
@Serializable
internal data class ConversationOrder(val scopes: Map<String, List<String>> = emptyMap()) {
    /** 先移除源再找相邻项，下移不会因为旧下标多跳一行。 */
    fun move(scope: String, visible: List<String>, source: String, anchor: String, after: Boolean): ConversationOrder {
        if (source == anchor || anchor !in visible) return this
        val sequence = visible.distinct().filterNot { it == source }.toMutableList()
        sequence.add(sequence.indexOf(anchor) + if (after) 1 else 0, source)
        val present = sequence.toSet()
        val saved = scopes[scope].orEmpty().filterNot { it in present }
        return copy(scopes = scopes + (scope to (sequence + saved)))
    }

    /** 暂时离线的会话保留次序，运行实例取得对话 ID 后随之迁移。 */
    fun bind(rows: List<SessionEntity>): ConversationOrder {
        if (scopes.isEmpty()) return this
        val changes = rows.associate { it.temporaryMemberKey() to it.memberKey() }
        return copy(scopes = scopes.mapValues { (_, keys) -> keys.map { changes[it] ?: it }.distinct() })
    }

    /** 分组占据原目标的位置，解散后剩余成员接替工程的位置。 */
    fun replace(key: String, replacement: String): ConversationOrder {
        val order = scopes[""] ?: return this
        if (key !in order || key == replacement) return this
        return copy(scopes = scopes + ("" to order.filterNot { it == replacement }.map { if (it == key) replacement else it }))
    }

    /** 只从完整会话列表吸收新成员。已知成员的顺序不再依赖活动时间、搜索或展开状态。 */
    fun reconcile(blocks: List<ProjectBlock>, owners: Map<String, ConversationProject>): ConversationOrder {
        val root = scopes[""].orEmpty()
        val existing = root.toHashSet()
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

        // 从菜单建组时就地替换原行。移出成员跟在原工程后，显式拖放的落点优先。
        val kept = buildList {
            for (key in root) {
                if (key.startsWith("folder:")) {
                    if (key in folders) add(key)
                    for (member in scopes[key.removePrefix("folder:")].orEmpty()) {
                        if (member !in owners && member !in existing) add(member)
                    }
                } else {
                    val owner = owners[key]
                    if (owner == null) add(key)
                    else if ("folder:${owner.id}" !in existing) add("folder:${owner.id}")
                }
            }
        }.distinct()
        // 断线时保留原位，也避免长期运行的工作站无限累积已关闭的实例。
        val active = visible.toHashSet()
        var inactive = 0
        next[""] = kept.filter { it in active || ++inactive <= MAX_INACTIVE_SESSIONS }.withNewFirst(visible)
        return ConversationOrder(next)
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

/** 拖动中的工程使用现有的封面和成员，不创建虚拟会话。 */
internal data class DraggedRow(val session: SessionEntity?, val block: ProjectBlock? = null) {
    val sid = session?.sid ?: "folder:${requireNotNull(block?.folder).id}"
    val key = session?.memberKey() ?: sid
}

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

/** 显示和返回定位共用同一组分段，连续的独立会话只显示一次「未分组」。 */
internal data class SessionSection(val block: ProjectBlock, val header: Boolean, val open: Boolean)

internal fun sessionSections(blocks: List<ProjectBlock>, expanded: Set<String>): List<SessionSection> {
    val grouped = blocks.any { it.folder != null }
    return blocks.mapIndexed { index, block ->
        val folder = block.folder
        val header = folder != null || grouped && (index == 0 || blocks[index - 1].folder != null)
        SessionSection(block, header, folder == null || (block.rows.isNotEmpty() && folder.id in expanded))
    }
}

internal fun List<SessionSection>.locateSession(member: String): Pair<Int, SessionEntity>? {
    var index = 0
    for (section in this) {
        if (section.header) index++
        if (!section.open) continue
        for (row in section.block.rows) {
            if (row.memberKey() == member || row.temporaryMemberKey() == member) return index to row
            index++
        }
    }
    return null
}
