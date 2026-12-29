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
    revision = "f5d030977a912d24c2a72aeb360de5d3bb61cb04",
    bytes = 687128601L,
    sha256 = "fe57f2e3e3bef895b93c4d0d6b202a074ac70cc648285a1ecad31eea2ab1d270",
)
