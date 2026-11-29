package com.rikodev.sync.nexmesh.feature.explorer.model

import com.rikodev.sync.nexmesh.core.protocol.model.RemoteVaultFileItem
import com.rikodev.sync.nexmesh.feature.ui.components.GlassIconType

enum class ExplorerSource(val label: String) {
    REMOTE_STORAGE("Remote Storage"),
    LOCAL_SHARED("Shared on This Phone")
}

enum class ExplorerFileCategory {
    FOLDER,
    IMAGE,
    VIDEO,
    PDF,
    CODE,
    TEXT,
    UNKNOWN
}

enum class ExplorerSortBy(val label: String) {
    NAME("Name"),
    TYPE("Type"),
    SIZE("Size"),
    DATE("Date Modified")
}

data class ExplorerBreadcrumb(
    val id: String?,
    val title: String
)

data class ExplorerClipboard(
    val source: ExplorerSource,
    val items: List<RemoteVaultFileItem>,
    val isMove: Boolean
)

object ExplorerFileClassifier {
    private val imageExts = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif")
    private val videoExts = setOf("mp4", "m4v", "webm", "3gp", "mkv", "mov")
    private val pdfExts = setOf("pdf")
    private val textExts = setOf("txt", "log", "md", "markdown", "csv", "tsv", "env", "gitignore", "license", "readme")
    private val codeExts = setOf(
        "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "html", "htm", "css", "scss",
        "json", "xml", "yaml", "yml", "toml", "ini", "cfg", "conf", "properties", "gradle",
        "c", "h", "cpp", "hpp", "cc", "cs", "php", "sql", "sh", "bash", "zsh", "bat", "cmd",
        "ps1", "rs", "go", "rb", "swift", "dart", "lua", "r", "makefile", "dockerfile"
    )

    val quickNewFileExtensions = listOf(
        ".txt", ".md", ".json", ".xml", ".html", ".css", ".js", ".py", ".kt", ".java", ".sh", ".bat", ".yaml", ".sql"
    )

    fun extensionOf(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot in 1 until name.lastIndex) name.substring(dot + 1).lowercase() else ""
    }

    fun classify(item: RemoteVaultFileItem): ExplorerFileCategory {
        if (item.isDirectory) return ExplorerFileCategory.FOLDER
        val ext = extensionOf(item.name)
        val mime = item.mimeType.lowercase()
        return when {
            ext in imageExts || mime.startsWith("image/") -> ExplorerFileCategory.IMAGE
            ext in videoExts || mime.startsWith("video/") -> ExplorerFileCategory.VIDEO
            ext in pdfExts || mime == "application/pdf" -> ExplorerFileCategory.PDF
            ext in codeExts -> ExplorerFileCategory.CODE
            ext in textExts || mime.startsWith("text/") -> ExplorerFileCategory.TEXT
            else -> ExplorerFileCategory.UNKNOWN
        }
    }

    fun iconFor(item: RemoteVaultFileItem): GlassIconType = when (classify(item)) {
        ExplorerFileCategory.FOLDER -> GlassIconType.FOLDER
        ExplorerFileCategory.IMAGE -> GlassIconType.IMAGE
        ExplorerFileCategory.VIDEO -> GlassIconType.VIDEO
        ExplorerFileCategory.PDF -> GlassIconType.FILE
        ExplorerFileCategory.CODE -> GlassIconType.FILE_CODE
        ExplorerFileCategory.TEXT -> GlassIconType.FILE
        ExplorerFileCategory.UNKNOWN -> GlassIconType.FILE
    }

    fun isEditableCategory(category: ExplorerFileCategory): Boolean =
        category == ExplorerFileCategory.TEXT || category == ExplorerFileCategory.CODE

    /**
     * Checks whether raw bytes look like binary data (NUL byte or high ratio of non-printable control chars).
     * Prevents forcing binary files to render as corrupted text.
     */
    fun isLikelyBinary(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        val sampleLen = minOf(bytes.size, 8192)
        var nonPrintable = 0
        for (i in 0 until sampleLen) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) return true
            if (b < 0x09 || (b in 0x0E..0x1F)) {
                nonPrintable++
            }
        }
        return nonPrintable.toFloat() / sampleLen.toFloat() > 0.15f
    }

    fun mimeForFileName(name: String): String = when (extensionOf(name)) {
        "json" -> "application/json"
        "xml" -> "application/xml"
        "html", "htm" -> "text/html"
        "css" -> "text/css"
        "js" -> "text/javascript"
        "csv" -> "text/csv"
        "md" -> "text/markdown"
        else -> "text/plain"
    }

    fun formatSize(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format("%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}
