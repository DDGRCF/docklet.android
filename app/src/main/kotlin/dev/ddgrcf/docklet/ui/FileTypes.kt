package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.data.UiPart

internal enum class PreviewKind { DOCUMENT, TEXT, PDF, IMAGE, VIDEO, AUDIO, ZIP, SQLITE, INSTALL, EXTERNAL }

private val textExtensions = setOf(
    "txt", "log", "xml", "yaml", "yml", "toml", "ini", "conf", "properties", "env", "jsonl",
    "kt", "kts", "java", "go", "py", "ts", "tsx", "js", "jsx", "mjs", "cjs", "lua",
    "rs", "sh", "zsh", "bash", "c", "h", "cpp", "hpp", "cc", "css", "scss", "sql",
    "cs", "coffee", "pl", "pm", "hh", "hxx", "cxx", "cfg", "lock", "gitignore", "gitattributes", "editorconfig",
    "vue", "svelte", "proto", "gradle", "swift", "rb", "php", "diff", "patch", "dart",
)

private val externalExtensions = setOf(
    "doc", "docx", "xls", "xlsx", "ppt", "pptx", "docm", "xlsm", "pptm", "odt", "ods", "odp", "psd", "dwg", "dxf",
)
private val textNames = setOf("makefile", "dockerfile", "readme", "license", "changelog", "gemfile", "procfile")

/** PSD、CAD 等专业文件也可能被系统标成图片。 */
internal fun requiresExternalViewer(name: String, mime: String): Boolean =
    name.substringAfterLast('.', "").lowercase() in externalExtensions ||
        mime.substringBefore(';').lowercase() in professionalImageTypes

private val professionalImageTypes = setOf("image/vnd.adobe.photoshop", "image/vnd.dwg", "image/vnd.dxf")

internal val UiPart.Media.cardKind: String
    get() = if (requiresExternalViewer(name, mimeType)) "file" else kind.lowercase()

/** 只有缺少类型或服务端只识别出 Office 的 ZIP 容器时，才按文件名补全。 */
internal fun inferMediaMime(name: String, fallback: String): String {
    val declared = fallback.substringBefore(';').trim().lowercase()
    val generic = declared.isEmpty() || declared == "application/octet-stream" || declared == "*/*"
    val container = declared == "application/zip" && name.substringAfterLast('.', "").lowercase() in externalExtensions
    return if (generic || container) inferMimeTypeFromName(name) else declared
}

internal fun previewKind(name: String, mime: String): PreviewKind {
    val type = inferMediaMime(name, mime)
    val ext = name.substringAfterLast('.', "").lowercase()
    return when {
        isApkMedia(type, name) -> PreviewKind.INSTALL
        requiresExternalViewer(name, type) -> PreviewKind.EXTERNAL
        ext == "zip" -> PreviewKind.ZIP
        ext in setOf("sqlite", "sqlite3", "db", "db3") -> PreviewKind.SQLITE
        documentType(name, type) != null -> PreviewKind.DOCUMENT
        ext == "pdf" || type == "application/pdf" -> PreviewKind.PDF
        type == "application/zip" -> PreviewKind.ZIP
        type == "application/vnd.sqlite3" || type == "application/x-sqlite3" -> PreviewKind.SQLITE
        name.substringAfterLast('/').lowercase() in textNames -> PreviewKind.TEXT
        ext in textExtensions || type.startsWith("text/") || type == "application/xml" -> PreviewKind.TEXT
        type.startsWith("image/") -> PreviewKind.IMAGE
        type.startsWith("video/") -> PreviewKind.VIDEO
        type.startsWith("audio/") -> PreviewKind.AUDIO
        else -> PreviewKind.EXTERNAL
    }
}

fun inferMimeTypeFromName(filename: String, fallback: String = "application/octet-stream"): String {
    return when (filename.substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "mp4" -> "video/mp4"
        "mov" -> "video/quicktime"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "opus" -> "audio/opus"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "pdf" -> "application/pdf"
        "md", "markdown" -> "text/markdown"
        "json" -> "application/json"
        "yaml", "yml" -> "text/yaml"
        "csv" -> "text/csv"
        "xml" -> "application/xml"
        "html", "htm" -> "text/html"
        "zip" -> "application/zip"
        "tar" -> "application/x-tar"
        "gz" -> "application/gzip"
        "7z" -> "application/x-7z-compressed"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "ppt" -> "application/vnd.ms-powerpoint"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "bmp" -> "image/bmp"
        "heic" -> "image/heic"
        "heif" -> "image/heif"
        "xhtml" -> "application/xhtml+xml"
        "tsv" -> "text/tab-separated-values"
        "avif" -> "image/avif"
        "svg" -> "image/svg+xml"
        "apk" -> "application/vnd.android.package-archive"
        "sqlite", "sqlite3", "db", "db3" -> "application/vnd.sqlite3"
        "psd" -> "image/vnd.adobe.photoshop"
        "dwg" -> "image/vnd.dwg"
        "dxf" -> "image/vnd.dxf"
        "docm" -> "application/vnd.ms-word.document.macroEnabled.12"
        "xlsm" -> "application/vnd.ms-excel.sheet.macroEnabled.12"
        "pptm" -> "application/vnd.ms-powerpoint.presentation.macroEnabled.12"
        "odt" -> "application/vnd.oasis.opendocument.text"
        "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
        "odp" -> "application/vnd.oasis.opendocument.presentation"
        in textExtensions -> "text/plain"
        else -> fallback
    }
}
