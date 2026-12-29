package dev.ddgrcf.docklet

import dev.ddgrcf.docklet.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class AttachmentPreviewTest {
    @Test fun commonTypesRouteBeforeOpeningOtherApps() {
        for (name in listOf("README.MD", "x.markdown", "x.html", "x.svg", "x.json", "x.csv", "x.tsv")) {
            assertEquals(name, PreviewKind.DOCUMENT, previewKind(name, "application/octet-stream"))
        }
        assertEquals(PreviewKind.DOCUMENT, previewKind("notes", "text/markdown; charset=utf-8"))
        assertEquals(PreviewKind.TEXT, previewKind("hello.rs", ""))
        assertEquals(PreviewKind.PDF, previewKind("book", "application/pdf"))
        assertEquals(PreviewKind.IMAGE, previewKind("slide.JPG", ""))
        assertEquals(PreviewKind.VIDEO, previewKind("demo.mov", ""))
        assertEquals(PreviewKind.AUDIO, previewKind("song.flac", ""))
        assertEquals(PreviewKind.EXTERNAL, previewKind("x.docx", ""))
        assertEquals(PreviewKind.INSTALL, previewKind("build.apk", "text/html"))
    }

    @Test fun desktopDocumentsUseExactExternalTypesAndLocalFormatsStayInApp() {
        for ((file, type) in mapOf(
            "report.docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "cost.xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "deck.pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "old.doc" to "application/msword", "old.xls" to "application/vnd.ms-excel",
            "old.ppt" to "application/vnd.ms-powerpoint",
        )) {
            assertEquals(type, inferMediaMime(file, "application/octet-stream"))
            assertEquals(PreviewKind.EXTERNAL, previewKind(file, type))
            assertEquals(PreviewKind.EXTERNAL, previewKind(file, "application/zip"))
        }
        assertEquals(PreviewKind.ZIP, previewKind("file.ZIP", ""))
        assertEquals(PreviewKind.SQLITE, previewKind("data.db", ""))
        assertEquals(PreviewKind.SQLITE, previewKind("data", "application/vnd.sqlite3"))
        assertEquals(PreviewKind.TEXT, previewKind("Makefile", ""))
        assertEquals(PreviewKind.EXTERNAL, previewKind("unknown.bin", ""))
        assertEquals(PreviewKind.EXTERNAL, previewKind("drawing.psd", "image/vnd.adobe.photoshop"))
    }

    @Test fun professionalImageMimeDoesNotBypassTheFileChooser() {
        val media = dev.ddgrcf.docklet.data.UiPart.Media("file", "image", "image/vnd.adobe.photoshop", "sample.psd")
        assertEquals("file", media.cardKind)
        assertEquals("FILE", inferMediaKind(media.mimeType, media.name).name)
        assertEquals(PreviewKind.EXTERNAL, previewKind("drawing", "image/vnd.dwg"))
        assertEquals("image", media.copy(name = "photo.jpg", mimeType = "image/jpeg").cardKind)
    }

    @Test fun boundedInputRejectsBinaryAndOversizedFiles() {
        assertArrayEquals("abc".toByteArray(), readPreviewBytes("abc".byteInputStream(), 3))
        assertNull(readPreviewBytes("abcd".byteInputStream(), 3))
        assertNull(readPreviewBytes(byteArrayOf(0).inputStream()))
        assertNull(readPreviewBytes("".byteInputStream()))
    }

    @Test fun tablePreservesQuotesBlankCellsAndMultilineValues() {
        assertEquals(listOf(listOf("a", "b", ""), listOf("a,b", "a\"b", "c\nd")),
            parseTable("\uFEFFa,b,\r\n\"a,b\",\"a\"\"b\",\"c\nd\"\r\n", ','))
        assertEquals(listOf(listOf("1", "2")), parseTable("1\t2", '\t'))
        assertNull(parseTable("\"unclosed", ','))
        assertNull(parseTable(",".repeat(64), ','))
    }

    @Test fun jsonKeepsDuplicateKeysAndLargeNumbersAndLimitsNesting() {
        val formatted = formattedJson("""{"a":12345678912345678912,"a":[true,null]}""").orEmpty()
        assertTrue(formatted.contains("12345678912345678912"))
        assertEquals(2, formatted.count { it == ':' })
        assertNull(formattedJson("{invalid"))
        assertNull(formattedJson("[".repeat(42) + "]".repeat(42)))
    }

    @Test fun markdownSummaryKeepsHeadingAndBullets() {
        val excerpt = markdownExcerpt("# 进度\n\n- 已完成\n- 待确认")
        assertTrue(excerpt.spanStyles.isNotEmpty())
        assertTrue(excerpt.text.contains("已完成"))
        assertFalse(excerpt.text.contains("#"))
    }
}
