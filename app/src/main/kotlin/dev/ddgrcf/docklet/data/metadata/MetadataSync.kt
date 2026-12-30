package dev.ddgrcf.docklet.data.metadata

import android.content.Context
import android.content.SharedPreferences
import dev.ddgrcf.docklet.proto.v1.MetadataSyncRequest
import dev.ddgrcf.docklet.proto.v1.MetadataSyncResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 每个工作站一份队列。读写磁盘和网络操作都在会话状态锁之外。 */
internal class MetadataSync(private val prefs: SharedPreferences, bridgeId: String) {
    private val key = storageKey(bridgeId)
    private val lock = Any()
    private var queue = MetadataQueue()
    private var startup = MetadataEdit()
    private var closed = false
    private var worker: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var version = 0L
    private val saved = MutableStateFlow(0L)
    private var saving = false
    private val loaded = MutableStateFlow(false)
    val ready = loaded.asStateFlow()
    private val visible = MutableStateFlow<Map<MetadataKey, String?>>(emptyMap())
    val values = visible.asStateFlow()

    init {
        disk.launch {
            val restored = prefs.getString(key, null)?.let {
                runCatching { json.decodeFromString<MetadataQueue>(it) }.getOrNull()
            } ?: MetadataQueue()
            synchronized(lock) {
                if (closed) return@launch
                // 冷启动期间已有的编辑叠加到磁盘版本上，保留原先未确认的批次。
                val changes = startup.resolve(restored.rows.keys)
                startup = MetadataEdit()
                queue = if (changes.isEmpty()) restored else restored.edit(changes)
                visible.value = queue.rows.mapValues { it.value.content }
                loaded.value = true
                if (queue !== restored) persist()
            }
        }
    }

    fun edit(changes: Map<MetadataKey, String?>) = edit(MetadataEdit(changes))

    fun edit(update: MetadataEdit) {
        if (update.changes.isEmpty()) return
        synchronized(lock) {
            if (closed) return
            if (!loaded.value) {
                startup += update
                visible.value = startup.resolve(emptySet())
                return
            }
            val changes = update.resolve(queue.rows.keys)
            val next = queue.edit(changes)
            if (next === queue) return
            queue = next
            visible.value = visible.value + changes
            persist()
            wake.trySend(Unit)
        }
    }

    // 同一工作站至多一个写入任务，磁盘变慢时只再写最新的完整快照。
    private fun persist() {
        version++
        if (saving) return
        saving = true
        disk.launch {
            var retry = 1_000L
            while (true) {
                val (target, snapshot) = synchronized(lock) {
                    if (closed) return@launch
                    version to queue
                }
                val encoded = json.encodeToString(snapshot)
                if (!prefs.edit().putString(key, encoded).commit()) {
                    delay(retry)
                    retry = (retry * 2).coerceAtMost(30_000)
                    continue
                }
                saved.value = target
                synchronized(lock) {
                    if (version == target) {
                        saving = false
                        return@launch
                    }
                }
            }
        }
    }

    /** 由在线生命周期持有。重复进入时等待现有请求结束，不并发上传同一批。 */
    suspend fun run(send: suspend (MetadataSyncRequest) -> MetadataSyncResponse) = coroutineScope {
        val mine = currentCoroutineContext().job
        while (true) {
            val previous = synchronized(lock) {
                if (closed) return@coroutineScope
                worker.also { if (it == null) worker = mine }
            } ?: break
            previous.join()
        }
        try {
            loaded.first { it }
            var retry = 1_000L
            while (true) {
                currentCoroutineContext().ensureActive()
                wake.tryReceive()
                val (target, batch) = synchronized(lock) {
                    val staged = queue.stage()
                    if (staged !== queue) {
                        queue = staged
                        persist()
                    }
                    version to queue
                }
                // 先持久化操作编号。即使发送后进程退出，重启仍能精确重试。
                saved.first { it >= target }
                try {
                    val reply = send(batch.request())
                    currentCoroutineContext().ensureActive()
                    val again = synchronized(lock) {
                        if (closed) return@coroutineScope
                        val next = queue.accept(reply)
                        if (next !== queue) {
                            queue = next
                            visible.value = next.rows.mapValues { it.value.content }
                            persist()
                        }
                        reply.has_more || queue.rows.values.any { it.operation.isNotEmpty() }
                    }
                    retry = 1_000L
                    if (!again) withTimeoutOrNull(30_000) { wake.receive() }
                } catch (_: Exception) {
                    currentCoroutineContext().ensureActive()
                    delay(retry)
                    retry = (retry * 2).coerceAtMost(30_000)
                }
            }
        } finally {
            synchronized(lock) { worker = null }
        }
    }

    private fun close() {
        val current = synchronized(lock) {
            closed = true
            queue = MetadataQueue()
            startup = MetadataEdit()
            visible.value = emptyMap()
            loaded.value = false
            worker
        }
        current?.cancel()
    }

    companion object {
        private val json = Json { allowStructuredMapKeys = true }
        private val disk = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
        private val instances = mutableMapOf<String, MetadataSync>()
        private fun storageKey(bridgeId: String) = "metadata:$bridgeId"
        private fun preferences(context: Context) =
            context.applicationContext.getSharedPreferences("docklet_metadata", Context.MODE_PRIVATE)

        @Synchronized
        fun forBridge(context: Context, bridgeId: String): MetadataSync =
            instances.getOrPut(bridgeId) { MetadataSync(preferences(context), bridgeId) }

        @Synchronized
        fun clear(bridgeId: String, context: Context) {
            instances.remove(bridgeId)?.close()
            disk.launch { preferences(context).edit().remove(storageKey(bridgeId)).commit() }
        }
    }
}
