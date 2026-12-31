package dev.ddgrcf.docklet.groups

import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupPost

/** 只投影已有群快照，不发请求。每条交付必须属于同一问题和相应成员。 */
internal data class WorkItem(
    val kind: String,
    val title: String,
    val state: String,
    val member: String = "",
    val peer: String = "",
    val evidence: Long? = null,
    val note: String = "",
)

internal data class WorkSummary(
    val topic: Long,
    val items: List<WorkItem>,
    val expiresAt: Long? = null,
) {
    val completed = items.count { it.state == "done" }
    val current = items.firstOrNull { it.state == "running" }
        ?: items.firstOrNull { it.state == "blocked" }
        ?: items.firstOrNull { it.state == "waiting" || it.state == "pending" }
        ?: items.firstOrNull { it.state != "done" }
}

internal fun AgentGroup.workSummary(
    question: AgentGroupPost?,
    latest: Boolean,
    now: Long = System.currentTimeMillis(),
): WorkSummary? {
    val topic = question?.seq ?: 0L
    val rows = mutableListOf<WorkItem>()
    val live = latest && run_id.isNotEmpty()
    fun delivery(seq: Long, member: String) = if (seq <= 0) null else posts.firstOrNull { p ->
        p.seq == seq && p.topic_seq == topic && p.author == member && (p.kind == "answer" || p.kind == "review")
    }
    for (step in question?.work.orEmpty()) {
        val state = if (!live && step.state in listOf("pending", "running", "waiting")) "incomplete" else step.state
        val result = delivery(step.result_seq, step.member)
        val evidence = if (step.result_seq > 0) result else delivery(step.source_seq, step.peer)
        rows += WorkItem(step.kind, step.title, state, step.member, step.peer, evidence?.seq,
            if (state == "blocked") result?.text.orEmpty() else "")
    }
    var expiresAt: Long? = null
    val data = board
    if (latest && data != null) {
        // 计划的某次交付不代表整个周期结束。已有细分步骤时不再重复计入父任务。
        if (rows.isEmpty() && topic > 0 && question?.author == "schedule") {
            val log = data.log.firstOrNull { it.topic == topic }
            val running = live && data.running_topic == topic && data.running != 0L
            val recordId = if (running) data.running else log?.record_id
            data.records.find { it.id == recordId && it.kind in listOf("plan", "rule") }?.let {
                val state = when {
                    running -> "running"
                    log?.status == "success" -> "done"
                    else -> log?.status ?: "incomplete"
                }
                rows += WorkItem("run", it.title, state, note = log?.summary.orEmpty())
            }
        }
        // 自主拆步只在本题显示。团队主动保存的进度跨题保留，排除未接受的提案和失效记录。
        for (task in data.records) {
            if (task.kind != "task" || (task.expires_ms > 0 && task.expires_ms <= now)) continue
            if (task.state != "active" && !(task.state == "done" && task.topic == topic)) continue
            if (task.expires_ms > 0) expiresAt = minOf(expiresAt ?: Long.MAX_VALUE, task.expires_ms)
            rows += WorkItem("task", task.title, if (task.state == "done") "done" else "pending",
                task.members.singleOrNull().orEmpty(), note = task.body)
        }
    }
    return rows.takeIf { it.isNotEmpty() }?.let { WorkSummary(topic, it, expiresAt) }
}
