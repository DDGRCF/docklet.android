package dev.ddgrcf.docklet.data.metadata

import dev.ddgrcf.docklet.core.store.HistoryEntity
import dev.ddgrcf.docklet.core.store.SessionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart

internal fun titleKey(tool: String, convId: String?): MetadataKey? =
    convId?.let { member(tool, it) }?.takeIf { it.isConversationKey() }?.let { MetadataKey("title", it) }

/** 只在读模型叠加自定义名称，清空后立即显示最新的 Agent 标题。 */
internal class ConversationNames(private val names: Map<MetadataKey, String?>) {
    private fun lookup(tool: String, id: String?): String? =
        if (names.isEmpty()) null else titleKey(tool, id)?.let(names::get)

    fun apply(row: SessionEntity): SessionEntity =
        lookup(row.tool, row.convId)?.let { row.copy(title = it) } ?: row

    fun apply(row: HistoryEntity): HistoryEntity =
        lookup(row.tool, row.convId)?.let { row.copy(title = it) } ?: row
}

internal fun MetadataSync.names(): Flow<ConversationNames> = values
    // 首次展示只等待本机磁盘恢复，避免先显示原名再跳到自定义名。
    .onStart { ready.first { it } }
    .map { fields -> fields.filter { it.key.field == "title" && it.value != null } }
    .distinctUntilChanged()
    .map(::ConversationNames)
