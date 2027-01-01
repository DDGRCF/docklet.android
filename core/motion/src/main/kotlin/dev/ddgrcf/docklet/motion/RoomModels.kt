package dev.ddgrcf.docklet.motion

/** 头像槽位已持久化。分类顺序由手机和桌面端共享，新款只在末尾追加。 */
object RoomModels {
    val blocks = (18..26).toList()
    val heads = (27..35).toList()
    val pods = (54..62).toList()
    val sections = listOf(blocks, heads, pods)
    val slots = sections.flatten()

    fun section(slot: Int) = sections.indexOfFirst { slot in it }.coerceAtLeast(0)
}
