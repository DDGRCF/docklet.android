package dev.ddgrcf.docklet.data

import dev.ddgrcf.docklet.core.store.MessageDao
import dev.ddgrcf.docklet.core.store.MessageSize
import dev.ddgrcf.docklet.core.store.MessageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.takeWhile

/** One observer owns one conversation. Keep a stable lower bound as new rows arrive. */
internal class TranscriptWindow(
    private val dao: MessageDao,
    val bridge: String,
    val conversation: String,
) {
    private val through = MutableStateFlow<Long?>(null)
    @Volatile private var start = 0L

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(): Flow<List<MessageEntity>> = through.flatMapLatest { request ->
        flow {
            var bound = request ?: Long.MAX_VALUE
            while (true) {
                val first = if (bound == 0L) 0L else {
                    val floor = pageFloor(dao.recentSizes(bridge, conversation, bound))
                    maxOf(floor, dao.windowStart(bridge, conversation, bound, 99))
                }
                start = first
                // 起点失效后从新尾部重新计算。真实空会话以 0 为起点，仍持续观察。
                emitAll(dao.observeWindow(bridge, conversation, first).takeWhile { first == 0L || it.isNotEmpty() })
                if (first == 0L) break
                bound = Long.MAX_VALUE
            }
        }
    }.flowOn(Dispatchers.IO)

    fun expandAll(): Boolean {
        if (through.value == 0L || start == 0L) return false
        through.value = 0L
        return start > 0L
    }

    suspend fun expandOlder(): Boolean {
        val before = start
        if (before <= 0L || through.value == 0L) return false
        val oldest = dao.minSeq(bridge, conversation) ?: return false
        if (through.value == 0L || start == 0L) return false
        if (oldest >= before) {
            expandAll()
            return false
        }
        through.value = before - 1
        return true
    }
}

// Keep at least the newest row, even when a single tool result exceeds the page budget.
internal fun pageFloor(rows: List<MessageSize>): Long {
    var remaining = 4L * 1024 * 1024
    for ((index, row) in rows.withIndex()) {
        if (index > 0 && (index >= 200 || row.bytes > remaining)) return rows[index - 1].seq
        remaining -= row.bytes
    }
    return 0L
}
