package dev.ddgrcf.docklet.data.metadata

import dev.ddgrcf.docklet.proto.v1.MetadataItem
import dev.ddgrcf.docklet.proto.v1.MetadataSyncRequest
import dev.ddgrcf.docklet.proto.v1.MetadataSyncResponse
import java.util.UUID
import kotlinx.serialization.Serializable

/** 工作站由队列实例隔离。空值是删除记录，不能与缺少这个键混用。 */
@Serializable
internal data class MetadataKey(val field: String, val id: String) {
    init {
        require(field.validField() && id.validField())
    }
}

@Serializable
internal data class MetadataRow(
    val content: String?,
    val revision: Long,
    val operation: String = "",
) {
    init {
        require(content == null || content.validField())
        require(revision >= 0 && operation.length <= 64 && operation.all { it.code in 33..126 })
    }

    fun mutation(key: MetadataKey) = MetadataItem(
        field_ = key.field, entity_id = key.id, content = content.orEmpty(), deleted = content == null,
        revision = revision, operation_id = operation,
    )
}

private fun MetadataItem.key() = MetadataKey(field_, entity_id)
private fun MetadataItem.confirmed() = MetadataRow(if (deleted) null else content, revision)

/**
 * rows 存当前可见值。operation 非空时，revision 是本次编辑依据的已确认版本。
 * flight 单独保存已经发出的内容。回执丢失时必须原样重送，不能用新的编辑替换旧操作。
 */
@Serializable
internal data class MetadataQueue(
    val cursor: Long = 0,
    val rows: Map<MetadataKey, MetadataRow> = emptyMap(),
    val flight: Map<MetadataKey, MetadataRow> = emptyMap(),
) {
    fun edit(changes: Map<MetadataKey, String?>): MetadataQueue {
        val next = rows.toMutableMap()
        for ((key, content) in changes) {
            val old = next[key]
            if (old != null && old.content == content) continue
            next.remove(key)
            next[key] = MetadataRow(content, old?.revision ?: 0, UUID.randomUUID().toString())
        }
        return if (next == rows) this else copy(rows = next)
    }

    fun stage(): MetadataQueue {
        if (flight.isNotEmpty()) return this
        val pending = rows.asSequence().filter { it.value.operation.isNotEmpty() }
            .take(64).associate { it.key to it.value }
        return if (pending.isEmpty()) this else copy(flight = pending)
    }

    fun request() = MetadataSyncRequest(
        after_revision = cursor,
        mutations = flight.map { (key, row) -> row.mutation(key) },
    )

    fun accept(reply: MetadataSyncResponse): MetadataQueue {
        require(reply.next_revision >= 0 && (!reply.has_more || reply.next_revision != cursor))
        require(reply.results.size == flight.size)
        if (flight.isEmpty() && reply.changes.isEmpty() && cursor == reply.next_revision) return this
        val next = rows.toMutableMap()
        // 工作站存储重建后从新游标重放。保留离线显示内容，不能带旧版本拒绝新数据。
        if (reply.next_revision < cursor) {
            next.replaceAll { _, row ->
                if (row.operation.isEmpty()) row.copy(revision = 0) else row
            }
        }
        flight.entries.forEachIndexed { index, (key, sent) ->
            val result = reply.results[index]
            require(result.key() == key && result.revision >= 0)
            val latest = next.getValue(key)
            // 只有自己的写入回执能给排队中的下一次编辑推进版本。冲突时盲目推进
            // 会让基于旧版本的第二次编辑直接覆盖另一台设备已获确认的修改。
            next[key] = when {
                latest.operation == sent.operation -> result.confirmed()
                result.operation_id == sent.operation -> latest.copy(revision = result.revision)
                else -> latest
            }
        }
        for (change in reply.changes) {
            val key = change.key()
            val current = next[key]
            // 未发送项仍以编辑时的版本竞争，不能因拉到了远端更新就跳过冲突检查。
            if (current == null || (current.operation.isEmpty() && change.revision > current.revision)) {
                next[key] = change.confirmed()
            }
        }
        return MetadataQueue(reply.next_revision, next)
    }
}
