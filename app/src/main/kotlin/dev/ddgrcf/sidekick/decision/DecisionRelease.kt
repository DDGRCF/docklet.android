package dev.ddgrcf.sidekick.decision

/** 官方下载、镜像和导入只接受同一个版本。 */
internal data class DecisionRelease(val bytes: Long, val sha256: String, val revision: String) {
    init {
        require(revision.matches(Regex("[0-9a-f]{40}")))
        require(bytes > 0 && sha256.matches(Regex("[0-9a-f]{64}")))
    }

    val url = "https://huggingface.co/DDGRCF/Docklet-D1-Social-LiteRT-LM/resolve/$revision/social.litertlm"
    val mirror = url.replace("https://huggingface.co/", "https://hf-mirror.com/")
    val filename = "$sha256.litertlm"
}

internal val decisionRelease = DecisionRelease(
    revision = "10bc3977334ac5cf1757b6acff1417d624e94ac1",
    bytes = 1413431321L,
    sha256 = "140845a2309f5e31a7efb5d21a04327253a7cfb8e8a00c019f32741b9b057247",
)
