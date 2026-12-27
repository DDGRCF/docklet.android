package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.proto.v1.HistoryEntry
import dev.ddgrcf.sidekick.proto.v1.HistoryRelation
import dev.ddgrcf.sidekick.proto.v1.ListHistoryRequest
import dev.ddgrcf.sidekick.proto.v1.ListHistoryResponse
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** 每页独立提交，断线或取消时已经同步的历史仍可使用。 */
internal suspend fun syncHistoryPages(
    bridgeId: String,
    tool: String,
    cwd: String,
    fetch: suspend (ListHistoryRequest) -> ListHistoryResponse,
    commit: suspend (List<HistoryEntity>) -> Unit,
) {
    val visited = mutableSetOf<String>()
    var token = ""
    do {
        currentCoroutineContext().ensureActive()
        check(visited.add(token)) { "History cursor repeated" }
        val page = fetch(ListHistoryRequest(tool = tool, cwd = cwd, limit = 100, page_token = token))
        check(page.entries.size <= 200)
        token = page.next_page_token
        check(token.isEmpty() || page.entries.isNotEmpty()) { "History page did not advance" }
        currentCoroutineContext().ensureActive()
        commit(page.entries.mapNotNull { it.historyRow(bridgeId) })
    } while (token.isNotEmpty())
}

private fun HistoryEntry.historyRow(bridge: String): HistoryEntity? {
    val conv = conversation ?: return null
    val cid = conv.id.takeIf { it.isNotBlank() } ?: return null
    val kind = when (relation) {
        HistoryRelation.HISTORY_RELATION_SUBAGENT -> "subagent"
        HistoryRelation.HISTORY_RELATION_FORK -> "fork"
        else -> ""
    }
    return HistoryEntity(
        bridgeId = bridge,
        convId = cid,
        tool = tool,
        cwd = cwd,
        title = title.ifEmpty { null },
        preview = preview.ifEmpty { null },
        updatedMs = updated_unix_ms,
        liveSid = session_id.ifEmpty { null },
        parentId = parent_id.takeIf { kind.isNotEmpty() && it != cid }.orEmpty(),
        relation = kind,
        resumable = conv.resumable && kind != "subagent",
    )
}
