package com.ni6hant.camera_to_pdf.ui.ocr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ni6hant.camera_to_pdf.R
import com.ni6hant.camera_to_pdf.core.model.OcrStatus
import com.ni6hant.camera_to_pdf.core.model.Page
import com.ni6hant.camera_to_pdf.core.ocr.OcrScript
import com.ni6hant.camera_to_pdf.ui.export.PdfShare

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OcrScreen(viewModel: OcrViewModel, onBack: () -> Unit) {
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val running by viewModel.running.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val selectedScripts by viewModel.selectedScripts.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    val allText = pages.mapNotNull { it.ocrText }.joinToString("\n\n")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ocr_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    TextButton(
                        onClick = { clipboard.setText(AnnotatedString(allText)) },
                        enabled = allText.isNotBlank()
                    ) { Text("Copy all") }
                    TextButton(
                        onClick = { PdfShare.shareText(context, allText) },
                        enabled = allText.isNotBlank()
                    ) { Text(stringResource(R.string.share)) }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(16.dp)
                .fillMaxSize()
        ) {
            Text(
                text = stringResource(R.string.ocr_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Text("Scripts", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OcrScript.entries.forEach { script ->
                    FilterChip(
                        selected = script in selectedScripts,
                        onClick = { viewModel.toggleScript(script) },
                        label = { Text(script.displayName) }
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.ocr_scripts_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { viewModel.runAll() },
                enabled = !running && pages.isNotEmpty() && selectedScripts.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(if (running) "Running…" else "Run OCR Now")
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = viewModel::removeAll,
                    enabled = pages.any { it.ocrText != null || it.ocrStatus != OcrStatus.NONE }
                ) { Text("Remove all OCR") }
            }
            if (running) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = {
                        if (progress.second == 0) 0f
                        else progress.first.toFloat() / progress.second
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "${stringResource(R.string.ocr_running)} ${progress.first}/${progress.second}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(pages, key = { it.id }) { page ->
                    OcrPageCard(
                        page = page,
                        index = pages.indexOf(page) + 1,
                        onRemove = { viewModel.remove(page.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun OcrPageCard(
    page: Page,
    index: Int,
    onRemove: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.page_number, index),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = when (page.ocrStatus) {
                        OcrStatus.NONE -> "Not recognized"
                        OcrStatus.RUNNING -> "Recognizing…"
                        OcrStatus.DONE -> "Done"
                        OcrStatus.EMPTY -> "No text"
                        OcrStatus.FAILED -> "Failed"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(6.dp))
            val text = page.ocrText
            if (text.isNullOrBlank()) {
                Text(
                    text = when (page.ocrStatus) {
                        OcrStatus.EMPTY -> stringResource(R.string.ocr_empty)
                        OcrStatus.FAILED -> stringResource(R.string.ocr_unavailable)
                        OcrStatus.RUNNING -> "Recognizing text…"
                        else -> "No recognized text."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                // Short preview only; full text can be copied or shared.
                val preview = text.lineSequence().take(4).joinToString("\n")
                    .let { if (it.length < text.length) "$it…" else it }
                Text(text = preview, style = MaterialTheme.typography.bodyMedium)
                if (page.ocrLayout == null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.ocr_relayout_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (!text.isNullOrBlank() || page.ocrStatus != OcrStatus.NONE) {
                TextButton(onClick = onRemove) { Text("Remove OCR") }
            }
        }
    }
}
