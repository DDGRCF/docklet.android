package dev.ddgrcf.docklet.data

/** 工作站路径按协议语义处理，手机本地的 File 无法判断 Windows 盘符。 */
internal fun String.hasDriveRoot(): Boolean =
    length >= 3 && (this[0] in 'A'..'Z' || this[0] in 'a'..'z') &&
        this[1] == ':' && (this[2] == '/' || this[2] == '\\')

internal fun String.isHostAbsolute() = startsWith('/') && !startsWith("//") || hasDriveRoot()

/** 保留路径各段的大小写和 ..，授权和符号链接解析由工作站完成。 */
internal fun String.hostPath(): String {
    val path = removePrefix("\\\\?\\")
    if (!path.hasDriveRoot()) return this
    return path[0].uppercaseChar() + path.substring(1).replace('\\', '/')
}

internal fun String.hostLeaf() = replace('\\', '/').trimEnd('/').substringAfterLast('/')

/** 用于显示、下载记录和链接去重，不生成新的访问权限。 */
internal fun absoluteHostPath(path: String, cwd: String): String? {
    if (path.isBlank()) return null
    val target = path.hostPath()
    val root = cwd.hostPath()
    if (target.startsWith("//") || target.startsWith("\\\\")) return null
    if (target.isHostAbsolute()) return target
    if (!root.isHostAbsolute()) return null
    val relative = if (root.hasDriveRoot()) target.replace('\\', '/') else target
    return root.trimEnd('/') + "/" + relative
}
