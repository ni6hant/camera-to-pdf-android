package com.ni6hant.camera_to_pdf.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Schema 2 adds arbitrary-angle rotation (REAL) and the normalized crop
 * geometry used to reprocess a page from its preserved source image.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `pages_new` (
                `id` TEXT NOT NULL,
                `documentId` TEXT NOT NULL,
                `position` INTEGER NOT NULL,
                `sourcePath` TEXT NOT NULL,
                `processedPath` TEXT NOT NULL,
                `thumbnailPath` TEXT NOT NULL,
                `rotationDegrees` REAL NOT NULL DEFAULT 0,
                `enhancement` TEXT NOT NULL,
                `width` INTEGER NOT NULL,
                `height` INTEGER NOT NULL,
                `cropGeometry` TEXT NOT NULL DEFAULT '0,0;1,0;1,1;0,1',
                `ocrText` TEXT,
                `ocrStatus` TEXT NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO `pages_new`
                (`id`, `documentId`, `position`, `sourcePath`, `processedPath`,
                 `thumbnailPath`, `rotationDegrees`, `enhancement`, `width`,
                 `height`, `cropGeometry`, `ocrText`, `ocrStatus`)
            SELECT
                `id`, `documentId`, `position`, `sourcePath`, `processedPath`,
                `thumbnailPath`, `rotationDegrees`, `enhancement`, `width`,
                `height`, '0,0;1,0;1,1;0,1', `ocrText`, `ocrStatus`
            FROM `pages`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `pages`")
        db.execSQL("ALTER TABLE `pages_new` RENAME TO `pages`")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_pages_documentId` ON `pages` (`documentId`)")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_pages_documentId_position` ON `pages` (`documentId`, `position`)"
        )
    }
}

/**
 * Schema 3 stores the recognized word layout (normalized boxes) so the text
 * can be embedded as a searchable layer in exported PDFs.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `pages` ADD COLUMN `ocrLayout` TEXT")
    }
}
