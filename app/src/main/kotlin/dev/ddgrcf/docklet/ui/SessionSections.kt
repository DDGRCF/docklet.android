package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.core.store.SessionEntity
import dev.ddgrcf.docklet.data.projects.ProjectBlock
import dev.ddgrcf.docklet.data.projects.memberKey
import dev.ddgrcf.docklet.data.projects.temporaryMemberKey

/** 拖动中的工程使用现有的封面和成员，不创建虚拟会话。 */
internal data class DraggedRow(val session: SessionEntity?, val block: ProjectBlock? = null) {
    val sid = session?.sid ?: "folder:${requireNotNull(block?.folder).id}"
    val key = session?.memberKey() ?: sid
}

/** 显示和返回定位共用同一组分段，连续的独立会话只显示一次「未分组」。 */
internal data class SessionSection(val block: ProjectBlock, val header: Boolean, val open: Boolean)

internal fun sessionSections(blocks: List<ProjectBlock>, expanded: Set<String>): List<SessionSection> {
    val grouped = blocks.any { it.folder != null }
    return blocks.mapIndexed { index, block ->
        val folder = block.folder
        val header = folder != null || grouped && (index == 0 || blocks[index - 1].folder != null)
        SessionSection(block, header, folder == null || (block.rows.isNotEmpty() && folder.id in expanded))
    }
}

internal fun List<SessionSection>.locateSession(member: String): Pair<Int, SessionEntity>? {
    var index = 0
    for (section in this) {
        if (section.header) index++
        if (!section.open) continue
        for (row in section.block.rows) {
            if (row.memberKey() == member || row.temporaryMemberKey() == member) return index to row
            index++
        }
    }
    return null
}
