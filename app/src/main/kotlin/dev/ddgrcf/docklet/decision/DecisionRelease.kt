package dev.ddgrcf.docklet.decision

/** 官方下载、镜像和导入只接受同一个版本。 */
internal data class DecisionRelease(val bytes: Long, val sha256: String, val revision: String) {
    init {
        require(revision.matches(Regex("[0-9a-f]{40}")))
        require(bytes > 0 && sha256.matches(Regex("[0-9a-f]{64}")))
    }

    val url = "https://huggingface.co/DDGRCF/Docklet-D3-Lite-Social-LiteRT-LM/resolve/$revision/d3.litertlm"
    val mirror = url.replace("https://huggingface.co/", "https://hf-mirror.com/")
    val filename = "$sha256.litertlm"
}

internal val decisionRelease = DecisionRelease(
    revision = "215ec6fdf79db2e4abadc74a76d650b6d5f81d6e",
    bytes = 687767577L,
    sha256 = "7d14f9cd163af4bc03204739713215a3fdb80aa21b567834fc3c04f870a77f6c",
)
