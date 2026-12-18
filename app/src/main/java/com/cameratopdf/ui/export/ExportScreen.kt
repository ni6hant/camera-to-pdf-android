package com.cameratopdf.ui.export

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cameratopdf.R
import com.cameratopdf.core.model.PageSizeOption
import com.cameratopdf.core.model.QualityPreset
import com.cameratopdf.core.validation.ExportSettingsValidator
import com.cameratopdf.core.validation.FilenameValidator
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportScreen(viewModel: ExportViewModel, onBack: () -> Unit) {
    val document by viewModel.document.collectAsStateWithLifecycle()
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val createPdf = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) viewModel.export(uri)
    }

    val filenameValid = FilenameValidator.isValid(settings.fileName)
    val exporting = exportState is ExportUiState.Exporting

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.export_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(16.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = document?.title ?: stringResource(R.string.editor_title),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = pluralStringResource(R.plurals.page_count, pages.size, pages.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))

            Text("Page size", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = settings.pageSize == PageSizeOption.FIT_IMAGE,
                    onClick = { viewModel.setPageSize(PageSizeOption.FIT_IMAGE) },
                    label = { Text(stringResource(R.string.page_size_fit)) }
                )
                FilterChip(
                    selected = settings.pageSize == PageSizeOption.A4,
                    onClick = { viewModel.setPageSize(PageSizeOption.A4) },
                    label = { Text(stringResource(R.string.page_size_a4)) }
                )
                FilterChip(
                    selected = settings.pageSize == PageSizeOption.LETTER,
                    onClick = { viewModel.setPageSize(PageSizeOption.LETTER) },
                    label = { Text(stringResource(R.string.page_size_letter)) }
                )
            }
            Spacer(Modifier.height(16.dp))

            Text("Quality", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = settings.quality == QualityPreset.SMALLER,
                    onClick = { viewModel.setQuality(QualityPreset.SMALLER) },
                    label = { Text(stringResource(R.string.quality_smaller)) }
                )
                FilterChip(
                    selected = settings.quality == QualityPreset.BALANCED,
                    onClick = { viewModel.setQuality(QualityPreset.BALANCED) },
                    label = { Text(stringResource(R.string.quality_balanced)) }
                )
                FilterChip(
                    selected = settings.quality == QualityPreset.HIGHER,
                    onClick = { viewModel.setQuality(QualityPreset.HIGHER) },
                    label = { Text(stringResource(R.string.quality_higher)) }
                )
            }
            Text(
                text = "Max long edge ${settings.quality.maxDimensionPx}px, JPEG ${settings.quality.jpegQuality}%",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = settings.fileName,
                onValueChange = viewModel::setFileName,
                label = { Text(stringResource(R.string.filename_label)) },
                isError = !filenameValid,
                supportingText = {
                    if (!filenameValid) {
                        Text("Enter a valid file name (letters, digits, spaces, dashes, underscores).")
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(20.dp))

            Button(
                onClick = {
                    createPdf.launch(FilenameValidator.ensurePdfExtension(settings.fileName.trim()))
                },
                enabled = !exporting && pages.isNotEmpty() && filenameValid &&
                    ExportSettingsValidator.isValid(settings),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text("Choose location and export")
            }

            Spacer(Modifier.height(20.dp))
            when (val state = exportState) {
                is ExportUiState.Exporting -> {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(
                            text = "${stringResource(R.string.export_progress)} ${(state.progress * 100).toInt()}%",
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = viewModel::cancelExport) {
                            Text(stringResource(R.string.cancel))
                        }
                    }
                }

                is ExportUiState.Success -> {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                stringResource(R.string.export_success),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(state.fileName, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                formatSize(state.sizeBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { PdfShare.openPdf(context, state.uri) }) {
                                    Text(stringResource(R.string.open))
                                }
                                Button(onClick = {
                                    scope.launch {
                                        PdfShare.sharePdf(context, state.uri, state.fileName)
                                    }
                                }) {
                                    Text(stringResource(R.string.share))
                                }
                            }
                        }
                    }
                }

                is ExportUiState.Failed -> {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                stringResource(R.string.export_failed),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            Text(state.message, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                ExportUiState.Idle -> Unit
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
