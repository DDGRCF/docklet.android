package dev.ddgrcf.sidekick.decision

import android.content.Context
import com.google.ai.edge.litertlm.*
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.security.MessageDigest

/** 唯一可安装的权重由发布版本指定。旧文件只能被清理，不能作为输入打开。 */
internal class DecisionFiles(directory: File, val release: DecisionRelease) {
    val model = File(directory, release.filename)
    val partial = File(directory, "${release.filename}.part")
    val importing = File(directory, "${release.filename}.import")
    val enabled = File(directory, "${release.filename}.enabled")
    val installed get() = model.length() == release.bytes

    suspend fun verify(file: File): Boolean {
        if (file.length() != release.bytes) return false
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(256 * 1024)
        file.inputStream().use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == release.sha256
    }
}

internal data class DecisionState(
    val ready: Boolean = false,
    val installed: Boolean = false,
    val hasFiles: Boolean = false,
    val enabled: Boolean = false,
    val loaded: Boolean = false,
    val busy: Boolean = false,
    val failed: Boolean = false,
    val partial: Long = 0,
    val elapsedMs: Double? = null,
)

/** 进程内只持有一个上下文。加载、推理和卸载在同一把锁内完成，不在 UI 线程等待。 */
@OptIn(ExperimentalApi::class)
internal class DecisionModel private constructor(private val app: Context) {
    companion object {
        @Volatile private var instance: DecisionModel? = null
        fun get(context: Context): DecisionModel = instance ?: synchronized(this) {
            instance ?: DecisionModel(context.applicationContext).also { instance = it }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(DecisionState())
    val state = mutable.asStateFlow()
    private val directory by lazy { File(app.noBackupFilesDir, "decision").apply { mkdirs() } }
    internal val files by lazy { DecisionFiles(directory, decisionRelease) }
    private var engine: Engine? = null
    private var verified = false
    private var idle: Job? = null

    init { scope.launch { refresh() } }

    private fun managedFiles() = directory.listFiles().orEmpty().filter {
        it.isFile && (it.name == "enabled" || it.extension in listOf("litertlm", "gguf", "part", "import", "enabled"))
    }

    suspend fun refresh() = mutex.withLock {
        val current = files
        val installed = current.installed
        mutable.update { it.copy(ready = true, installed = installed, enabled = installed && current.enabled.exists(),
            partial = current.partial.length(), hasFiles = managedFiles().isNotEmpty()) }
    }

    /** 新版校验成功后才清理旧权重和下载断点，不沿用旧模型的启用标记。 */
    internal suspend fun install(source: File): Boolean = mutex.withLock {
        val current = files
        check(source == current.partial || source == current.importing)
        if (!current.verify(source)) return@withLock false
        currentCoroutineContext().ensureActive()
        check(source.renameTo(current.model))
        verified = true
        managedFiles().filter { it != current.model && it != current.enabled }.forEach { it.delete() }
        mutable.update { it.copy(failed = false) }
        true
    }

    private fun launchChange(block: () -> Unit) {
        scope.launch {
            mutex.withLock {
                try {
                    block()
                } catch (_: Exception) {
                    mutable.update { it.copy(failed = true) }
                }
            }
        }
    }

    fun enable(value: Boolean) = launchChange {
        val enabledFile = files.enabled
        if (value) {
            if (!state.value.installed) return@launchChange
            check(enabledFile.exists() || enabledFile.createNewFile())
        } else {
            check(!enabledFile.exists() || enabledFile.delete())
            release()
        }
        mutable.update { it.copy(enabled = value, failed = false) }
    }

    fun unload() = launchChange { release() }

    fun delete() = launchChange {
        release()
        verified = false
        files.enabled.let { check(!it.exists() || it.delete()) }
        mutable.update { it.copy(enabled = false) }
        for (file in managedFiles()) check(!file.exists() || file.delete())
        mutable.value = DecisionState(ready = true)
    }

    private fun release() {
        idle?.cancel()
        val current = engine
        engine = null
        mutable.update { it.copy(loaded = false) }
        current?.close()
    }

    private suspend fun load(files: DecisionFiles) {
        if (engine != null) return
        if (!verified) {
            check(files.verify(files.model))
            verified = true
        }
        currentCoroutineContext().ensureActive()
        val runtime = Engine(EngineConfig(
            modelPath = files.model.absolutePath,
            backend = Backend.CPU(),
            maxNumTokens = 1024,
            cacheDir = app.cacheDir.absolutePath,
        ))
        runtime.initialize()
        engine = runtime
        mutable.update { it.copy(loaded = true) }
    }

    fun benchmark() {
        val probe = DecisionInput("direct", DecisionMember("codex", "cat", "curious", "idle"), emptyList(),
            listOf(DecisionTurn("user", "user", "今天终于搞定啦！")))
        scope.launch { runDecision(probe, benchmark = true) }
    }

    suspend fun warmUp() { runDecision(null) }

    suspend fun evaluate(input: DecisionInput): DecisionChoice? = runDecision(input)

    private suspend fun runDecision(input: DecisionInput?, benchmark: Boolean = false): DecisionChoice? =
        withContext(Dispatchers.Default) {
            mutex.withLock {
                val current = state.value
                if (!current.installed || (!benchmark && !current.enabled)) return@withLock null
                idle?.cancel()
                mutable.update { it.copy(busy = true) }
                try {
                    load(files)
                    ensureActive()
                    if (input == null) return@withLock null
                    val start = SystemClock.elapsedRealtimeNanos()
                    if (!input.valid()) return@withLock null
                    val prompt = DecisionPrompt.render(input)
                    val config = SessionConfig(samplerConfig = SamplerConfig(
                        topK = 1, topP = 1.0, temperature = 1.0, seed = 42,
                    ))
                    val choice = checkNotNull(engine).createSession(config).use { session ->
                        ensureActive()
                        DecisionPrompt.decode(input, session.generateContent(listOf(InputData.Text(prompt))))
                    }
                    ensureActive()
                    val ms = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
                    mutable.update { it.copy(elapsedMs = ms) }
                    choice
                } catch (e: CancellationException) {
                    throw e
                } catch (_: LinkageError) {
                    fail()
                } catch (_: Exception) {
                    fail()
                } finally {
                    mutable.update { it.copy(busy = false) }
                    if (engine != null) idle = scope.launch {
                        delay(60_000)
                        mutex.withLock { release() }
                    }
                }
            }
        }

    private fun fail(): DecisionChoice? {
        release()
        files.enabled.delete()
        mutable.update { it.copy(failed = true, enabled = false) }
        return null
    }
}
