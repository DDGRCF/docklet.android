package dev.ddgrcf.docklet

import android.database.sqlite.SQLiteDatabase
import dev.ddgrcf.docklet.ui.archiveIndex
import dev.ddgrcf.docklet.ui.databasePage
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class DataFileReaderTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun zipListsPathsAndSizesWithoutExtracting() {
        val file = temp.newFile("test.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("dir/"))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("dir/test.txt"))
            zip.write(byteArrayOf(1, 2, 3))
            zip.closeEntry()
        }
        val index = archiveIndex(file)
        assertEquals(listOf("dir/", "dir/test.txt"), index.items.map { it.path })
        assertEquals(3L, index.items.last().size)
        assertFalse(index.truncated)
        assertEquals(listOf(file), temp.root.listFiles()?.toList())
    }

    @Test fun sqlitePagesOrdinaryTablesQuotesNamesAndBoundsLargeCells() {
        val file = temp.newFile("sample.db")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("""CREATE TABLE "a""b" ("first column" TEXT, data BLOB, flag INTEGER)""")
            db.execSQL("""CREATE VIEW v AS SELECT * FROM "a""b" """)
            repeat(51) {
                db.execSQL("""INSERT INTO "a""b" VALUES (?,zeroblob(4096),NULL)""", arrayOf(it.toString().padEnd(300, 'x')))
            }
        }
        val original = file.readBytes()
        val page = databasePage(file, null, 0)
        assertEquals(listOf("a\"b"), page.tables)
        assertEquals(51, page.rows.size)
        assertEquals(listOf("first column", "data", "flag"), page.rows.first())
        assertEquals(256, page.rows[1][0].length)
        assertEquals("[BLOB 4096 B]", page.rows[1][1])
        assertEquals("NULL", page.rows[1][2])
        assertTrue(page.more)
        val last = databasePage(file, page.tables.single(), 1)
        assertEquals(2, last.rows.size)
        assertFalse(last.more)
        assertTrue(runCatching { databasePage(file, "v", 0) }.isFailure)
        assertArrayEquals(original, file.readBytes())
    }
}
