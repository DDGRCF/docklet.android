package dev.ddgrcf.sidekick.motion

/** 每条关节链共用一个帧内数组，前部传入动作，Rust 原地写回骨骼矩阵或关节点。 */
internal object NativeRig {
    fun solve(op: Int, data: FloatArray, count: Int = data.size) {
        require(count in 1..data.size)
        SculptCanvas.acquireBuffer().solveRig(op, data, count)
    }

    /** 角色目录只提供增益。按同一姿态一次限制视线、颈部、两耳和附件的转角。 */
    fun turn(
        pose: StackPose, frame: SceneFrame, body: CompanionBody?, group: Int, model: Int,
        gaze: Float, neck: Float, bank: Float, lag: Float, listen: Float = 0f,
    ): StackPose {
        if (pose.rest >= 1f || (frame.turning == 0f && frame.turnBank == 0f && frame.turnLag == 0f)) return pose
        val d = SculptCanvas.acquireBuffer().jointMix
        d[0] = pose.gazeX
        d[1] = pose.neck
        d[2] = pose.earLag
        d[3] = pose.earLeft
        d[4] = pose.earRight
        d[5] = pose.rest
        d[6] = frame.turning
        d[7] = frame.turnBank
        d[8] = frame.turnLag
        d[9] = pose.yaw
        d[10] = frame.yaw
        d[11] = body?.build?.bias ?: 0f
        d[12] = body?.turnLimit ?: Float.MAX_VALUE
        d[13] = group.toFloat()
        d[14] = model.toFloat()
        d[15] = gaze
        d[16] = neck
        d[17] = bank
        d[18] = lag
        d[19] = listen
        solve(7, d, 20)
        return pose.copy(gazeX = d[0], neck = d[1], earLag = d[2], earLeft = d[3], earRight = d[4])
    }
}
