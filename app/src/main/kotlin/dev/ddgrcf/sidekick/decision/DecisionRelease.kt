package dev.ddgrcf.sidekick.decision

/** 官方下载、镜像和导入只接受同一个版本。 */
internal data class DecisionRelease(val bytes: Long, val sha256: String, val revision: String) {
    init {
        require(revision.matches(Regex("[0-9a-f]{40}")))
        require(bytes > 0 && sha256.matches(Regex("[0-9a-f]{64}")))
    }

    val url = "https://huggingface.co/DDGRCF/Docklet-Social-LiteRT-LM/resolve/$revision/social.litertlm"
    val mirror = url.replace("https://huggingface.co/", "https://hf-mirror.com/")
    val filename = "$sha256.litertlm"
}

internal val decisionRelease = DecisionRelease(
    revision = "7aac198b9f2ea3da5216e16f86e6faaff1ec2a36",
    bytes = 5_095_445L,
    sha256 = "0dd63603023678ac4a16d997ee88f2dcf2dd01bbd67fbec1cffc729271a549b1",
)
