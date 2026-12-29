package dev.ddgrcf.docklet.motion

/** 只投影已经解算好的帧。模型、骨架、前轴和取景参数均由同一身体定义提供。 */
internal object HiResSculpt {
    fun isPureCreature(id: String) = CompanionBody.find(id)?.build == BodyShape.CREATURE
    fun isCubeHead(id: String) = CompanionBody.find(id)?.build == BodyShape.HEAD

    fun orient(id: String, input: StackPose) = CompanionBody.requireBody(id).orient(input)

    fun render(
        character: PixelCharacter, input: StackPose, out: IntArray, maskScratch: BooleanArray?,
        c: SculptCanvas.Canvas = SculptCanvas.acquireBuffer().canvas,
    ) {
        val body = character.body
        val shape = body.build
        val f = body.framing
        val oriented = body.articulate(body.orient(input), c.sequence)
        val scene = oriented.scene
        val pose = if (scene == null) oriented else oriented.copy(yaw = oriented.yaw + scene.yaw, scene = scene.joints())
        val tumble = pose.mood == "cartwheel"
        val stretch = (pose.squash - 1f).coerceAtLeast(0f)
        val lift = (-pose.bobY / 7f).coerceIn(0f, 1f)
        val margin = maxOf(kotlin.math.abs(pose.balanceX), kotlin.math.abs(pose.balanceY)) * 0.045f
        val floorY = pose.depth * 16f
        val allowance = when (body.margin) {
            GrowthMargin.STUDY -> 0.055f + character.form.study * 0.135f
            GrowthMargin.LONG -> 0.12f
            GrowthMargin.WIDE -> 0.09f
            GrowthMargin.NORMAL -> 0.055f
        }
        val creature = shape == BodyShape.CREATURE
        // 木枭转身时双翼投影最宽，随抬翼平滑让出两侧空间。
        val wingRoom = if (body.slot == 25 && pose.clip == body.signature)
            (maxOf(pose.pawL, pose.pawR) / 4.3f).coerceIn(0f, 1f) * 0.09f else 0f
        val scale = f.scale * (1f - character.form.maturity * allowance) *
            (1f - margin - wingRoom - stretch * 0.52f - lift * (if (tumble) 0.17f else 0.08f))
        val bob = when {
            creature -> pose.bobY * 0.35f
            pose.bobY < 0f -> pose.bobY * 0.70f
            else -> pose.bobY
        }
        val squash = if (creature) character.proportion else pose.squash * character.proportion
        val pitch = shape.bias + ((scene?.pitch ?: 0f) + (pose.pitch - 0.28f) * shape.pitchGain +
            pose.balanceY * (0.20f - 0.14f * shape.pitchGain))
        c.reset(pose.yaw + shape.bias + f.yaw, pitch, pose.roll, squash, pose.shakeX, bob,
            ox = f.ox, oy = f.oy + floorY, scale = scale)
        c.detail = character.detail ?: Facet.LENS
        body.rig.draw(c, character, pose)
        if (input.clip == body.signature && input.fxMark != null) {
            val phase = input.elapsedSec * 1000f / PixelStack.clipDurationMs(body.signature)
            if (phase > 0f && phase < 1f) c.buf.batch.signature(body.slot, phase, c.anchors)
        } else if (input.slipPhase != 0f) {
            c.buf.batch.signature(body.slot, input.slipPhase, c.anchors, sliding = true)
        }
        PixelStack.queueMarks(character.id, input, c)
        c.contact = pose.ao
        c.finish(out, pose.outline, maskScratch)
    }
}
