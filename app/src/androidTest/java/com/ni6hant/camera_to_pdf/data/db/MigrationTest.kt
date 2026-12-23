package com.ni6hant.camera_to_pdf.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val testDb = "migration-test.db"

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        "com.ni6hant.camera_to_pdf.data.db.AppDatabase",
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    fun migrate1To2_preservesPagesAndAddsCropGeometry() {
        helper.createDatabase(testDb, 1).use { db ->
            db.execSQL(
                "INSERT INTO documents (id, title, createdAt, updatedAt, status) VALUES ('d1', 'Doc', 1, 2, 'DRAFT')"
            )
            db.execSQL(
                "INSERT INTO pages (id, documentId, position, sourcePath, processedPath, thumbnailPath, " +
                    "rotationDegrees, enhancement, width, height, ocrText, ocrStatus) VALUES " +
                    "('p1', 'd1', 0, 's.jpg', 'p.jpg', 't.jpg', 270, 'DOCUMENT', 100, 200, 'hello', 'DONE')"
            )
        }

        helper.runMigrationsAndValidate(testDb, 2, true, MIGRATION_1_2).use { migrated ->
            migrated.query(
                "SELECT id, rotationDegrees, cropGeometry, enhancement, ocrText, ocrStatus FROM pages"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("p1", cursor.getString(0))
                assertEquals(270f, cursor.getFloat(1), 0.01f)
                assertEquals("0,0;1,0;1,1;0,1", cursor.getString(2))
                assertEquals("DOCUMENT", cursor.getString(3))
                assertEquals("hello", cursor.getString(4))
                assertEquals("DONE", cursor.getString(5))
            }
        }
    }

    @Test
    fun migrate2To3_addsOcrLayoutColumn() {
        val dbName = "migration-test-2.db"
        helper.createDatabase(dbName, 2).use { db ->
            db.execSQL(
                "INSERT INTO documents (id, title, createdAt, updatedAt, status) VALUES ('d1', 'Doc', 1, 2, 'DRAFT')"
            )
            db.execSQL(
                "INSERT INTO pages (id, documentId, position, sourcePath, processedPath, thumbnailPath, " +
                    "rotationDegrees, enhancement, width, height, cropGeometry, ocrText, ocrStatus) VALUES " +
                    "('p1', 'd1', 0, 's.jpg', 'p.jpg', 't.jpg', 0, 'ORIGINAL', 100, 200, " +
                    "'0,0;1,0;1,1;0,1', 'hello', 'DONE')"
            )
        }

        helper.runMigrationsAndValidate(dbName, 3, true, MIGRATION_2_3).use { migrated ->
            migrated.query("SELECT ocrText, ocrStatus, ocrLayout FROM pages").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("hello", cursor.getString(0))
                assertEquals("DONE", cursor.getString(1))
                assertTrue(cursor.isNull(2))
            }
        }
    }
}
