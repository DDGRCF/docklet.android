package dev.ddgrcf.sidekick.motion

/** 复用 Rust 关节状态。依次存储当前位置、目标、速度和时间参数。 */
internal class PoseDynamics {
    private companion object { const val COUNT = 24 }
    private val frame = FloatArray(COUNT * 3 + 3)
    private var ready = false

    private fun record(pose: StackPose, offset: Int) {
        frame[offset] = pose.yaw
        frame[offset + 1] = pose.pitch
        frame[offset + 2] = pose.roll
        frame[offset + 3] = pose.bobY
        frame[offset + 4] = pose.shakeX
        frame[offset + 5] = pose.squash
        frame[offset + 6] = pose.pawL
        frame[offset + 7] = pose.pawR
        frame[offset + 8] = pose.pawIn
        frame[offset + 9] = pose.gazeX
        frame[offset + 10] = pose.gazeZ
        frame[offset + 11] = pose.earLag
        frame[offset + 12] = pose.earLeft
        frame[offset + 13] = pose.earRight
        frame[offset + 14] = pose.neck
        frame[offset + 15] = pose.reach
        frame[offset + 16] = pose.compress
        frame[offset + 17] = pose.stride
        frame[offset + 18] = pose.stepLift
        frame[offset + 19] = pose.airborne
        frame[offset + 20] = pose.rest
        frame[offset + 21] = pose.focus
        frame[offset + 22] = pose.excitement
        frame[offset + 23] = pose.idleWeight
    }

    fun reset(pose: StackPose) {
        record(pose, 0)
        frame.fill(0f, COUNT * 2)
        ready = true
    }

    fun syncAngles(yaw: Float, roll: Float) {
        frame[0] = yaw
        frame[2] = roll
        frame[COUNT * 2] = 0f
        frame[COUNT * 2 + 2] = 0f
    }

    fun step(goal: StackPose, dtSec: Float, stiffness: Float, maxYawRate: Float): StackPose {
        if (!ready) return goal.also { reset(it) }
        record(goal, COUNT)
        frame[COUNT * 3] = dtSec
        frame[COUNT * 3 + 1] = stiffness
        frame[COUNT * 3 + 2] = minOf(maxYawRate, 16f)
        NativeRig.solve(5, frame)
        return goal.copy(
            yaw = frame[0],
            pitch = frame[1],
            roll = frame[2],
            bobY = frame[3],
            shakeX = frame[4],
            squash = frame[5],
            pawL = frame[6],
            pawR = frame[7],
            pawIn = frame[8],
            gazeX = frame[9],
            gazeZ = frame[10],
            earLag = frame[11],
            earLeft = frame[12],
            earRight = frame[13],
            neck = frame[14],
            reach = frame[15],
            compress = frame[16],
            stride = frame[17],
            stepLift = frame[18],
            airborne = frame[19],
            rest = frame[20],
            focus = frame[21],
            excitement = frame[22],
            idleWeight = frame[23],
        )
    }
}
