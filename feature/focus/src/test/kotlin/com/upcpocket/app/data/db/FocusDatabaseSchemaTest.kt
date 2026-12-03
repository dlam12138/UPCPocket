package com.upcpocket.app.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 迁移前后 Room v1 的结构与升级兼容校验。
 *
 * `62e4b0998501030df70b77a392a012f5` 是 73ac700 基线（数据库仍在 app 模块时）
 * 由 Room KSP 导出的 identityHash。数据库类、实体包名、表、字段、索引和 version
 * 都没变，因此迁移到 feature 模块后必须得到同一个值，并且按导出 schema 创建的
 * 旧版数据库文件必须能在不触发破坏性重建的前提下无损打开。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class FocusDatabaseSchemaTest {

    @Test
    fun `database identity and legacy tables match pre-migration v1`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val identity = db.openHelper.readableDatabase.query(
                "SELECT identity_hash FROM room_master_table",
            ).use { cursor ->
                cursor.moveToFirst()
                cursor.getString(0)
            }
            assertEquals("62e4b0998501030df70b77a392a012f5", identity)

            val tables = db.openHelper.readableDatabase.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' " +
                    "AND name NOT LIKE 'sqlite_%' AND name != 'android_metadata'",
            ).use { cursor ->
                buildSet {
                    while (cursor.moveToNext()) add(cursor.getString(0))
                }
            }
            assertEquals(
                setOf(
                    "semesters",
                    "courses",
                    "course_sessions",
                    "display_overrides",
                    "periods",
                    "focus_tags",
                    "focus_sessions",
                    "room_master_table",
                ),
                tables,
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun `exported v1 schema recreates legacy db file and opens cleanly in Room`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val dbName = "focus-schema-upgrade-verify.db"
        context.deleteDatabase(dbName)
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val schemaText = context.assets.open("com.upcpocket.app.data.db.AppDatabase/1.json").use {
            it.bufferedReader().readText()
        }
        val schemaJson = JSONObject(schemaText).getJSONObject("database")
        assertEquals(1, schemaJson.getInt("version"))
        assertEquals("62e4b0998501030df70b77a392a012f5", schemaJson.getString("identityHash"))

        val legacyDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            val entities = schemaJson.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val tableName = entity.getString("tableName")
                val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                legacyDb.execSQL(createSql)
                val indices = entity.optJSONArray("indices")
                if (indices != null) {
                    for (j in 0 until indices.length()) {
                        val idxSql = indices.getJSONObject(j)
                            .getString("createSql")
                            .replace("\${TABLE_NAME}", tableName)
                        legacyDb.execSQL(idxSql)
                    }
                }
            }
            val setupQueries = schemaJson.getJSONArray("setupQueries")
            for (i in 0 until setupQueries.length()) {
                legacyDb.execSQL(setupQueries.getString(i))
            }
            legacyDb.version = schemaJson.getInt("version")
            legacyDb.execSQL(
                """
                INSERT INTO focus_tags (id, name, colorArgb, archived, sortOrder, createdAt)
                VALUES (7, '线性代数', 0, 0, 1, 1700000000000)
                """.trimIndent(),
            )
            legacyDb.execSQL(
                """
                INSERT INTO focus_sessions (id, tagId, tagName, phase, startedAt, endedAt, plannedSeconds, actualSeconds, completed, sequenceInDay, note, contextRef)
                VALUES (11, 7, '线性代数', 'FOCUS', 1700000100000, 1700001600000, 1500, 1500, 1, 1, '第3章', '')
                """.trimIndent(),
            )
            legacyDb.execSQL(
                """
                INSERT INTO semesters (id, code, nameZh, schoolYear, startDate, endDate, weekStartOnSunday, weekIndicesCsv, isCurrent, updatedAt)
                VALUES (1, '2025-2026-1', '2025秋', '2025', NULL, NULL, 1, '1,2', 1, 1700000000000)
                """.trimIndent(),
            )
        } finally {
            legacyDb.close()
        }

        val opened = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val tags = opened.focusTagDao().active()
            assertEquals(1, tags.size)
            assertEquals("线性代数", tags.single().name)

            val session = opened.focusSessionDao().byId(11L)
            assertNotNull(session)
            assertEquals(1500, session!!.actualSeconds)
            assertEquals(true, session.completed)
            assertEquals("线性代数", session.tagName)

            val legacyCount = opened.openHelper.readableDatabase.query(
                "SELECT COUNT(*) FROM semesters WHERE id = 1",
            ).use { cursor ->
                cursor.moveToFirst()
                cursor.getInt(0)
            }
            assertEquals(1, legacyCount)
        } finally {
            opened.close()
            File(dbFile.path).delete()
        }
    }
}
