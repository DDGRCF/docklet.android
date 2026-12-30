package dev.ddgrcf.docklet.ui

/** 同一媒体 ID 在时间线、预览和附件面板之间共享下载状态。 */
data class MediaDownloadsUi(
    val paths: Map<String, String> = emptyMap(),
    val loading: Set<String> = emptySet(),
    val progress: Map<String, Pair<Long, Long>> = emptyMap(),
    val errors: Map<String, String> = emptyMap(),
    val bytesPerSecond: Map<String, Long> = emptyMap(),
)
