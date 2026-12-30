package dev.ddgrcf.docklet.data.metadata

/** 工程归属和自定义标题使用同一身份。临时实例只在本机使用。 */
internal fun member(tool: String, id: String, temporary: Boolean = false) =
    "${tool.length}:$tool:${if (temporary) "s" else "c"}:$id"

internal fun String.validField() = isNotBlank() && length <= 1024 &&
    none { it.isISOControl() } && encodeToByteArray().size <= 1024

internal fun String.isConversationKey(): Boolean {
    if (!validField()) return false
    val size = substringBefore(':').toIntOrNull()?.takeIf { it in 1..length } ?: return false
    val first = indexOf(':') + 1
    val marker = first + size
    return startsWith(":c:", marker) && substring(first, marker).all { it.code in 33..126 && it != ':' } &&
        substring(marker + 3).let { it.isNotBlank() && !it.startsWith("_pending_") }
}
