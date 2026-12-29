package dev.ddgrcf.docklet.decision

import android.content.Context
import dev.ddgrcf.docklet.BuildConfig
import com.google.ai.edge.litertlm.*
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.security.MessageDigest

/** 唯一可安装的权重由发布版本指定。旧文件只能被清理，不能作为输入打开。 */
internal class DecisionFiles(private val directory: File, val release: DecisionRelease) {
    val model = File(directory, release.filename)
    val partial = File(directory, "${release.filename}.part")
    val importing = File(directory, "${release.filename}.import")
    val enabled = File(directory, "${release.filename}.enabled")
    val probe = File(directory, "${release.sha256}.probe")
    val installed get() = model.length() == release.bytes

    fun managedFiles() = directory.listFiles().orEmpty().filter {
        it.isFile && (it.name == "enabled" ||
            it.extension in listOf("graph", "litertlm", "gguf", "part", "import", "enabled", "probe"))
    }

    fun discardOtherVersions(cache: File) {
        val stale = managedFiles() - setOf(model, partial, importing, enabled, probe)
        if (stale.isEmpty()) return
        if (cache.exists()) cache.deleteRecursively()
        stale.forEach { it.delete() }
    }

    suspend fun verify(file: File): Boolean {
        if (file.length() != release.bytes) return false
        currentCoroutineContext().ensureActive()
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
    val loadMs: Double? = null,
    val pauseLowBattery: Boolean = true,
    val idleUnloadSec: Int = DEFAULT_IDLE_UNLOAD_SEC,
    val powerPaused: Boolean = false,
) {
    val loaded get() = active != null
    val automatic get() = enabled && !powerPaused

    fun canRun(benchmark: Boolean, warmUp: Boolean) =
        installed && (benchmark || (automatic && (!warmUp || idleUnloadSec > 0)))
}

internal const val LITERT_SPLIT = "config.litert"

/** 进程内只持有一个上下文。加载、推理和卸载在同一把锁内完成，不在 UI 线程等待。 */
@OptIn(ExperimentalApi::class)
internal class DecisionModel private constructor(private val app: Context) {
    companion object {
        @Volatile private var instance: DecisionModel? = null

        // 内存回调不应触发尚未使用的模型初始化。
        fun trimMemory() {
            instance?.unload()
        }

        fun get(context: Context): DecisionModel = instance ?: synchronized(this) {
            instance ?: DecisionModel(context.applicationContext).also { instance = it }
        }
    }

    val engineAvailable = !BuildConfig.OFFICIAL || BuildConfig.DEBUG ||
        app.applicationInfo.splitNames?.contains(LITERT_SPLIT) == true
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(DecisionState())
    val state = mutable.asStateFlow()
    private val directory by lazy { File(app.noBackupFilesDir, "decision").apply { mkdirs() } }
    internal val files by lazy { DecisionFiles(directory, decisionRelease) }
    private val prefs by lazy { app.getSharedPreferences("decision", Context.MODE_PRIVATE) }
    private val cache by lazy { File(app.cacheDir, "decision") }
    private val gpuProbe get() = files.probe
    private var prompt: DecisionPrompt? = null
    private var engine: Engine? = null
    private var verified = false
    private var idle: Job? = null
    private val requests = DecisionRequests()
    private val power = DecisionPowerMonitor(app) { paused ->
        val previous = mutable.getAndUpdate {
            it.copy(powerPaused = it.enabled && it.pauseLowBattery && paused)
        }
        if (paused && previous.automatic && previous.pauseLowBattery) {
            requests.cancel(automaticOnly = true)
            launchChange { if (state.value.powerPaused) release() }
        }
    }

    init { scope.launch { refresh() } }

    suspend fun refresh() = mutex.withLock {
        val current = files
        val installed = current.installed
        if (!state.value.ready) {
            current.discardOtherVersions(cache)
            val key = prefs.getString("backend", null)
            val selected = DecisionBackend.entries.firstOrNull { it.name == key } ?: DecisionBackend.AUTO
            // GPU 驱动若在初始化期间终止进程，下次启动避免重复崩溃。
            val interrupted = gpuProbe.exists()
            if (interrupted && selected == DecisionBackend.GPU) current.enabled.delete()
            mutable.update { it.copy(backend = selected, gpuUnavailable = interrupted,
                failed = interrupted && selected == DecisionBackend.GPU,
                pauseLowBattery = prefs.getBoolean("pauseLowBattery", true),
                idleUnloadSec = idleUnloadSeconds(prefs.getInt("idleUnloadSec", DEFAULT_IDLE_UNLOAD_SEC))) }
        }
        val enabled = engineAvailable && installed && current.enabled.exists()
        val paused = power.watch(enabled && state.value.pauseLowBattery)
        mutable.update { it.copy(ready = true, installed = installed, enabled = enabled, powerPaused = paused,
            partial = current.partial.length(), hasFiles = current.managedFiles().isNotEmpty()) }
    }

    /** 只安装通过大小与摘要校验的当前版本，随后清理下载与导入临时文件。 */
    internal suspend fun install(source: File): Boolean = mutex.withLock {
        val current = files
        check(source == current.partial || source == current.importing)
        if (!current.verify(source)) return@withLock false
        currentCoroutineContext().ensureActive()
        check(source.renameTo(current.model))
        verified = true
        current.managedFiles().filter { it != current.model && it != current.enabled }.forEach { it.delete() }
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
            if (!engineAvailable || !state.value.installed) return@launchChange
            check(enabledFile.exists() || enabledFile.createNewFile())
        } else {
            check(!enabledFile.exists() || enabledFile.delete())
            release()
        }
        val paused = power.watch(value && state.value.pauseLowBattery)
        mutable.update { it.copy(enabled = value, powerPaused = paused, failed = false) }
    }

    fun setPauseLowBattery(value: Boolean) = launchChange {
        val paused = power.watch(value && state.value.enabled)
        prefs.edit().putBoolean("pauseLowBattery", value).apply()
        mutable.update { it.copy(pauseLowBattery = value, powerPaused = paused) }
        if (paused) {
            requests.cancel(automaticOnly = true)
            release()
        }
    }

    fun setIdleUnloadSec(value: Int) = launchChange {
        val seconds = idleUnloadSeconds(value)
        prefs.edit().putInt("idleUnloadSec", seconds).apply()
        mutable.update { it.copy(idleUnloadSec = seconds) }
        scheduleIdleRelease()
    }

    fun selectBackend(backend: DecisionBackend) = launchChange {
        release()
        gpuProbe.delete()
        prefs.edit().putString("backend", backend.name).apply()
        mutable.update { it.copy(backend = backend, failed = false, gpuUnavailable = false, elapsedMs = null, loadMs = null) }
    }

    fun unload() {
        requests.cancel(automaticOnly = false)
        launchChange { release() }
    }

    fun delete() = launchChange {
        release()
        verified = false
        check(!cache.exists() || cache.deleteRecursively())
        files.enabled.let { check(!it.exists() || it.delete()) }
        power.watch(false)
        mutable.update { it.copy(enabled = false, powerPaused = false) }
        for (file in files.managedFiles()) check(!file.exists() || file.delete())
        gpuProbe.delete()
        mutable.update { DecisionState(ready = true, backend = it.backend,
            pauseLowBattery = it.pauseLowBattery, idleUnloadSec = it.idleUnloadSec) }
    }

    private fun scheduleIdleRelease() {
        idle?.cancel()
        if (engine == null) return
        val current = state.value
        if (current.idleUnloadSec == 0 || current.powerPaused) {
            release()
            return
        }
        idle = scope.launch {
            delay(current.idleUnloadSec * 1000L)
            mutex.withLock { release() }
        }
    }

    private fun release() {
        idle?.cancel()
        val current = engine
        engine = null
        prompt = null
        mutable.update { it.copy(active = null) }
        current?.close()
    }

    private fun load(backend: DecisionBackend) {
        if (engine != null) {
            check(state.value.active == backend)
            return
        }
        val start = SystemClock.elapsedRealtimeNanos()
        val tokens = DecisionTokens(files.model)
        prompt = DecisionPrompt(
            app.assets.open("decision/questions.json").bufferedReader().use { it.readText() },
            tokens::fits,
        )
        val runtime = Engine(EngineConfig(
            modelPath = files.model.absolutePath,
            backend = when (backend) {
                DecisionBackend.GPU -> Backend.GPU()
                DecisionBackend.CPU -> Backend.CPU(6)
                DecisionBackend.AUTO -> error("必须先选择推理后端")
            },
            maxNumTokens = DECISION_CONTEXT,
            activationDataType = ActivationDataType.FLOAT32,
            cacheDir = cache.apply { mkdirs() }.absolutePath,
        ))
        val gpu = backend == DecisionBackend.GPU
        if (gpu) gpuProbe.createNewFile()
        try {
            runtime.initialize()
            val loadMs = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
            engine = runtime
            mutable.update { it.copy(active = backend, loadMs = loadMs, failed = false,
                gpuUnavailable = it.gpuUnavailable && !gpu) }
        } finally {
            if (gpu) gpuProbe.delete()
        }
    }

    private suspend fun infer(input: DecisionInput): DecisionChoice? {
        val start = SystemClock.elapsedRealtimeNanos()
        val config = SessionConfig(maxOutputTokens = 3, samplerConfig = SamplerConfig(
            topK = 1, topP = 1.0, temperature = 1.0, seed = 42,
        ))
        val choice = checkNotNull(prompt).select(input) { text ->
            currentCoroutineContext().ensureActive()
            checkNotNull(engine).createSession(config).use { session ->
                session.generateContent(listOf(InputData.Text(text)))
            }
        } ?: return null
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

    private suspend fun runDecision(input: DecisionInput?, benchmark: Boolean = false): DecisionChoice? {
        if (!engineAvailable || !state.value.canRun(benchmark, input == null)) return null
        return requests.run(manual = benchmark) { execute(input, benchmark) }
    }

    private suspend fun execute(input: DecisionInput?, benchmark: Boolean): DecisionChoice? =
        withContext(Dispatchers.Default) {
            mutex.withLock {
                val current = state.value
                if (!current.canRun(benchmark, input == null)) return@withLock null
                idle?.cancel()
                mutable.update { it.copy(busy = true) }
                try {
                    if (input != null && !input.valid()) return@withLock null
                    if (!verified) {
                        check(files.verify(files.model))
                        verified = true
                    }
                    current.backend.runWithBackend(current.gpuUnavailable, onFallback = {
                        release()
                        mutable.update { it.copy(gpuUnavailable = true, elapsedMs = null, loadMs = null) }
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
                    scheduleIdleRelease()
                }
            }
        }

    private fun fail(): DecisionChoice? {
        release()
        files.enabled.delete()
        power.watch(false)
        mutable.update { it.copy(failed = true, enabled = false, powerPaused = false, elapsedMs = null) }
        return null
    }
}
