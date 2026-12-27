package dev.ddgrcf.sidekick.motion

import kotlin.math.*

/** 轻量 GLB 离线移除容器、填充与重复数据。坐标、权重和关键帧保留原精度。 */
internal class SpriteModel(bytes: ByteArray, private val meshIndex: Int, engine: AvatarBackend) {
    private class Reader(private val bytes: ByteArray) {
        var at = 0
        fun signed() = bytes[at++].toInt()
        fun byte() = signed() and 255
        fun short() = byte() or (byte() shl 8)
        fun float() = Float.fromBits(short() or (short() shl 16))
        fun string(n: Int) = bytes.decodeToString(at, at + n).also { at += n }
    }

    private class Bone(r: Reader) {
        val parent = r.signed()
        val local = FloatArray(3) { r.float() }
        val name = r.string(r.byte())
    }

    private class Channel(r: Reader, frames: Int) {
        val index = r.byte()
        val width = r.byte()
        // 在重复的首尾帧外各存一个相邻样本，跨环时仍能一次复制四个键。
        val keys: FloatArray
        init {
            require(width == 3 || width == 4)
            keys = FloatArray(width * (frames + 2))
            for (i in width until width * (frames + 1)) keys[i] = r.float()
            keys.copyInto(keys, 0, (frames - 1) * width, frames * width)
            keys.copyInto(keys, (frames + 1) * width, 2 * width, 3 * width)
        }
    }

    private class Clip(r: Reader) {
        val seconds = r.float()
        val frames = r.byte()
        init { require(seconds.isFinite() && seconds > 0f && frames >= 3) }
        val channels = Array(r.byte()) { Channel(r, frames) }
        val words = channels.sumOf { it.width * 4 }

        fun put(data: FloatArray, start: Int, layer: Int, time: Float): Float {
            val phase = (time.coerceAtLeast(0f) % seconds) / seconds * (frames - 1)
            val frame = min(phase.toInt(), frames - 2)
            var at = start
            for (ch in channels) {
                val column = 4 + 2 * layer + if (ch.width == 3) 0 else 1
                data[ch.index * 12 + column] = at.toFloat()
                val src = frame * ch.width
                ch.keys.copyInto(data, at, src, src + 4 * ch.width)
                at += 4 * ch.width
            }
            return phase - frame
        }
    }

    private val camera: FloatArray
    private val bones: Array<Bone>
    private val skeleton: FloatArray
    private val clips: Array<Clip>
    init {
        val r = Reader(bytes)
        require(r.string(4) == "DSK1")
        camera = FloatArray(4) { r.float() }
        bones = Array(r.byte()) { Bone(r) }
        skeleton = FloatArray(bones.size * 12)
        for ((i, bone) in bones.withIndex()) {
            require(if (i == 0) bone.parent == -1 else bone.parent in 0 until i)
            skeleton[i * 12] = bone.parent.toFloat()
            bone.local.copyInto(skeleton, i * 12 + 1)
            skeleton[i * 12 + 10] = follow(bone.name)
        }
        clips = Array(3) { Clip(r) }
        require(clips.all { clip -> clip.channels.all { it.index in bones.indices } })
        require(camera[3].isFinite() && camera[3] > 0f && meshIndex in RoomModels.sprites.indices)
        check(engine.bind(meshIndex, bones.size, bytes, r.at)) { "精灵网格 $meshIndex 加载失败" }
    }

    /** 单次传输复用两组矩阵空间，前半返回 skin，后半返回 world。 */
    internal class Scratch {
        private var data = FloatArray(0)
        private var matrixSize = 0
        fun worldMatrices() = data.copyOfRange(matrixSize, matrixSize * 2)

        var controls = 0
            private set

        fun fit(size: Int, matrices: Int): FloatArray {
            matrixSize = matrices
            controls = size - CONTROLS
            if (data.size < size) data = FloatArray(size)
            return data
        }
    }

    private fun id(vararg options: String): Int {
        for (key in options) {
            val n = bones.indexOfFirst { it.name == key }
            if (n >= 0) return n
        }
        return -1
    }
    private val head = id("Head", "Heart")
    private val mouth = id("Jaw", "Head", "Heart")
    private val torso = id("Chest", "Core")
    private val left = id("HandL", "ClawL", "BladeL", "ElbowL", "OuterTipL")
    private val right = id("HandR", "ClawR", "BladeR", "ElbowR", "OuterTipR")
    private val footL = id("FootL", "AnkleL", "BootL", "KneeL", "Core")
    private val footR = id("FootR", "AnkleR", "BootR", "KneeR", "Core")
    private val armL = id("ShoulderL", "ArmL", "OuterL")
    private val armR = id("ShoulderR", "ArmR", "OuterR")
    private val hipL = id("HipL", "ThighL", "LegL")
    private val hipR = id("HipR", "ThighR", "LegR")

    init {
        require(listOf(head, mouth, torso, left, right, footL, footR, armL, armR).all { it >= 0 })
        require((hipL < 0) == (hipR < 0))
    }

    // 由骨骼名绑定附属关节，换网格或调整父子顺序时不依赖某个固定骨骼编号。
    // 数值和正负号对应 rig/sprite/motion.rs，左侧为正，右侧为负。
    private fun follow(name: String): Float = when (name) {
        "BladeL", "ClawL", "WristL" -> 1f
        "BladeR", "ClawR", "WristR" -> -1f
        "EarL" -> 2f
        "EarR" -> -2f
        "Tail", "TailBase", "Hair", "Cape", "Scarf" -> 3f
        "TailMid", "TailBend", "TailRise", "HairEnd" -> 4f
        "TailTip", "TailEnd", "TailFall", "ScarfTip", "Ring", "Star" -> 5f
        "FrontL", "RayTopL", "ManeL", "FlameL" -> 6f
        "FrontR", "RayTopR", "ManeR", "FlameR" -> -6f
        "RearL", "OuterTipL", "FireL" -> 7f
        "RearR", "OuterTipR", "FireR" -> -7f
        "InnerTipL", "BackTipL" -> 8f
        "InnerTipR", "BackTipR" -> -8f
        "Neck", "Halo" -> 9f
        "ElbowL" -> 10f
        "ElbowR" -> -10f
        else -> 0f
    }

    /** 只整理当前参与混合的片段。关键帧区在 Rust 解算后复用为世界矩阵。 */
    private fun sample(c: SculptCanvas.Canvas, skill: Boolean, p: StackPose, scale: Float): FloatArray {
        val watching = p.scene?.takeIf { it.action == SceneAction.LOOKOUT || it.action == SceneAction.BANK }
        val look = maxOf(p.focus, watching?.intensity ?: 0f).coerceIn(0f, 1f)
        val skillTime = if (skill) p.elapsedSec.coerceIn(0f, clips[2].seconds) else 0f
        // 进入和收势只占首尾很短的窗口，中间保留原来的蓄力、打击和特效时间。
        val weight = minOf(skillTime / 0.20f, (clips[2].seconds - skillTime) / 0.28f).coerceIn(0f, 1f)
        val idleWords = if (weight < 1f && look < 1f) clips[0].words else 0
        val lookWords = if (weight < 1f && look > 0f) clips[1].words else 0
        val skillWords = if (weight > 0f) clips[2].words else 0
        val start = skeleton.size
        val meta = start + max(start, idleWords + lookWords + skillWords)
        val base = meta + LAYERS
        val size = base + CONTROLS
        val data = c.sprite.fit(size, start)
        skeleton.copyInto(data)
        // 独立回放只有技能时钟，按同一个待机姿势闭环。会话中始终延续角色的呼吸时钟。
        val idleTime = if (skill && p.orbitClock < 0f && p.animSec == p.elapsedSec) 0f else p.animSec
        // 会话切换工作状态时场景时钟会归零，同一段观察仍沿用呼吸时钟，避免突然回头。
        val lookTime = if (p.orbitClock >= 0f) idleTime else watching?.seconds ?: idleTime
        data[meta] = if (idleWords != 0) clips[0].put(data, start, 0, idleTime) else 0f
        data[meta + 1] = if (lookWords != 0) clips[1].put(data, start + idleWords, 1, lookTime) else 0f
        data[meta + 2] = if (skillWords != 0) clips[2].put(data, start + idleWords + lookWords, 2, skillTime) else 0f
        data[meta + 3] = look
        data[meta + 4] = weight
        data[meta + 5] = skillTime / clips[2].seconds
        data[meta + 6] = meshIndex.toFloat()
        data[meta + 7] = p.balanceX
        data[meta + 8] = p.balanceY
        data[meta + 9] = p.earLag
        data[meta + 10] = p.compress
        data[base] = bones.size.toFloat()
        data[base + 1] = 0f
        data[base + 2] = if (skill) 1f else 0f
        data[base + 3] = head.toFloat()
        data[base + 4] = armL.toFloat()
        data[base + 5] = armR.toFloat()
        data[base + 6] = hipL.toFloat()
        data[base + 7] = hipR.toFloat()
        data[base + 8] = p.pawIn
        data[base + 9] = p.reach
        data[base + 10] = p.pawL
        data[base + 11] = p.pawR
        data[base + 12] = p.stride
        data[base + 13] = p.airborne
        data[base + 14] = p.stepLift
        data[base + 15] = p.gazeZ
        data[base + 16] = p.gazeX
        data[base + 17] = p.neck
        camera.copyInto(data, base + 18, 0, 3)
        data[base + 21] = c.m00
        data[base + 22] = c.m01
        data[base + 23] = c.m02
        data[base + 24] = c.m10
        data[base + 25] = c.m11
        data[base + 26] = c.m12
        data[base + 27] = c.m20
        data[base + 28] = c.m21
        data[base + 29] = c.m22
        data[base + 30] = mouth.toFloat()
        data[base + 31] = torso.toFloat()
        data[base + 32] = left.toFloat()
        data[base + 33] = right.toFloat()
        data[base + 34] = footL.toFloat()
        data[base + 35] = footR.toFloat()
        data[base + 36] = scale
        NativeRig.solve(1, data, size)
        return data
    }

    private fun paint(c: SculptCanvas.Canvas, actor: PixelCharacter, p: StackPose) {
        val skill = p.clip == actor.body.signature || p.mood == actor.body.signature
        // 固定角色的取景基准。施放动作时平滑让出手臂、尾尖和外圈光束的空间。
        val extra = when (actor.id) {
            "muse" -> 0.25f
            "mika" -> 0.11f
            "blazing_ape", "puni" -> 0.08f
            "leiyi", "hamoret" -> 0.07f
            else -> 0.02f
        }
        val pad = when {
            skill -> extra * sin(PI.toFloat() * (p.elapsedSec / clips[2].seconds).coerceIn(0f, 1f))
            // 米瑞斯的跳跃和侧翻请求都会转为飞行。长耳随升力接近上边缘，着陆后恢复原景别。
            actor.id == "mika" && p.mood == "soar" -> 0.10f * p.reach.coerceIn(0f, 1f)
            actor.id == "muse" || actor.id == "blazing_ape" ->
                (max(p.pawL, p.pawR) - 1.2f).coerceIn(0f, 3.5f) * 0.048f
            else -> 0f
        }
        val scale = 230f / (camera[3] * (1f + pad))
        val data = sample(c, skill, p, scale)
        c.buf.batch.skinned(data, bones.size, meshIndex, c.ox, c.oy, scale * c.sx, scale * c.sy, scale * c.sz)
        var at = c.sprite.controls
        for (name in pins) {
            c.anchors.place(c, name, data[at], data[at + 1], data[at + 2])
            at += 3
        }
        if (p.fxMark == "fire") {
            val jaw = c.sprite.controls + 3
            c.breath(p, data[jaw], data[jaw + 1], data[jaw + 2], data[at], data[at + 1], data[at + 2], bias = 7f)
        }
    }

    companion object {
        private const val LAYERS = 11
        private const val CONTROLS = 37
        private val pins = arrayOf("head", "mouth", "eyeL", "eyeR", "pawL", "pawR", "feet", "body", "footL", "footR")

        fun draw(c: SculptCanvas.Canvas, actor: PixelCharacter, pose: StackPose) {
            val load = checkNotNull(SculptCanvas.acquireBuffer().loadSprite)
            load(actor.id).paint(c, actor, pose)
        }
    }
}
