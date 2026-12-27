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

/** 唯一可安装的权重由发布版本指定。旧文件只能被清理，不能作为输入打开。 */
internal class DecisionFiles(directory: File, val release: DecisionRelease) {
    val model = File(directory, release.filename)
    val partial = File(directory, "${release.filename}.part")
    val importing = File(directory, "${release.filename}.import")
    val enabled = File(directory, "${release.filename}.enabled")
    val installed get() = model.length() == release.bytes

    suspend fun verify(file: File, expected: String = release.sha256): Boolean {
        if (file.length() != release.bytes) return false
        currentCoroutineContext().ensureActive()
        return DecisionGraph.digest(file.readBytes()) == expected
    }
}

internal enum class DecisionBackend { AUTO, CPU, GPU }

/** 自动模式只重试一次。显式 GPU 失败和调用方取消都不能转到 CPU。 */
internal suspend fun <T> DecisionBackend.runWithBackend(
    gpuUnavailable: Boolean,
    onFallback: () -> Unit,
    attempt: suspend (DecisionBackend) -> T,
): T {
    if (this != DecisionBackend.AUTO) return attempt(this)
    if (!gpuUnavailable) {
        try {
            return attempt(DecisionBackend.GPU)
        } catch (e: CancellationException) {
            throw e
        } catch (_: LinkageError) {
            onFallback()
        } catch (_: Exception) {
            onFallback()
        }
        currentCoroutineContext().ensureActive()
    }
    return attempt(DecisionBackend.CPU)
}

internal data class DecisionState(
    val ready: Boolean = false,
    val installed: Boolean = false,
    val hasFiles: Boolean = false,
    val enabled: Boolean = false,
    val backend: DecisionBackend = DecisionBackend.AUTO,
    val active: DecisionBackend? = null,
    val gpuUnavailable: Boolean = false,
    val busy: Boolean = false,
    val failed: Boolean = false,
    val partial: Long = 0,
    val elapsedMs: Double? = null,
) {
    val loaded get() = active != null
}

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
    private val prefs by lazy { app.getSharedPreferences("decision", Context.MODE_PRIVATE) }
    private val gpuProbe by lazy { File(directory, "${decisionRelease.sha256}.probe") }
    private var engine: Engine? = null
    private var verified = false
    private var idle: Job? = null

    init { scope.launch { refresh() } }

    private fun managedFiles() = directory.listFiles().orEmpty().filter {
        it.isFile && (it.name == "enabled" || it.extension in listOf("graph", "litertlm", "gguf", "part", "import", "enabled"))
    }

    suspend fun refresh() = mutex.withLock {
        val current = files
        val installed = current.installed
        if (!state.value.ready) {
            val key = prefs.getString("backend", null)
            val selected = DecisionBackend.entries.firstOrNull { it.name == key } ?: DecisionBackend.AUTO
            // GPU 驱动若在初始化期间终止进程，下次启动避免重复崩溃。
            val interrupted = gpuProbe.exists()
            if (interrupted && selected == DecisionBackend.GPU) current.enabled.delete()
            mutable.update { it.copy(backend = selected, gpuUnavailable = interrupted,
                failed = interrupted && selected == DecisionBackend.GPU) }
        }
        mutable.update { it.copy(ready = true, installed = installed, enabled = installed && current.enabled.exists(),
            partial = current.partial.length(), hasFiles = managedFiles().isNotEmpty()) }
    }

    /** 新版校验成功后才清理旧权重和下载断点，不沿用旧模型的启用标记。 */
    internal suspend fun install(source: File): Boolean = mutex.withLock {
        val current = files
        check(source == current.partial || source == current.importing)
        if (!prepare(source)) return@withLock false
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

    fun selectBackend(backend: DecisionBackend) = launchChange {
        release()
        gpuProbe.delete()
        prefs.edit().putString("backend", backend.name).apply()
        mutable.update { it.copy(backend = backend, failed = false, gpuUnavailable = false, elapsedMs = null) }
    }

    fun unload() = launchChange { release() }

    fun delete() = launchChange {
        release()
        verified = false
        files.enabled.let { check(!it.exists() || it.delete()) }
        mutable.update { it.copy(enabled = false) }
        for (file in managedFiles()) check(!file.exists() || file.delete())
        gpuProbe.delete()
        mutable.value = DecisionState(ready = true, backend = state.value.backend)
    }

    private fun release() {
        idle?.cancel()
        val current = engine
        engine = null
        mutable.update { it.copy(active = null) }
        current?.close()
    }

    private suspend fun prepare(file: File): Boolean {
        if (files.verify(file, DecisionGraph.SHA256)) return true
        return DecisionGraph.prepare(file) { app.assets.open("social.graph") }
    }

    private fun load(backend: DecisionBackend) {
        if (engine != null) {
            check(state.value.active == backend)
            return
        }
        val runtime = Engine(EngineConfig(
            modelPath = files.model.absolutePath,
            backend = when (backend) {
                DecisionBackend.GPU -> Backend.GPU()
                DecisionBackend.CPU -> Backend.CPU()
                DecisionBackend.AUTO -> error("必须先选择推理后端")
            },
            maxNumTokens = 1024,
            cacheDir = app.cacheDir.absolutePath,
        ))
        val gpu = backend == DecisionBackend.GPU
        if (gpu) gpuProbe.createNewFile()
        try {
            runtime.initialize()
            engine = runtime
            mutable.update { it.copy(active = backend, failed = false, gpuUnavailable = it.gpuUnavailable && !gpu) }
        } finally {
            if (gpu) gpuProbe.delete()
        }
    }

    private suspend fun infer(input: DecisionInput): DecisionChoice {
        val start = SystemClock.elapsedRealtimeNanos()
        val prompt = DecisionPrompt.render(input)
        val config = SessionConfig(samplerConfig = SamplerConfig(
            topK = 1, topP = 1.0, temperature = 1.0, seed = 42,
        ))
        val choice = checkNotNull(engine).createSession(config).use { session ->
            currentCoroutineContext().ensureActive()
            DecisionPrompt.decode(input, session.generateContent(listOf(InputData.Text(prompt))))
        }
        currentCoroutineContext().ensureActive()
        val ms = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
        mutable.update { it.copy(elapsedMs = ms) }
        return choice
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
                    if (input != null && !input.valid()) return@withLock null
                    if (!verified) {
                        check(prepare(files.model))
                        verified = true
                    }
                    current.backend.runWithBackend(current.gpuUnavailable, onFallback = {
                        release()
                        mutable.update { it.copy(gpuUnavailable = true, elapsedMs = null) }
                    }) { backend ->
                        ensureActive()
                        load(backend)
                        ensureActive()
                        input?.let { infer(it) }
                    }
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
        mutable.update { it.copy(failed = true, enabled = false, elapsedMs = null) }
        return null
    }
}
