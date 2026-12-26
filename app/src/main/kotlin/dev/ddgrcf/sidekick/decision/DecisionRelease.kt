package dev.ddgrcf.sidekick.decision

/** 单聊和群聊只用这一份 Social GGUF。发布版本和文件摘要同时固定。 */
internal data class DecisionRelease(val bytes: Long, val sha256: String, val revision: String) {
    init {
        require(bytes > 0 && sha256.matches(Regex("[0-9a-f]{64}")))
        require(revision.matches(Regex("[0-9a-f]{40}")))
    }

    val url = "https://huggingface.co/DDGRCF/Docklet-d1-2B-Social-GGUF/resolve/$revision/Docklet-d1-2B-Social.gguf"
    // 按内容隔离权重、断点和开关。升级后不能续写上一版的断点。
    val filename = "$sha256.gguf"
}

internal val decisionRelease = DecisionRelease(
    bytes = 1_181_190_816L,
    sha256 = "9a9c19a7055663e6cc632e8a5ebf4544e77666a8890bfd8964ac15c3220283f1",
    revision = "0663af81cadc778d5933f58903172de54c3d5175",
)
