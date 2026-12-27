package dev.ddgrcf.sidekick.motion

internal fun doll(model: FigurineDynamics) =
    BodyRig.Joints(BodyShape.FIGURINE, model) { c, ch, pose -> SculptFigurines.draw(c, ch, pose, model) }

internal fun pet(model: FigurineDynamics) =
    BodyRig.Joints(BodyShape.FIGURINE, model) { c, ch, pose -> PetBody.draw(c, ch, pose, model) }

internal fun block(model: BlockDynamics) =
    BodyRig.Joints(BodyShape.BLOCK, model) { c, ch, pose -> SculptBlocks.draw(c, ch, pose, model) }

internal fun head(model: HeadDynamics) =
    BodyRig.Joints(BodyShape.HEAD, model) { c, ch, pose -> SculptCubeHeads.draw(c, ch, pose, model) }

internal fun avatar(
    id: String, tool: String, screenFace: Boolean, bg: Int, eye: Int, paw: Int, palette: IntArray,
) = PixelCharacter(id, tool, id, bg, palette, eye, paw, palette[2], screenFace)

/** 只保存不可变的描述。每个会话的计时、惯性和动作游标由 CompanionMotion 单独持有。 */
internal val bodies: Map<String, CompanionBody> = avatarBodies().let { entries ->
    entries.associateBy { it.id }.also { require(it.size == entries.size) { "伙伴身体定义重复" } }
}
