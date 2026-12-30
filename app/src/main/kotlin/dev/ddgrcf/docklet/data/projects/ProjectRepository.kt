package dev.ddgrcf.docklet.data.projects

import android.content.SharedPreferences
import dev.ddgrcf.docklet.data.metadata.MetadataKey
import dev.ddgrcf.docklet.data.metadata.MetadataSync
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 一个实例只对应一个工作站。一次操作引起的归属、顺序和群关联变化一起提交。 */
internal interface ProjectRepository {
    val updates: StateFlow<Map<MetadataKey, String?>>?
    fun publish(previous: ProjectSnapshot, next: ProjectSnapshot)
    fun read(): ProjectSnapshot
    fun write(previous: ProjectSnapshot, next: ProjectSnapshot)
}

internal class PreferenceProjectRepository(
    private val prefs: SharedPreferences,
    bridge: String,
    private val readOnly: Boolean = false,
    private val sync: MetadataSync? = null,
) : ProjectRepository {
    private val projectsKey = "projects:$bridge"
    private val orderKey = "order:$bridge"
    private val bindingsKey = "group-members:$bridge"

    override val updates get() = sync?.values

    override fun publish(previous: ProjectSnapshot, next: ProjectSnapshot) {
        if (readOnly || sync == null) return
        sync.edit(next.editsSince(previous))
    }

    override fun read() = ProjectSnapshot(
        projects = prefs.getString(projectsKey, null)?.let { Json.decodeFromString<List<ConversationProject>>(it) }.orEmpty(),
        order = prefs.getString(orderKey, null)?.let { Json.decodeFromString<ConversationOrder>(it) } ?: ConversationOrder(),
        groupMembers = prefs.getString(bindingsKey, null)?.let { Json.decodeFromString<Map<String, Set<String>>>(it) }.orEmpty(),
    )

    override fun write(previous: ProjectSnapshot, next: ProjectSnapshot) {
        if (readOnly || next == previous) return
        val edit = prefs.edit()
        if (previous.projects != next.projects) edit.putString(projectsKey, Json.encodeToString(next.projects))
        if (previous.order != next.order) edit.putString(orderKey, Json.encodeToString(next.order))
        if (previous.groupMembers != next.groupMembers) edit.putString(bindingsKey, Json.encodeToString(next.groupMembers))
        edit.apply()
    }

    fun clear() {
        prefs.edit().remove(projectsKey).remove(orderKey).remove(bindingsKey).apply()
    }
}
