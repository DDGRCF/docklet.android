package dev.ddgrcf.docklet.data.projects

import dev.ddgrcf.docklet.data.metadata.member
import dev.ddgrcf.docklet.core.store.HistoryEntity
import dev.ddgrcf.docklet.core.store.SessionEntity
import kotlinx.serialization.Serializable

/** 每台电脑独立保存一组文件夹，改名不会改变关联键。 */
@Serializable
internal data class ConversationProject(
    val id: String, val name: String, val members: Set<String>, val tint: String = "默认",
    val automatic: Boolean = false, val anchor: String? = null,
    val icon: String = "folder",
)

/** 没有对话编号的运行实例先按 sid 整理。 */
internal fun SessionEntity.memberKey() = sessionMemberKey(tool, sid, convId)

internal fun sessionMemberKey(tool: String, sid: String, convId: String?) = convId?.takeIf { it.isNotBlank() && !it.startsWith("_pending_") }
    ?.let { member(tool, it) } ?: member(tool, sid, true)

/** 手动顺序与工程使用同一个临时标识。 */
internal fun SessionEntity.temporaryMemberKey() = member(tool, sid, true)

/** 历史和已恢复实例共用同一个成员键。 */
internal fun HistoryEntity.memberKey() = member(tool, convId)

/** 同一份转正映射用于已保存的归属、顺序和正在编辑的草稿。活动实例优先于同 sid 的历史记录。 */
internal class MemberBindings(rows: List<SessionEntity>) {
    private val current = buildMap<String, SessionEntity> {
        for (row in rows) putIfAbsent(row.temporaryMemberKey(), row)
    }
    val keys = buildMap<String, String> {
        for ((temporary, row) in current) {
            val key = row.memberKey()
            if (key != temporary) put(temporary, key)
        }
    }

    fun resolve(menu: SessionEntity): SessionEntity {
        val key = menu.memberKey()
        if (key !in keys) return menu
        return current[key]?.takeIf { it.bridgeId == menu.bridgeId } ?: menu
    }
}

/** 正式编号已有归属时优先尊重历史中的选择。 */
internal fun List<ConversationProject>.bindSessions(bindings: MemberBindings): List<ConversationProject> {
    if (isEmpty()) return this
    val known = flatMap { it.members }.toMutableSet()
    val changes = mutableMapOf<String, String?>()
    for ((old, next) in bindings.keys) {
        if (old in known) changes[old] = next.takeIf { known.add(it) }
    }
    if (changes.isEmpty()) return this
    return map { p ->
        val members = p.members.mapNotNullTo(mutableSetOf()) { if (it in changes) changes[it] else it }
        p.copy(anchor = (changes[p.anchor] ?: p.anchor)?.takeIf { it in members }, members = members)
    }
}

/** 一次完成改名、移出及跨工程移动，不改变其他对话。 */
internal fun List<ConversationProject>.putProject(project: ConversationProject): List<ConversationProject> {
    val old = find { it.id == project.id }
    // 两台离线设备可以各自创建同名工程。移动成员按 ID 处理，只有新建及改名才要求名称唯一。
    require(project.name.isNotBlank() && (old?.name == project.name ||
        none { it.id != project.id && it.name.equals(project.name, true) }))
    val next = if (old != null && (old.name != project.name || old.tint != project.tint || old.icon != project.icon)) {
        project.copy(automatic = false)
    } else project
    val updated = map { if (it.id == project.id) next else it.copy(members = it.members - project.members) }
    return (if (old == null) updated + next else updated).retainProjects()
}

/** 拖出、管理面板和跨组移动共用相同的解散规则。 */
internal fun List<ConversationProject>.retainProjects() = filter { !it.automatic || it.members.size >= 2 }

/** 解除单条归属，未定制的小组会同时放回最后一个成员。 */
internal fun List<ConversationProject>.removeMember(key: String) =
    map { if (key in it.members) it.copy(members = it.members - key) else it }.retainProjects()

/** 以目标会话所在位置为工程落点，普通会话沿用原有排序。 */
internal data class ProjectBlock(val folder: ConversationProject?, val rows: List<SessionEntity>)

/** 将相邻独立会话合为一段，避免每帧重建列表或在合并后跳到顶部。 */
internal fun projectBlocks(rows: List<SessionEntity>, projects: List<ConversationProject>,
    owners: Map<String, ConversationProject>): List<ProjectBlock> {
    val grouped = rows.groupBy { owners[it.memberKey()]?.id }
    val blocks = mutableListOf<ProjectBlock>()
    val anchors = mutableMapOf<String, SessionEntity>()
    for (folder in projects) {
        val members = grouped[folder.id].orEmpty()
        if (members.isEmpty()) blocks.add(ProjectBlock(folder, emptyList()))
        else anchors[folder.id] = members.find { it.memberKey() == folder.anchor } ?: members.first()
    }
    var plain = mutableListOf<SessionEntity>()
    fun flush() {
        if (plain.isNotEmpty()) blocks.add(ProjectBlock(null, plain))
        plain = mutableListOf()
    }
    for (row in rows) {
        val folder = owners[row.memberKey()]
        if (folder == null) plain.add(row)
        else if (anchors[folder.id] == row) {
            flush()
            blocks.add(ProjectBlock(folder, grouped.getValue(folder.id)))
        }
    }
    flush()
    return blocks
}

/** 名称按先拿起的会话生成，编号也计算在输入上限内。 */
internal fun projectTitle(title: String, projects: List<ConversationProject>, defaultName: String): String {
    val base = title.lineSequence().map { line -> line.filterNot { it.isISOControl() }.trim() }
        .firstOrNull { it.isNotEmpty() } ?: defaultName

    var number = 1
    while (true) {
        val suffix = if (number == 1) "" else " ($number)"
        val name = base.take(36 - suffix.length).dropLastWhile { it.isHighSurrogate() }.trimEnd() + suffix
        if (projects.none { it.name.equals(name, true) }) return name
        number++
    }
}
