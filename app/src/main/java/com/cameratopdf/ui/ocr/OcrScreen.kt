package com.cameratopdf.ui.ocr

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import com.cameratopdf.R
import com.cameratopdf.core.model.OcrStatus
import com.cameratopdf.core.model.Page
import com.cameratopdf.core.ocr.OcrScript
import com.cameratopdf.ui.export.PdfShare

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrScreen(viewModel: OcrViewModel, onBack: () -> Unit) {
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val running by viewModel.running.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val scriptOverride by viewModel.scriptOverride.collectAsStateWithLifecycle()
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
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = scriptOverride == null,
                    onClick = { viewModel.setScriptOverride(null) },
                    label = { Text("Auto") }
                )
                OcrScript.entries.forEach { script ->
                    FilterChip(
                        selected = scriptOverride == script,
                        onClick = { viewModel.setScriptOverride(script) },
                        label = { Text(script.displayName) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = viewModel::runAll, enabled = !running && pages.isNotEmpty()) {
                    Text(stringResource(R.string.run_ocr))
                }
                TextButton(
                    onClick = { clipboard.setText(AnnotatedString(allText)) },
                    enabled = allText.isNotBlank()
                ) { Text(stringResource(R.string.copy) + " all") }
                TextButton(
                    onClick = { PdfShare.shareText(context, allText) },
                    enabled = allText.isNotBlank()
                ) { Text(stringResource(R.string.share) + " all") }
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
                        onCopy = { text ->
                            clipboard.setText(AnnotatedString(text))
                        },
                        onShare = { text -> PdfShare.shareText(context, text) },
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
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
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
                val status = when (page.ocrStatus) {
                    OcrStatus.NONE -> "Not recognized"
                    OcrStatus.RUNNING -> "Recognizing…"
                    OcrStatus.DONE -> "Done"
                    OcrStatus.EMPTY -> "No text"
                    OcrStatus.FAILED -> "Failed"
                }
                Text(
                    text = status,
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
                        else -> "Run OCR to extract text from this page."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(text = text, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onCopy(text) }) { Text(stringResource(R.string.copy)) }
                    TextButton(onClick = { onShare(text) }) { Text(stringResource(R.string.share)) }
                    TextButton(onClick = onRemove) { Text("Remove OCR") }
                }
            }
            if (text.isNullOrBlank() && page.ocrStatus != OcrStatus.NONE) {
                TextButton(onClick = onRemove) { Text("Remove OCR") }
            }
        }
    }
}
