package dev.ddgrcf.docklet.ui

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.util.zip.ZipFile

internal data class ArchiveItem(val path: String, val size: Long)
internal data class ArchiveIndex(val items: List<ArchiveItem>, val truncated: Boolean)
internal data class DatabasePage(val tables: List<String>, val rows: List<List<String>>, val more: Boolean)

private const val ARCHIVE_LIMIT = 2000
private const val PAGE_SIZE = 50
private const val COLUMN_LIMIT = 64

/** 只读 ZIP 中央目录，条目名仅显示，绝不当作磁盘路径。 */
internal fun archiveIndex(file: File): ArchiveIndex = ZipFile(file).use { zip ->
    val entries = zip.entries()
    val items = buildList {
        while (entries.hasMoreElements() && size < ARCHIVE_LIMIT) {
            val item = entries.nextElement()
            add(ArchiveItem(item.name.take(512), if (item.isDirectory) -1 else item.size))
        }
    }
    ArchiveIndex(items, entries.hasMoreElements())
}

private fun identifier(name: String) = "\"" + name.replace("\"", "\"\"") + "\""

/** 只读完整的本地数据库副本。只列普通表，不执行视图、虚拟表或用户输入的 SQL。 */
internal fun databasePage(file: File, table: String?, page: Int): DatabasePage {
    require(page >= 0)
    val flags = SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
    // 默认损坏处理器可能删除文件。查看器不修复也不删除用户的副本。
    return SQLiteDatabase.openDatabase(file.path, null, flags) { }.use { db ->
        val tables = db.rawQuery(
            """SELECT name FROM sqlite_master WHERE type='table' AND name NOT GLOB 'sqlite_*'
               AND name <> 'android_metadata'
               AND sql LIKE 'CREATE TABLE %' AND length(name) <= 256 ORDER BY name LIMIT 256""",
            null,
        ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
        val selected = table ?: tables.firstOrNull() ?: return@use DatabasePage(tables, emptyList(), false)
        require(selected in tables)
        val name = identifier(selected)
        val columns = db.rawQuery("PRAGMA table_info($name)", null).use { cursor ->
            buildList {
                while (cursor.moveToNext() && size < COLUMN_LIMIT) add(cursor.getString(1))
            }
        }
        require(columns.isNotEmpty())
        // 在 SQLite 内截断，避免图片和超长字段填满 CursorWindow。
        val fields = columns.joinToString(",") { column ->
            val id = identifier(column)
            "CASE typeof($id) WHEN 'blob' THEN '[BLOB ' || length($id) || ' B]' " +
                "WHEN 'text' THEN substr($id,1,256) ELSE $id END"
        }
        val query = "SELECT $fields FROM $name LIMIT ${PAGE_SIZE + 1} OFFSET ${page.toLong() * PAGE_SIZE}"
        db.rawQuery(query, null).use { cursor ->
            val rows = buildList {
                add(columns)
                while (size <= PAGE_SIZE && cursor.moveToNext()) {
                    add(columns.indices.map { i -> if (cursor.isNull(i)) "NULL" else cursor.getString(i) })
                }
            }
            DatabasePage(tables, rows, cursor.count > PAGE_SIZE)
        }
    }
}
