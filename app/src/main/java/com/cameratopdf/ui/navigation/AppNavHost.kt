package com.cameratopdf.ui.navigation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.cameratopdf.di.AppContainer
import com.cameratopdf.ui.editor.EditorScreen
import com.cameratopdf.ui.editor.EditorViewModel
import com.cameratopdf.ui.export.ExportScreen
import com.cameratopdf.ui.export.ExportViewModel
import com.cameratopdf.ui.home.HomeScreen
import com.cameratopdf.ui.library.LibraryScreen
import com.cameratopdf.ui.library.LibraryViewModel
import com.cameratopdf.ui.ocr.OcrScreen
import com.cameratopdf.ui.ocr.OcrViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Routes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
    const val ARG_DOCUMENT_ID = "documentId"
    const val EDITOR = "editor/{$ARG_DOCUMENT_ID}"
    const val EXPORT = "export/{$ARG_DOCUMENT_ID}"
    const val OCR = "ocr/{$ARG_DOCUMENT_ID}"

    fun editor(id: String) = "editor/$id"
    fun export(id: String) = "export/$id"
    fun ocr(id: String) = "ocr/$id"
}

private fun defaultDocumentTitle(): String =
    "Scan " + SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())

fun editorFactory(container: AppContainer) = viewModelFactory {
    initializer {
        val handle: SavedStateHandle = createSavedStateHandle()
        EditorViewModel(
            repository = container.repository,
            fileStore = container.fileStore,
            processor = container.processor,
            ocrEngine = container.ocrEngine,
            contentResolver = container.contentResolver,
            savedStateHandle = handle
        )
    }
}

fun exportFactory(container: AppContainer) = viewModelFactory {
    initializer {
        val handle: SavedStateHandle = createSavedStateHandle()
        ExportViewModel(
            repository = container.repository,
            exporter = container.pdfExporter,
            contentResolver = container.contentResolver,
            savedStateHandle = handle
        )
    }
}

fun ocrFactory(container: AppContainer) = viewModelFactory {
    initializer {
        val handle: SavedStateHandle = createSavedStateHandle()
        OcrViewModel(
            repository = container.repository,
            ocrEngine = container.ocrEngine,
            savedStateHandle = handle
        )
    }
}

fun libraryFactory(container: AppContainer) = viewModelFactory {
    initializer {
        LibraryViewModel(container.repository)
    }
}

fun settingsFactory(container: AppContainer) = viewModelFactory {
    initializer {
        com.cameratopdf.ui.settings.SettingsViewModel(container.settingsRepository)
    }
}

@androidx.compose.runtime.Composable
fun AppNavHost(container: AppContainer) {
    val navController = rememberNavController()
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    NavHost(navController = navController, startDestination = Routes.HOME) {

        composable(Routes.HOME) {
            HomeScreen(
                onNewScan = {
                    scope.launch {
                        val id = container.repository.createDocument(defaultDocumentTitle())
                        navController.navigate(Routes.editor(id))
                    }
                },
                onOpenLibrary = { navController.navigate(Routes.LIBRARY) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) }
            )
        }

        composable(Routes.SETTINGS) {
            val vm: com.cameratopdf.ui.settings.SettingsViewModel =
                viewModel(factory = settingsFactory(container))
            com.cameratopdf.ui.settings.SettingsScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.LIBRARY) {
            val vm: LibraryViewModel = viewModel(factory = libraryFactory(container))
            LibraryScreen(
                viewModel = vm,
                onOpenDocument = { id -> navController.navigate(Routes.editor(id)) },
                onNewDocument = {
                    scope.launch {
                        val id = container.repository.createDocument(defaultDocumentTitle())
                        navController.navigate(Routes.editor(id))
                    }
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Routes.EDITOR,
            arguments = listOf(navArgument(Routes.ARG_DOCUMENT_ID) { type = NavType.StringType })
        ) {
            val vm: EditorViewModel = viewModel(factory = editorFactory(container))
            EditorScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onExport = { id -> navController.navigate(Routes.export(id)) },
                onOcr = { id -> navController.navigate(Routes.ocr(id)) }
            )
        }

        composable(
            route = Routes.EXPORT,
            arguments = listOf(navArgument(Routes.ARG_DOCUMENT_ID) { type = NavType.StringType })
        ) {
            val vm: ExportViewModel = viewModel(factory = exportFactory(container))
            ExportScreen(viewModel = vm, onBack = { navController.popBackStack() })
        }

        composable(
            route = Routes.OCR,
            arguments = listOf(navArgument(Routes.ARG_DOCUMENT_ID) { type = NavType.StringType })
        ) {
            val vm: OcrViewModel = viewModel(factory = ocrFactory(container))
            OcrScreen(viewModel = vm, onBack = { navController.popBackStack() })
        }
    }
}
