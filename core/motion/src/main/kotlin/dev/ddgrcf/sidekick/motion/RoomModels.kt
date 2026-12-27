package dev.ddgrcf.sidekick.motion

/** 头像槽位已持久化。分类顺序由手机和桌面端共享，新款只在末尾追加。 */
object RoomModels {
    val dolls = (0..8).toList()
    val animals = (9..17).toList()
    val blocks = (18..26).toList()
    val cubeDolls = (27..35).toList()
    val sprites = (36..44).toList()
    val pets = (45..53).toList()
    val sections = listOf(dolls, animals, blocks, cubeDolls, sprites, pets)
    val slots = sections.flatten()

    fun section(slot: Int) = sections.indexOfFirst { slot in it }.coerceAtLeast(0)
}
