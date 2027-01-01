package dev.ddgrcf.docklet.motion

internal fun block(model: BlockDynamics) =
    BodyRig(BodyShape.BLOCK, model) { c, ch, pose -> SculptBlocks.draw(c, ch, pose, model) }

internal fun head(model: HeadDynamics) =
    BodyRig(BodyShape.HEAD, model) { c, ch, pose -> SculptCubeHeads.draw(c, ch, pose, model) }

internal fun pod(model: PodDynamics) =
    BodyRig(BodyShape.POD, model, SculptPods::draw)

internal fun avatar(
    id: String, tool: String, screenFace: Boolean, bg: Int, eye: Int, paw: Int, palette: IntArray,
) = PixelCharacter(id, tool, id, bg, palette, eye, paw, palette[2], screenFace)

/** 只保存不可变的描述。每个会话的计时、惯性和动作游标由 CompanionMotion 单独持有。 */
internal val bodies: Map<String, CompanionBody> = avatarBodies().let { entries ->
    entries.associateBy { it.id }.also { require(it.size == entries.size) { "伙伴身体定义重复" } }
}
