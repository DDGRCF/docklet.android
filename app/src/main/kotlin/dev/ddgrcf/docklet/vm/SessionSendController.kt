package dev.ddgrcf.docklet.vm

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.core.store.SessionEntity
import dev.ddgrcf.docklet.i18n.quantity
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.util.ChatTrace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit

internal data class OutgoingInput(
    val text: String,
    val submit: Boolean,
    val optimisticId: String?,
    val delivery: String,
    val references: List<SessionEntity>,
)

/** 文本先展示再等待恢复，附件上传成功后才展示。两条路径共享提交、引用消费和回滚。 */
internal class SessionSendController(
    private val scope: CoroutineScope,
    private val route: () -> SessionRoute,
    private val awaitResume: suspend () -> String?,
    private val supportsSteer: () -> Boolean,
    private val enqueue: (String, Boolean, String) -> String?,
    private val rollback: (String?) -> Unit,
    private val send: suspend (String, String, OutgoingInput) -> Unit,
    private val upload: suspend (String, String, PendingAttachment, (Int) -> Unit) -> String,
    private val checkMissing: suspend (String, Throwable) -> Unit,
    private val toast: MutableStateFlow<String?>,
) {
    private var generation = 0L
    private val _pendingAttachments = MutableStateFlow<List<PendingAttachment>>(emptyList())
    val pendingAttachments: StateFlow<List<PendingAttachment>> = _pendingAttachments.asStateFlow()
    // 刷新列表时可能暂时没有可选会话。已选引用由草稿持有，发送时由 Bridge 核验。
    private val _pendingAgentReferences = MutableStateFlow<List<SessionEntity>>(emptyList())
    val pendingAgentReferences = _pendingAgentReferences.asStateFlow()
    private val uploadSlots = kotlinx.coroutines.sync.Semaphore(3)
    private var sendingAttachments: kotlinx.coroutines.Job? = null
    private val _sendingFiles = MutableStateFlow(false)
    val sendingFiles = _sendingFiles.asStateFlow()
    private val _sentAttachmentText = MutableStateFlow<String?>(null)
    val sentAttachmentText = _sentAttachmentText.asStateFlow()
    fun consumeAttachmentReceipt() { _sentAttachmentText.value = null }

    fun reset() {
        generation++
        sendingAttachments?.cancel()
        sendingAttachments = null
        _sendingFiles.value = false
        _sentAttachmentText.value = null
        _pendingAttachments.value = emptyList()
        _pendingAgentReferences.value = emptyList()
    }

    fun addReference(target: SessionEntity) {
        _pendingAgentReferences.update { current ->
            if (current.size >= 3 || current.any { it.sid == target.sid }) current else current + target
        }
    }

    fun removeAgentReference(targetSid: String) {
        _pendingAgentReferences.update { current -> current.filterNot { it.sid == targetSid } }
    }

    fun addAttachments(files: List<PendingAttachment>) {
        _pendingAttachments.update { pending -> (pending + files).distinctBy { it.uri } }
    }

    fun removeAttachment(id: String) {
        _pendingAttachments.value = _pendingAttachments.value.filterNot { it.id == id }
    }

    private fun prepare(text: String, submit: Boolean, queue: Boolean): OutgoingInput {
        val delivery = when {
            queue -> "queue"
            submit && supportsSteer() -> "steer"
            else -> ""
        }
        val references = if (submit) _pendingAgentReferences.value else emptyList()
        if (references.isNotEmpty()) _pendingAgentReferences.value = emptyList()
        return OutgoingInput(text, submit, enqueue(text, submit, delivery), delivery, references)
    }

    private fun restore(input: OutgoingInput) {
        rollback(input.optimisticId)
        if (input.references.isNotEmpty()) _pendingAgentReferences.compareAndSet(emptyList(), input.references)
    }

    fun sendText(text: String, submit: Boolean, queue: Boolean) {
        val owner = generation
        val target = route()
        val input = prepare(text, submit, queue)
        ChatTrace.i(
            "vm.send",
            "sendInput submit=$submit sid=${target.session} conv=${target.activeConversation} " +
                "chars=${text.length} refs=${input.references.size} optId=${input.optimisticId}",
        )
        scope.launch {
            val session = awaitResume()
            if (owner != generation) return@launch
            if (session == null) {
                restore(input)
                return@launch
            }
            deliver(owner, target.bridge, session, input, withFiles = false)
        }
    }

    private suspend fun deliver(
        owner: Long, bridge: String, session: String, input: OutgoingInput, withFiles: Boolean,
    ): Boolean {
        fun current(): Boolean {
            val active = route()
            return owner == generation && bridge == active.bridge && session == active.session
        }
        if (!current()) return false
        val error = runCatchingNonCancel { send(bridge, session, input) }.exceptionOrNull()
        if (!current()) return false
        if (error == null) return true
        restore(input)
        if (!withFiles) checkMissing(session, error)
        if (current()) {
            val detail = formatUserFacingError(error, tr(R.string.docklet_failed_to_send))
            toast.value = if (withFiles) tr(R.string.docklet_send_after_upload_error, detail) else detail
        }
        return false
    }

    private suspend fun uploadOne(
        owner: Long, bridge: String, session: String, file: PendingAttachment,
    ): Result<String> {
        file.uploadedRelPath?.takeIf { it.isNotBlank() }?.let { return Result.success(it) }
        fun update(change: (PendingAttachment) -> PendingAttachment) {
            if (generation != owner) return
            _pendingAttachments.update { list -> list.map { if (it.id == file.id) change(it) else it } }
        }
        fun progress(percent: Int) = update { it.copy(uploadPercent = percent, uploadFailed = false) }
        progress(0)
        val result = runCatchingNonCancel {
            uploadSlots.withPermit { upload(bridge, session, file, ::progress) }
        }
        update {
            it.copy(uploadedRelPath = result.getOrNull(), uploadPercent = null, uploadFailed = result.isFailure)
        }
        return result
    }

    fun sendFiles(text: String, queue: Boolean) {
        val atts = _pendingAttachments.value
        if (atts.isEmpty() || sendingAttachments?.isActive == true) return
        val target = route()
        if (target.bridge.isBlank() || target.session.isBlank()) {
            toast.value = tr(R.string.docklet_session_is_disconnected_cannot_upload_attachments)
            return
        }
        val owner = generation
        val references = _pendingAgentReferences.value
        _sendingFiles.value = true
        val job = scope.launch {
            val session = awaitResume() ?: return@launch
            if (owner != generation) return@launch
            toast.value = quantity(R.plurals.docklet_encrypting_and_uploading_attachments, atts.size)
            val results = coroutineScope {
                atts.map { file -> async { file to uploadOne(owner, target.bridge, session, file) } }.awaitAll()
            }
            if (owner != generation) return@launch
            val active = route()
            if (active.bridge != target.bridge || active.session != session || references != _pendingAgentReferences.value ||
                atts.any { original -> _pendingAttachments.value.none { it.id == original.id } }
            ) {
                toast.value = tr(R.string.docklet_attachments_or_session_changed_message_not)
                return@launch
            }
            val firstFailure = results.firstOrNull { it.second.isFailure }
            if (firstFailure != null) {
                val error = firstFailure.second.exceptionOrNull()
                toast.value = tr(R.string.docklet_upload_error, firstFailure.first.name, error?.message ?: tr(R.string.docklet_unknown_error))
                return@launch
            }
            // 引用段落和附件路径分别占一段，保留选择顺序。
            val paths = results.joinToString("\n") { "@${it.second.getOrThrow()}" }
            val payload = listOf(text.trim(), paths).filter { it.isNotBlank() }.joinToString("\n\n")
            val input = prepare(payload, submit = true, queue = queue)
            if (!deliver(owner, target.bridge, session, input, withFiles = true)) return@launch
            val uploadedIds = atts.mapTo(HashSet()) { it.id }
            _pendingAttachments.update { list -> list.filterNot { it.id in uploadedIds } }
            _sentAttachmentText.value = text
            toast.value = quantity(R.plurals.docklet_sent_attachments, atts.size)
        }
        sendingAttachments = job
        job.invokeOnCompletion { if (sendingAttachments === job) _sendingFiles.value = false }
    }
}
