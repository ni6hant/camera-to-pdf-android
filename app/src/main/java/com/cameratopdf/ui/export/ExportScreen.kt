package com.cameratopdf.ui.export

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cameratopdf.R
import com.cameratopdf.core.model.PageSizeOption
import com.cameratopdf.core.validation.ExportSettingsValidator
import com.cameratopdf.core.validation.FilenameValidator
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportScreen(viewModel: ExportViewModel, onBack: () -> Unit) {
    val document by viewModel.document.collectAsStateWithLifecycle()
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val sizeEstimate by viewModel.sizeEstimate.collectAsStateWithLifecycle()
    val targetSizeKb by viewModel.targetSizeKb.collectAsStateWithLifecycle()
    val fitting by viewModel.fitting.collectAsStateWithLifecycle()
    val preview by viewModel.preview.collectAsStateWithLifecycle()
    val previewPageIndex by viewModel.previewPageIndex.collectAsStateWithLifecycle()
    val previewLoading by viewModel.previewLoading.collectAsStateWithLifecycle()
    val maxTargetKb by viewModel.maxTargetKb.collectAsStateWithLifecycle()
    val fitNote by viewModel.fitNote.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val createPdf = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) viewModel.export(uri)
    }

    var targetField by remember { mutableStateOf(TextFieldValue("")) }
    LaunchedEffect(targetSizeKb) {
        targetField = TextFieldValue(targetSizeKb?.toString().orEmpty())
    }
    fun applyTargetField() {
        val value = targetField.text.toIntOrNull()
            ?.coerceIn(ExportViewModel.MIN_TARGET_KB, maxTargetKb)
        viewModel.setTargetSizeKb(value)
    }

    var baseName by remember { mutableStateOf(filenameBase(settings.fileName)) }
    LaunchedEffect(settings.fileName) {
        val incoming = filenameBase(settings.fileName)
        if (incoming != baseName) baseName = incoming
    }

    val filenameValid = baseName.isNotBlank() &&
        FilenameValidator.isValid(FilenameValidator.ensurePdfExtension(baseName))
    val exporting = exportState is ExportUiState.Exporting

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.export_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            createPdf.launch(
                                FilenameValidator.ensurePdfExtension(settings.fileName.trim())
                            )
                        },
                        enabled = !exporting && pages.isNotEmpty() && filenameValid &&
                            ExportSettingsValidator.isValid(settings)
                    ) {
                        Text("Export")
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
            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = baseName,
                onValueChange = { raw ->
                    // The extension is fixed: strip any typed ".pdf" and keep
                    // only the base name editable.
                    val cleaned = raw.replace(Regex("(?i)\\.pdf$"), "")
                    baseName = cleaned
                    viewModel.setFileName(FilenameValidator.ensurePdfExtension(cleaned))
                },
                label = { Text(stringResource(R.string.filename_label)) },
                suffix = { Text(".pdf") },
                isError = !filenameValid,
                supportingText = {
                    if (!filenameValid) {
                        Text("Enter a valid file name (letters, digits, spaces, dashes, underscores).")
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))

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

            Text(
                "Image quality: ${settings.quality.jpegQuality}%",
                style = MaterialTheme.typography.titleSmall
            )
            Slider(
                value = settings.quality.sliderValue.toFloat(),
                onValueChange = { viewModel.setQualitySlider(it.roundToInt()) },
                valueRange = 10f..100f,
                steps = 89,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = when (val estimate = sizeEstimate) {
                    is SizeEstimate.Known -> "Exact PDF size: ${formatSize(estimate.bytes)}"
                    SizeEstimate.Calculating -> "Calculating exact size…"
                    SizeEstimate.Unavailable -> "Size could not be calculated."
                    SizeEstimate.Idle -> " "
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(16.dp))

            Text("Fit under target size", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    value = (targetSizeKb ?: minOf(DEFAULT_TARGET_KB, maxTargetKb)).toFloat(),
                    onValueChange = { viewModel.setTargetSizeKb(it.roundToInt()) },
                    valueRange = ExportViewModel.MIN_TARGET_KB.toFloat()..maxTargetKb.toFloat(),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = targetField,
                    onValueChange = { value ->
                        val digits = value.text.filter { it.isDigit() }.take(5)
                        targetField = TextFieldValue(digits, selection = TextRange(digits.length))
                    },
                    label = { Text("KB") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { applyTargetField() }),
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .size(width = 104.dp, height = 64.dp)
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) {
                                targetField = targetField.copy(
                                    selection = TextRange(0, targetField.text.length)
                                )
                            } else {
                                applyTargetField()
                            }
                        }
                )
            }
            Text(
                "Maximum useful target: $maxTargetKb KB (based on the page images).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (targetSizeKb != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (fitting) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(8.dp))
                        Text("Adjusting quality to fit…", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text(
                            fitNote ?: "Target ${targetSizeKb} KB",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { viewModel.setTargetSizeKb(null) }) { Text("Clear") }
                }
            }
            Spacer(Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Output preview",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { viewModel.selectPreviewPage(previewPageIndex - 1) },
                    enabled = previewPageIndex > 0
                ) {
                    Icon(Icons.Filled.KeyboardArrowLeft, contentDescription = "Previous page")
                }
                Text(
                    "${previewPageIndex + 1} / ${pages.size.coerceAtLeast(1)}",
                    style = MaterialTheme.typography.labelLarge
                )
                IconButton(
                    onClick = { viewModel.selectPreviewPage(previewPageIndex + 1) },
                    enabled = previewPageIndex < pages.size - 1
                ) {
                    Icon(Icons.Filled.KeyboardArrowRight, contentDescription = "Next page")
                }
            }
            var zoom by remember { mutableStateOf(1f) }
            var pan by remember { mutableStateOf(Offset.Zero) }
            var viewportSize by remember { mutableStateOf(IntSize.Zero) }
            val latestPreview by rememberUpdatedState(preview)

            // Keeps the page from being panned out of view: translation is
            // bounded by the overflow of the scaled page over the viewport.
            fun clampedPan(candidate: Offset, zoomValue: Float): Offset {
                val bitmap = latestPreview ?: return Offset.Zero
                if (viewportSize.width == 0 || viewportSize.height == 0) return candidate
                val maxX = ((bitmap.width * zoomValue - viewportSize.width) / 2f).coerceAtLeast(0f)
                val maxY = ((bitmap.height * zoomValue - viewportSize.height) / 2f).coerceAtLeast(0f)
                return Offset(
                    candidate.x.coerceIn(-maxX, maxX),
                    candidate.y.coerceIn(-maxY, maxY)
                )
            }

            val previewBusy = previewLoading ||
                sizeEstimate is SizeEstimate.Calculating ||
                fitting
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .onSizeChanged { viewportSize = it }
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    // Self-contained gesture handler: it consumes its own
                    // drags so the parent scroll cannot steal them, and it
                    // does not cancel on already-consumed events the way
                    // detectTransformGestures does.
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var pastSlop = false
                            do {
                                val event = awaitPointerEvent()
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (!pastSlop) {
                                    val zoomMotion = abs(1f - zoomChange) * minOf(size.width, size.height)
                                    val panMotion = panChange.getDistance()
                                    if (zoomMotion > viewConfiguration.touchSlop ||
                                        panMotion > viewConfiguration.touchSlop
                                    ) {
                                        pastSlop = true
                                    }
                                }
                                if (pastSlop) {
                                    if (zoomChange != 1f) {
                                        zoom = (zoom * zoomChange).coerceIn(0.5f, 12f)
                                        pan = clampedPan(pan, zoom)
                                    }
                                    pan = clampedPan(pan + panChange, zoom)
                                    event.changes.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
            ) {
                val current = preview
                if (current != null) {
                    Image(
                        bitmap = remember(current) { current.asImageBitmap() },
                        contentDescription = "PDF page preview",
                        modifier = Modifier
                            .align(Alignment.Center)
                            .graphicsLayer {
                                // True magnification of the rendered page.
                                scaleX = zoom
                                scaleY = zoom
                                translationX = pan.x
                                translationY = pan.y
                            }
                            .alpha(if (previewBusy) 0.35f else 1f)
                            .size(
                                width = with(density) { current.width.toFloat().toDp() },
                                height = with(density) { current.height.toFloat().toDp() }
                            ),
                        contentScale = ContentScale.FillBounds
                    )
                }
                if (previewBusy || current == null) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
            }
            Text(
                "Pinch to zoom (up to 12x), drag to pan.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))
            when (val state = exportState) {
                is ExportUiState.Exporting -> {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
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

private const val DEFAULT_TARGET_KB = 500

/** Removes a trailing .pdf so only the base name is shown in the field. */
private fun filenameBase(name: String): String =
    if (name.endsWith(".pdf", ignoreCase = true)) name.dropLast(4) else name

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
