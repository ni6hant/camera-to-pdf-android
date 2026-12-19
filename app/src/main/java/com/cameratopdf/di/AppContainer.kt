package com.cameratopdf.di

import android.content.ContentResolver
import android.content.Context
import androidx.room.Room
import com.cameratopdf.core.storage.FileStore
import com.cameratopdf.data.db.AppDatabase
import com.cameratopdf.data.repository.DocumentRepository
import com.cameratopdf.data.settings.SettingsRepository
import com.cameratopdf.processing.DefaultDocumentImageProcessor
import com.cameratopdf.processing.DocumentImageProcessor
import com.cameratopdf.processing.ocr.MultiScriptOcrEngine
import com.cameratopdf.processing.ocr.OcrEngine
import com.cameratopdf.processing.pdf.PdfExporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Manual dependency container (constructor injection; no DI framework needed
 * for a first release).
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: AppDatabase = Room.databaseBuilder(
        appContext,
        AppDatabase::class.java,
        "camera-to-pdf.db"
    ).addMigrations(com.cameratopdf.data.db.MIGRATION_1_2)
        .build()

    val fileStore = FileStore(appContext.filesDir)

    val repository = DocumentRepository(database, fileStore)

    val processor: DocumentImageProcessor = DefaultDocumentImageProcessor()

    val settingsRepository = SettingsRepository(appContext)

    val ocrEngine: OcrEngine = MultiScriptOcrEngine(settingsRepository)

    val pdfExporter = PdfExporter()

    val contentResolver: ContentResolver get() = appContext.contentResolver
}
