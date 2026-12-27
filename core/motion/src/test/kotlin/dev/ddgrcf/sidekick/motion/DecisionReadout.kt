package dev.ddgrcf.sidekick.motion

import kotlinx.serialization.json.*
import kotlin.math.abs

/** 只接受一个单选意图。座次、身份、时机与强度均由宿主根据实际状态提供。 */
object DecisionReadout {
    fun decode(
        raw: String, focus: String, strength: String, timing: String,
        threshold: Double, revision: Long, currentRevision: Long, quiet: Boolean = false,
    ): ExpressionDecision? {
        if (revision != currentRevision || quiet || threshold !in 0.0..1.0 ||
            raw.length !in 1..16384 || focus !in setOf("user", "task", "peer", "self") ||
            strength !in setOf("soft", "normal", "strong") || timing !in setOf("now", "after")) return null
        val root = try {
            Json.parseToJsonElement(raw) as? JsonObject
        } catch (_: IllegalArgumentException) { null } ?: return null
        val answers = root["answers"] as? JsonObject ?: return null
        if (answers.keys != setOf("intent")) return null
        val answer = answers["intent"] as? JsonObject ?: return null
        if (answer["type"] != JsonPrimitive("choice")) return null
        val intent = (answer["choice"] as? JsonPrimitive)?.content ?: return null
        if (intent !in CompanionPerformance.repertoire) return null
        val confidence = number(answer["confidence"]) ?: return null
        if (confidence < threshold) return null
        val scores = answer["probabilities"] as? JsonObject ?: return null
        if (scores.keys != CompanionPerformance.repertoire.keys + "quiet") return null
        var sum = 0.0
        for ((key, value) in scores) {
            val score = number(value) ?: return null
            if (key == intent && abs(score - confidence) > 1e-5) return null
            if (key != intent && score >= confidence) return null
            sum += score
        }
        if (abs(sum - 1.0) > 1e-4) return null
        return ExpressionDecision(intent, focus, strength, timing)
    }

    private fun number(value: JsonElement?): Double? = (value as? JsonPrimitive)
        ?.takeUnless { it.isString }?.doubleOrNull?.takeIf { it in 0.0..1.0 }
}
