package com.ni6hant.camera_to_pdf.ui.editor

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ni6hant.camera_to_pdf.R
import com.ni6hant.camera_to_pdf.core.model.EnhancementMode
import com.ni6hant.camera_to_pdf.core.model.Page
import com.ni6hant.camera_to_pdf.core.model.Quad
import com.ni6hant.camera_to_pdf.core.validation.RotationMapping
import com.ni6hant.camera_to_pdf.processing.Bitmaps
import com.ni6hant.camera_to_pdf.ui.components.ConfirmDialog
import com.ni6hant.camera_to_pdf.ui.components.CornerLoupeOverlay
import com.ni6hant.camera_to_pdf.ui.components.CropOverlay
import com.ni6hant.camera_to_pdf.ui.components.FileImage
import com.ni6hant.camera_to_pdf.ui.components.LoupeSpec
import com.ni6hant.camera_to_pdf.ui.components.RenameDialog
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    onExport: (String) -> Unit,
    onOcr: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }
    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }

    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.onImagesPicked(uris)
    }

    // Hand capture to the device camera app; the result flows through the
    // same staging -> detection -> review path as gallery imports.
    val context = LocalContext.current
    var pendingSystemCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingSystemCameraFile by remember { mutableStateOf<File?>(null) }
    val takeSystemPhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingSystemCameraUri
        val file = pendingSystemCameraFile
        pendingSystemCameraUri = null
        pendingSystemCameraFile = null
        if (success && uri != null) {
            viewModel.onImagesPicked(listOf(uri))
        } else {
            file?.delete()
        }
    }
    val launchSystemCamera = {
        val dir = File(context.cacheDir, "captures").apply { mkdirs() }
        val file = File(dir, "sys_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingSystemCameraUri = uri
        pendingSystemCameraFile = file
        takeSystemPhoto.launch(uri)
    }

    if (state.pending.isNotEmpty()) {
        MultiPageReview(
            pending = state.pending,
            selectedIndex = state.selectedPending,
            snackbarHostState = snackbarHostState,
            onSelect = viewModel::selectPending,
            onMove = viewModel::movePending,
            onQuadChange = viewModel::onQuadChange,
            onEnhancement = viewModel::onEnhancementSelected,
            onRotation = viewModel::onRotationChanged,
            onReset = viewModel::onResetCrop,
            onAutoDetect = viewModel::onAutoDetect,
            onCancelDetect = viewModel::onCancelAutoDetect,
            onRemove = viewModel::removePending,
            onAddCamera = launchSystemCamera,
            onAddImages = {
                pickImages.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onClose = viewModel::finishReview
        )
        return
    }

    var showRename by remember { mutableStateOf(false) }
    var showDeleteDocument by remember { mutableStateOf(false) }
    var pageToDelete by remember { mutableStateOf<Page?>(null) }
    var showAddMenu by remember { mutableStateOf(false) }
    var showDocMenu by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.document?.title ?: stringResource(R.string.editor_title),
                        maxLines = 1
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onOcr(viewModel.documentId) },
                        enabled = state.pages.isNotEmpty()
                    ) {
                        Icon(Icons.Filled.List, contentDescription = stringResource(R.string.ocr_title))
                    }
                    IconButton(onClick = { showRename = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.rename))
                    }
                    Box {
                        IconButton(onClick = { showDocMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more_actions))
                        }
                        DropdownMenu(expanded = showDocMenu, onDismissRequest = { showDocMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.export_pdf)) },
                                enabled = state.pages.isNotEmpty(),
                                onClick = {
                                    showDocMenu = false
                                    onExport(viewModel.documentId)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.delete)) },
                                onClick = {
                                    showDocMenu = false
                                    showDeleteDocument = true
                                }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (state.pages.isNotEmpty()) {
                Surface(tonalElevation = 3.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = pluralStringResource(R.plurals.page_count, state.pages.size, state.pages.size),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { onOcr(viewModel.documentId) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                        ) {
                            Text(stringResource(R.string.run_ocr))
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { onExport(viewModel.documentId) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                        ) {
                            Text(stringResource(R.string.export_pdf))
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            if (state.importing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = "Preparing images… ${state.importRemaining} remaining",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
            if (state.pages.isEmpty()) {
                EmptyPages(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    onSystemCamera = launchSystemCamera,
                    onImport = {
                        pickImages.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                )
            } else {
                androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                    columns = androidx.compose.foundation.lazy.grid.GridCells.Adaptive(150.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(state.pages.size, key = { state.pages[it].id }) { index ->
                        val page = state.pages[index]
                        PageCard(
                            page = page,
                            index = index,
                            canMoveEarlier = index > 0,
                            canMoveLater = index < state.pages.size - 1,
                            onRotateLeft = { viewModel.rotatePage(page.id, -90f) },
                            onRotateRight = { viewModel.rotatePage(page.id, 90f) },
                            onMoveEarlier = { viewModel.movePage(page.id, -1) },
                            onMoveLater = { viewModel.movePage(page.id, 1) },
                            onDuplicate = { viewModel.duplicatePage(page.id) },
                            onDelete = { pageToDelete = page }
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { showAddMenu = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.add_page))
                    }
                    DropdownMenu(expanded = showAddMenu, onDismissRequest = { showAddMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.system_camera)) },
                            onClick = {
                                showAddMenu = false
                                launchSystemCamera()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.import_images)) },
                            onClick = {
                                showAddMenu = false
                                pickImages.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    if (showRename) {
        RenameDialog(
            initialName = state.document?.title.orEmpty(),
            onConfirm = {
                viewModel.renameDocument(it)
                showRename = false
            },
            onDismiss = { showRename = false }
        )
    }
    if (showDeleteDocument) {
        ConfirmDialog(
            title = stringResource(R.string.delete_document_title),
            message = stringResource(R.string.delete_document_message),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = {
                showDeleteDocument = false
                viewModel.deleteDocument()
            },
            onDismiss = { showDeleteDocument = false }
        )
    }
    pageToDelete?.let { page ->
        ConfirmDialog(
            title = stringResource(R.string.delete_page_title),
            message = stringResource(R.string.delete_page_message),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = {
                pageToDelete = null
                viewModel.deletePage(page.id)
            },
            onDismiss = { pageToDelete = null }
        )
    }
}

// ---------------------------------------------------------------- review

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MultiPageReview(
    pending: List<PendingPage>,
    selectedIndex: Int,
    snackbarHostState: SnackbarHostState,
    onSelect: (Int) -> Unit,
    onMove: (Int) -> Unit,
    onQuadChange: (Quad) -> Unit,
    onEnhancement: (EnhancementMode) -> Unit,
    onRotation: (Float) -> Unit,
    onReset: () -> Unit,
    onAutoDetect: () -> Unit,
    onCancelDetect: () -> Unit,
    onRemove: (String) -> Unit,
    onAddCamera: () -> Unit,
    onAddImages: () -> Unit,
    onClose: () -> Unit
) {
    if (pending.isEmpty()) return
    val index = selectedIndex.coerceIn(0, pending.size - 1)
    val page = pending[index]
    var showResult by remember(page.pageId) { mutableStateOf(false) }
    var addMenuOpen by remember { mutableStateOf(false) }
    var loupeSpec by remember { mutableStateOf<LoupeSpec?>(null) }
    var cropOrigin by remember { mutableStateOf(Offset.Zero) }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    val previewImage = remember(page.preview) { page.preview?.asImageBitmap() }
    val rotationText = String.format(java.util.Locale.US, "%.1f°", page.rotationDegrees)
    val committing = pending.count { !it.committed && !it.failed }
    val ready = committing == 0

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Pages (${index + 1}/${pending.size})")
                        if (!ready) {
                            Text(
                                "Processing ${pending.size - committing}/${pending.size}…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onClose, enabled = ready) {
                        Icon(Icons.Filled.Close, contentDescription = "Done")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .onGloballyPositioned { rootOrigin = it.positionInRoot() }
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(pending, key = { _, p -> p.pageId }) { itemIndex, item ->
                        val thumbSource = item.stripPreview ?: item.sourcePreview
                        val thumb = remember(thumbSource) { thumbSource.asImageBitmap() }
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    width = if (itemIndex == index) 2.dp else 1.dp,
                                    color = if (itemIndex == index) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { onSelect(itemIndex) }
                        ) {
                            Image(
                                bitmap = thumb,
                                contentDescription = "Page ${itemIndex + 1}",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit
                            )
                            if (item.processing || item.detecting) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0x66000000)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(2.dp)
                                    .align(Alignment.TopStart)
                            ) {
                                Text(
                                    "${itemIndex + 1}",
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xCC000000))
                                    .clickable { onRemove(item.pageId) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "Remove page",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                    item {
                        Box {
                            Box(
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable { addMenuOpen = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "Add page")
                            }
                            DropdownMenu(
                                expanded = addMenuOpen,
                                onDismissRequest = { addMenuOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.system_camera)) },
                                    onClick = { addMenuOpen = false; onAddCamera() }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.import_images)) },
                                    onClick = { addMenuOpen = false; onAddImages() }
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { onMove(-1) }, enabled = index > 0) {
                        Text("Move earlier")
                    }
                    TextButton(onClick = { onMove(1) }, enabled = index < pending.size - 1) {
                        Text("Move later")
                    }
                    Spacer(Modifier.weight(1f))
                    if (page.processing) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Saving…", style = MaterialTheme.typography.bodySmall)
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .onGloballyPositioned { cropOrigin = it.positionInRoot() - rootOrigin }
                ) {
                    if (showResult) {
                        if (previewImage != null) {
                            Image(
                                bitmap = previewImage,
                                contentDescription = "Enhanced preview",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp),
                                contentScale = ContentScale.Fit
                            )
                        } else {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }
                        OutlinedButton(
                            onClick = { showResult = false },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(8.dp)
                        ) {
                            Text("Adjust crop")
                        }
                    } else {
                        // The quad is expressed in rotated space, so the editor
                        // displays the rotated image.
                        val cropBitmap = remember(page.sourcePreview, page.rotationDegrees) {
                            val normalized = RotationMapping.normalized(page.rotationDegrees)
                            if (normalized == 0f) {
                                page.sourcePreview
                            } else {
                                Bitmaps.rotate(
                                    page.sourcePreview.copy(Bitmap.Config.ARGB_8888, false),
                                    normalized
                                )
                            }
                        }
                        CropOverlay(
                            bitmap = cropBitmap,
                            quad = page.quad,
                            onQuadChange = onQuadChange,
                            onLoupeChanged = { loupeSpec = it },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp, vertical = 8.dp)
                        )
                    }

                    if (page.detecting) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(Color(0x99000000))
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = Color.White)
                                Spacer(Modifier.height(12.dp))
                                Text("Detecting page edges…", color = Color.White)
                                TextButton(onClick = onCancelDetect) {
                                    Text(stringResource(R.string.cancel), color = Color.White)
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { onRotation(page.rotationDegrees - 90f); showResult = true }) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "Rotate 90° left",
                            modifier = Modifier.graphicsLayer { scaleX = -1f }
                        )
                    }
                    Spacer(Modifier.width(24.dp))
                    IconButton(onClick = { onRotation(page.rotationDegrees + 90f); showResult = true }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Rotate 90° right")
                    }
                }
                Text(
                    text = if (page.detected) {
                        stringResource(R.string.detected_ok)
                    } else {
                        stringResource(R.string.detected_none)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EnhancementMode.entries.forEach { mode ->
                        FilterChip(
                            selected = page.enhancement == mode,
                            onClick = {
                                onEnhancement(mode)
                                showResult = true
                            },
                            label = { Text(enhancementLabel(mode)) }
                        )
                    }
                }
                Surface(
                    tonalElevation = 2.dp,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Rotation", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.weight(1f))
                            Text(rotationText, style = MaterialTheme.typography.titleSmall)
                        }
                        Slider(
                            value = page.rotationDegrees.coerceIn(-45f, 45f),
                            onValueChange = {
                                onRotation(it)
                                showResult = true
                            },
                            valueRange = -45f..45f,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            RotationStepButton("-1°") { onRotation(page.rotationDegrees - 1f); showResult = true }
                            RotationStepButton("-0.1°") { onRotation(page.rotationDegrees - 0.1f); showResult = true }
                            RotationStepButton("+0.1°") { onRotation(page.rotationDegrees + 0.1f); showResult = true }
                            RotationStepButton("+1°") { onRotation(page.rotationDegrees + 1f); showResult = true }
                            RotationStepButton("Reset") { onRotation(0f); showResult = true }
                        }
                    }
                }
                Row(modifier = Modifier.padding(horizontal = 8.dp)) {
                    TextButton(onClick = onReset) { Text(stringResource(R.string.crop_reset)) }
                    TextButton(onClick = onAutoDetect) { Text(stringResource(R.string.crop_auto_detect)) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onClose, enabled = ready) { Text("Done") }
                }
            }
            CornerLoupeOverlay(
                spec = loupeSpec,
                origin = cropOrigin,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

// ------------------------------------------------------------- editor bits

@Composable
private fun EmptyPages(
    modifier: Modifier = Modifier,
    onSystemCamera: () -> Unit,
    onImport: () -> Unit
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Filled.List,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.empty_pages),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onSystemCamera, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.system_camera))
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.import_images))
        }
    }
}

@Composable
private fun PageCard(
    page: Page,
    index: Int,
    canMoveEarlier: Boolean,
    canMoveLater: Boolean,
    onRotateLeft: () -> Unit,
    onRotateRight: () -> Unit,
    onMoveEarlier: () -> Unit,
    onMoveLater: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Card {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                FileImage(
                    path = page.thumbnailPath,
                    contentDescription = "Page ${index + 1}",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp),
                    maxDimension = 480
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(6.dp)
                        .align(Alignment.TopStart)
                ) {
                    Text(
                        text = "${index + 1}",
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                Box(modifier = Modifier.align(Alignment.TopEnd)) {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more_actions))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.rotate_left)) }, onClick = { menuOpen = false; onRotateLeft() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.rotate_right)) }, onClick = { menuOpen = false; onRotateRight() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.move_left)) }, enabled = canMoveEarlier, onClick = { menuOpen = false; onMoveEarlier() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.move_right)) }, enabled = canMoveLater, onClick = { menuOpen = false; onMoveLater() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.duplicate_page)) }, onClick = { menuOpen = false; onDuplicate() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = { menuOpen = false; onDelete() })
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onRotateLeft) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.rotate_left))
                }
                IconButton(onClick = onRotateRight) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.rotate_right))
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
                }
            }
        }
    }
}

@Composable
private fun RotationStepButton(label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier.height(34.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun enhancementLabel(mode: EnhancementMode): String = when (mode) {
    EnhancementMode.ORIGINAL -> stringResource(R.string.enhancement_original)
    EnhancementMode.GRAYSCALE -> stringResource(R.string.enhancement_grayscale)
    EnhancementMode.DOCUMENT -> stringResource(R.string.enhancement_document)
}
