package dev.ddgrcf.docklet.data.projects

import kotlinx.serialization.Serializable

/**
 * 只记录用户实际移动的条目。指向同一层级的稳定邻居，邻居已被移走时才使用落点下标。
 * ordinal 用于回放本机先后发生的移动，同序号按成员键确定性排序，不用于判断跨设备写入胜负。
 */
@Serializable
internal data class ManualPosition(
    val scope: String,
    val anchor: String,
    val after: Boolean,
    val index: Int,
    val ordinal: Long,
)

internal fun Map<String, ManualPosition>.rekey(changes: Map<String, String>): Map<String, ManualPosition> {
    if (isEmpty() || changes.isEmpty()) return this
    return buildMap {
        for ((key, position) in this@rekey) {
            val id = changes[key] ?: key
            val anchor = changes[position.anchor] ?: position.anchor
            if (id != anchor && (id == key || id !in this@rekey)) {
                put(id, if (anchor == position.anchor) position else position.copy(anchor = anchor))
            }
        }
    }
}

/** 先移除再回放，未手动移动的行保留相对次序。尚未取得的对话不会因此凭空出现在列表。 */
internal fun ConversationOrder.applyPositions(): ConversationOrder {
    if (positions.isEmpty()) return this
    val replay = positions.entries.groupBy { it.value.scope }
    return copy(scopes = scopes.mapValues { (scope, keys) ->
        val moves = replay[scope] ?: return@mapValues keys
        val present = keys.toHashSet()
        val retained = keys.filterNot { positions[it]?.scope == scope }.toMutableList()
        for ((id, pos) in moves.sortedWith(compareBy({ it.value.ordinal }, { it.key }))) {
            if (id !in present) continue
            val anchor = retained.indexOf(pos.anchor)
            val index = if (anchor < 0) pos.index.coerceIn(0, retained.size) else if (pos.after) anchor + 1 else anchor
            retained.add(index, id)
        }
        retained
    })
}
