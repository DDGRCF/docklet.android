package dev.ddgrcf.docklet.data.projects

import dev.ddgrcf.docklet.data.metadata.isConversationKey
import dev.ddgrcf.docklet.data.metadata.validField
import dev.ddgrcf.docklet.data.metadata.MetadataEdit
import dev.ddgrcf.docklet.data.metadata.MetadataKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private fun String.isOrderKey() = isConversationKey() || (startsWith("folder:") && length > 7 && validField())

/** 其他设备取消归属也是明确选择，首次收到群列表时不能将它重新收入工程。 */
internal fun Map<MetadataKey, String?>.hasPlacement(member: String): Boolean =
    member.isConversationKey() && MetadataKey("placement", member) in this

/** 投影仅包含可共享字段。比较前后投影即可得到单个成员、单个字段的写入和删除。 */
internal fun ProjectSnapshot.syncFields(): Map<MetadataKey, String> = buildMap {
    fun emit(field: String, id: String, value: String) {
        if (id.validField() && value.validField()) put(MetadataKey(field, id), value)
    }
    val owners = mutableMapOf<String, String>()
    val folders = mutableSetOf<String>()
    for (project in projects) {
        if (!project.id.validField()) continue
        folders += "folder:${project.id}"
        emit("project.name", project.id, project.name)
        emit("project.icon", project.id, project.icon)
        emit("project.tint", project.id, project.tint)
        emit("project.automatic", project.id, project.automatic.toString())
        project.anchor?.takeIf { it.isConversationKey() && it in project.members }
            ?.let { emit("project.anchor", project.id, it) }
        for (member in project.members) if (member.isConversationKey()) {
            owners[member] = project.id
            emit("placement", member, project.id)
        }
    }
    for ((key, position) in order.positions) {
        if (key !in folders && !key.isConversationKey()) continue
        if (owners[key].orEmpty() != position.scope || !position.anchor.isOrderKey()) continue
        emit("position", key, Json.encodeToString(position))
    }
}

/**
 * 输入为该工作站已确认和待发的有效字段合集，包含删除标记。先合并工程，再归属，最后排序，
 * 避免分页顺序影响结果。只改动显式给出的字段，保留本地临时成员与群绑定。
 */
internal fun ProjectSnapshot.applyRemote(changes: Map<MetadataKey, String?>): ProjectSnapshot {
    val fields = changes.filter { (key, value) ->
        (key.field.startsWith("project.") || key.field == "placement" || key.field == "position") &&
            key.id.validField() && (value == null || value.validField())
    }
    if (fields.isEmpty()) return this
    val existing = projects.associateBy { it.id }
    val ids = existing.keys.toMutableSet()
    fields.keys.filter { it.field == "project.name" }.map { it.id }.sorted().forEach { ids.add(it) }
    val next = ids.mapNotNull { id ->
        val old = existing[id]
        if (!id.validField()) return@mapNotNull old
        fun field(key: String, original: String?) = fields.getOrDefault(MetadataKey("project.$key", id), original)
        val name = field("name", old?.name) ?: return@mapNotNull null
        val anchor = field("anchor", old?.anchor)
        ConversationProject(
            id, name, emptySet(),
            tint = field("tint", old?.tint) ?: "默认",
            automatic = field("automatic", old?.automatic?.toString())?.toBooleanStrictOrNull() ?: false,
            icon = field("icon", old?.icon) ?: "folder",
            anchor = anchor?.takeIf { it == old?.anchor || it.isConversationKey() },
        )
    }
    val liveIds = next.mapTo(mutableSetOf()) { it.id }
    val owners = mutableMapOf<String, String>()
    for (project in projects) if (project.id in liveIds) {
        for (member in project.members) owners[member] = project.id
    }
    val positions = order.positions.toMutableMap()
    for ((key, value) in fields) {
        when (key.field) {
            "placement" -> if (key.id.isConversationKey()) {
                if (value != null && value in liveIds) owners[key.id] = value else owners.remove(key.id)
            }
            "position" -> if (key.id.isOrderKey()) {
                if (value == null) positions.remove(key.id)
                else decodePosition(value, key.id)?.let { positions[key.id] = it }
            }
        }
    }
    val members = owners.entries.groupBy({ it.value }, { it.key })
    val merged = next.map { project ->
        val assigned = members[project.id].orEmpty().toSet()
        project.copy(members = assigned, anchor = project.anchor?.takeIf { it in assigned })
    }
    fun belongs(key: String) = !key.startsWith("folder:") || key.removePrefix("folder:") in liveIds
    val retained = positions.filter { (key, position) -> belongs(key) && owners[key].orEmpty() == position.scope }
    // 本机编辑的即时投影和后续确认均可再次到达。相同数据不能抢在 UI 落位前改动顺序。
    if (merged == projects && retained == order.positions) return this
    val root = order.regroupRoot(liveIds.mapTo(mutableSetOf()) { "folder:$it" }) { owners[it] }
    val scopes = mutableMapOf<String, MutableList<String>>()
    val seen = mutableSetOf<String>()
    for ((scope, keys) in order.scopes) {
        if (scope.isEmpty() || scope in liveIds) scopes.getOrPut(scope) { mutableListOf() }
        for (key in keys) {
            if (belongs(key) && seen.add(key)) scopes.getOrPut(owners[key].orEmpty()) { mutableListOf() }.add(key)
        }
    }
    if (root.isNotEmpty()) scopes[""] = (root + scopes[""].orEmpty()).distinct().toMutableList()
    val updated = ConversationOrder(scopes, retained)
    val sorted = if (updated == order) order else updated.applyPositions()
    return copy(projects = merged, order = sorted)
}

private fun decodePosition(raw: String, key: String): ManualPosition? = try {
    Json.decodeFromString<ManualPosition>(raw).takeIf {
        it.anchor != key && it.anchor.isOrderKey() && it.index >= 0 && it.ordinal in 1 until Long.MAX_VALUE
    }
} catch (_: IllegalArgumentException) {
    null
}

/** 启动和网络回放不产生写入。本机首次编辑未发布的工程时，一并提供其名称和外观。 */
internal fun ProjectSnapshot.editsSince(previous: ProjectSnapshot): MetadataEdit {
    if (previous.projects == projects && previous.order.positions == order.positions) return MetadataEdit()
    val before = previous.syncFields()
    val after = syncFields()
    val liveIds = projects.mapTo(mutableSetOf()) { it.id }
    val edits = mutableMapOf<MetadataKey, String?>()
    val touched = mutableSetOf<String>()
    for (key in before.keys + after.keys) {
        val value = after[key]
        if (value == before[key]) continue
        // 名称不可上传时仍保留原记录。只有明确移除工程才能发出名称墓碑。
        if (key.field == "project.name" && value == null && key.id in liveIds) continue
        edits[key] = value
        when {
            key.field.startsWith("project.") -> touched.add(key.id)
            key.field == "placement" -> {
                before[key]?.let { touched.add(it) }
                value?.let { touched.add(it) }
            }
            key.field == "position" -> {
                if (key.id.startsWith("folder:")) touched.add(key.id.removePrefix("folder:"))
                order.positions[key.id]?.scope?.takeIf { it.isNotEmpty() }?.let { touched.add(it) }
            }
        }
    }
    for (project in previous.projects) {
        if (project.id !in liveIds && project.id.validField()) edits[MetadataKey("project.name", project.id)] = null
    }
    val defaults = mutableMapOf<MetadataKey, MutableMap<MetadataKey, String>>()
    for ((key, value) in after) {
        if (!key.field.startsWith("project.") || key.id !in touched) continue
        val name = MetadataKey("project.name", key.id)
        if (name in after) defaults.getOrPut(name) { mutableMapOf() }[key] = value
    }
    return MetadataEdit(edits, defaults)
}
