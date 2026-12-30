package dev.ddgrcf.docklet.data.projects

/** 每个工作站单独管理工程和顺序。群聊关联只用于识别首次出现的成员。 */
internal data class ProjectSnapshot(
    val projects: List<ConversationProject> = emptyList(),
    val order: ConversationOrder = ConversationOrder(),
    val groupMembers: Map<String, Set<String>> = emptyMap(),
) {
    /** 在同一次变更中处理归属与顺序。移出是独立操作，不会把原工程当作目标。 */
    fun move(
        source: String,
        original: ProjectBlock?,
        blocks: List<ProjectBlock>,
        remove: Boolean,
        insertion: InsertAt?,
    ): ProjectSnapshot {
        val destination = insertion?.scope?.takeIf { it.isNotEmpty() }?.let { id ->
            projects.find { it.id == id } ?: return this
        }
        val next = when {
            remove -> projects.removeMember(source)
            destination != null && source !in destination.members ->
                projects.putProject(destination.copy(members = destination.members + source))
            else -> projects
        }
        val dissolved = original?.folder != null && next.none { it.id == original.folder.id }
        val replacement = if (dissolved) original.rows.firstOrNull { it.memberKey() != source }?.memberKey() else null
        var sorted = if (replacement == null) order else order.replace(requireNotNull(original).orderKey(), replacement)
        if (insertion != null) {
            val visible = if (insertion.scope.isEmpty()) {
                blocks.mapNotNull { if (dissolved && it == original) replacement else it.orderKey() }
            } else {
                blocks.find { it.folder?.id == insertion.scope }?.rows.orEmpty().map { it.memberKey() }
            }
            val anchor = if (dissolved && insertion.anchor == original.orderKey()) replacement else insertion.anchor
            if (anchor != null) sorted = sorted.move(insertion.scope, visible, source, anchor, insertion.after)
        }
        // 归属改变时同时移除原作用域下的排序记录，不依赖下一次界面刷新补写。
        if (next != projects) {
            val owners = next.flatMap { folder -> folder.members.map { it to folder } }.toMap()
            val updated = projectBlocks(blocks.flatMap { it.rows }, next, owners)
            sorted = sorted.reconcile(updated, owners)
        }
        return copy(projects = next, order = sorted)
    }

    /** 只把首次确认且未归属的对话加入群工程，保留用户的手动移动和删除。 */
    fun acceptGroups(groups: List<ProjectGroup>, complete: Boolean, defaultName: String): ProjectSnapshot {
        val updated = if (complete) mutableMapOf<String, Set<String>>() else groupMembers.toMutableMap()
        var next = projects
        for (group in groups) {
            val keys = group.links.mapTo(mutableSetOf()) { it.key }
            if (keys.isEmpty()) updated.remove(group.id) else updated[group.id] = keys
            val seen = groupMembers[group.id].orEmpty()
            val fresh = group.links.filterNot { it.key in seen || it.hasPlacement }
            if (fresh.isEmpty()) continue
            val occupied = next.flatMapTo(mutableSetOf()) { it.members }
            val unowned = fresh.filterNot { it.key in occupied || it.temporaryKey in occupied }
                .mapTo(linkedSetOf()) { it.key }
            if (unowned.isEmpty()) continue
            // 群工程和手建工程即使同名也分别管理，允许只有一个成员。
            val id = "group:${group.id}"
            next = if (next.none { it.id == id }) {
                next + ConversationProject(id, projectTitle(group.name, next, defaultName), unowned)
            } else {
                next.map { if (it.id == id) it.copy(members = it.members + unowned) else it }
            }
        }
        return copy(projects = next, groupMembers = updated)
    }
}

internal data class ProjectGroup(val id: String, val name: String, val links: List<Link>) {
    data class Link(val key: String, val temporaryKey: String, val hasPlacement: Boolean = false)
}

/** 编辑期间工程仍可能从其他设备更新。只记录用户改过的选项，预览和提交都基于当前工程。 */
internal data class ProjectEdits(
    val id: String,
    val icon: String? = null,
    val tint: String? = null,
    private val membership: Map<String, Boolean> = emptyMap(),
) {
    fun select(member: String, checked: Boolean, current: Set<String>): ProjectEdits =
        copy(membership = if (checked == (member in current)) membership - member else membership + (member to checked))

    fun bind(bindings: MemberBindings): ProjectEdits {
        if (membership.keys.none { it in bindings.keys }) return this
        val next = membership.toMutableMap()
        for ((key, checked) in membership) {
            val confirmed = bindings.keys[key] ?: continue
            next.remove(key)
            next.putIfAbsent(confirmed, checked)
        }
        return copy(membership = next)
    }

    fun preview(project: ConversationProject): ConversationProject {
        require(project.id == id)
        val members = if (membership.isEmpty()) project.members else project.members.toMutableSet().apply {
            for ((key, checked) in membership) if (checked) add(key) else remove(key)
        }
        return project.copy(icon = icon ?: project.icon, tint = tint ?: project.tint, members = members)
    }

    fun applyTo(projects: List<ConversationProject>): List<ConversationProject> {
        val current = projects.find { it.id == id } ?: return projects
        val next = preview(current)
        return if (next == current) projects else projects.putProject(next)
    }
}
