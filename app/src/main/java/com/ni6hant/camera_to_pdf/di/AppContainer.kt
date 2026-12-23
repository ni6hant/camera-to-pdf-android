package com.ni6hant.camera_to_pdf.di

import android.content.ContentResolver
import android.content.Context
import androidx.room.Room
import com.ni6hant.camera_to_pdf.core.storage.FileStore
import com.ni6hant.camera_to_pdf.data.db.AppDatabase
import com.ni6hant.camera_to_pdf.data.repository.DocumentRepository
import com.ni6hant.camera_to_pdf.data.settings.SettingsRepository
import com.ni6hant.camera_to_pdf.processing.DefaultDocumentImageProcessor
import com.ni6hant.camera_to_pdf.processing.DocumentImageProcessor
import com.ni6hant.camera_to_pdf.processing.ocr.MultiScriptOcrEngine
import com.ni6hant.camera_to_pdf.processing.ocr.OcrEngine
import com.ni6hant.camera_to_pdf.processing.pdf.PdfExporter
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
    ).addMigrations(
        com.ni6hant.camera_to_pdf.data.db.MIGRATION_1_2,
        com.ni6hant.camera_to_pdf.data.db.MIGRATION_2_3
    )
        .build()

    val fileStore = FileStore(appContext.filesDir)

    val repository = DocumentRepository(database, fileStore)

    val processor: DocumentImageProcessor = DefaultDocumentImageProcessor()

    val settingsRepository = SettingsRepository(appContext)

    val ocrEngine: OcrEngine = MultiScriptOcrEngine(settingsRepository)

    val pdfExporter = PdfExporter()

    val contentResolver: ContentResolver get() = appContext.contentResolver
}
