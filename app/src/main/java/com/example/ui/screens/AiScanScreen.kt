package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.util.ComplianceLabels
import com.example.util.EvidencePhotoStorage
import java.io.File
import kotlin.math.min

private const val MAX_BITMAP_DIMENSION_PX = 1600

/**
 * Renders view-space strokes onto a mutable ARGB_8888 copy of [source],
 * accounting for [ContentScale.Fit] letterboxing so marks align with what the user drew.
 */
fun renderAnnotatedBitmap(
    source: Bitmap,
    strokes: List<List<Offset>>,
    canvasSize: IntSize,
    strokeWidthPx: Float = 10f
): Bitmap {
    val safeSource = source.copy(Bitmap.Config.ARGB_8888, true)
    if (strokes.isEmpty() || canvasSize.width <= 0 || canvasSize.height <= 0) {
        return safeSource
    }

    val scale = min(
        canvasSize.width.toFloat() / safeSource.width.toFloat(),
        canvasSize.height.toFloat() / safeSource.height.toFloat()
    )
    if (scale <= 0f) return safeSource

    val drawnWidth = safeSource.width * scale
    val drawnHeight = safeSource.height * scale
    val offsetX = (canvasSize.width - drawnWidth) / 2f
    val offsetY = (canvasSize.height - drawnHeight) / 2f

    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.RED
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = (strokeWidthPx / scale).coerceAtLeast(4f)
    }

    val canvas = AndroidCanvas(safeSource)
    strokes.forEach { stroke ->
        if (stroke.size >= 2) {
            val path = AndroidPath()
            val startX = (stroke.first().x - offsetX) / scale
            val startY = (stroke.first().y - offsetY) / scale
            path.moveTo(startX, startY)
            for (i in 1 until stroke.size) {
                path.lineTo((stroke[i].x - offsetX) / scale, (stroke[i].y - offsetY) / scale)
            }
            canvas.drawPath(path, paint)
        } else if (stroke.size == 1) {
            val px = (stroke[0].x - offsetX) / scale
            val py = (stroke[0].y - offsetY) / scale
            canvas.drawCircle(px, py, paint.strokeWidth / 2f, paint)
        }
    }
    return safeSource
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiScanScreen(
    auditId: Long,
    onBack: () -> Unit,
    onSaveFinding: (
        auditId: Long,
        annotatedBitmap: Bitmap,
        title: String,
        notes: String,
        severity: String,
        deadlineDays: Int,
        onComplete: (Boolean) -> Unit
    ) -> Unit
) {
    val context = LocalContext.current
    var originalBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var strokes by remember { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var findingTitle by remember { mutableStateOf("") }
    var findingNotes by remember { mutableStateOf("") }
    var selectedSeverity by remember { mutableStateOf("High") }
    var selectedDeadlineDays by remember { mutableStateOf(7) }
    var isSaving by remember { mutableStateOf(false) }

    fun loadBitmapFromUri(uri: Uri) {
        loadError = null
        originalBitmap = try {
            val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = true
                    val maxSide = maxOf(info.size.width, info.size.height)
                    if (maxSide > MAX_BITMAP_DIMENSION_PX) {
                        val ratio = MAX_BITMAP_DIMENSION_PX.toFloat() / maxSide.toFloat()
                        decoder.setTargetSize(
                            (info.size.width * ratio).toInt().coerceAtLeast(1),
                            (info.size.height * ratio).toInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                val raw = MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                val maxSide = maxOf(raw.width, raw.height)
                if (maxSide > MAX_BITMAP_DIMENSION_PX) {
                    val ratio = MAX_BITMAP_DIMENSION_PX.toFloat() / maxSide.toFloat()
                    Bitmap.createScaledBitmap(
                        raw,
                        (raw.width * ratio).toInt().coerceAtLeast(1),
                        (raw.height * ratio).toInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    raw
                }
            }
            decoded.copy(Bitmap.Config.ARGB_8888, true)
        } catch (e: Exception) {
            loadError = "Foto konnte nicht geladen werden: ${e.localizedMessage ?: "Unbekannter Fehler"}"
            null
        }
        strokes = emptyList()
        currentStroke = emptyList()
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            loadBitmapFromUri(uri)
        }
    }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val capturedUri = pendingCameraUri
        val tempFile = pendingCameraFile
        if (success && capturedUri != null) {
            loadBitmapFromUri(capturedUri)
        }
        runCatching { tempFile?.delete() }
        pendingCameraUri = null
        pendingCameraFile = null
    }

    fun launchCamera() {
        try {
            val (file, uri) = EvidencePhotoStorage.createTempCameraUri(context)
            pendingCameraFile = file
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (_: Exception) {
            Toast.makeText(
                context,
                context.getString(R.string.detail_camera_start_error),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCamera()
        } else {
            Toast.makeText(
                context,
                context.getString(R.string.detail_camera_permission_needed),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.markup_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                stringResource(R.string.markup_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val hasPermission = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPermission) {
                            launchCamera()
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("photo_markup_camera_button")
                ) {
                    Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.markup_camera))
                }
                OutlinedButton(
                    onClick = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("photo_markup_gallery_button")
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.markup_gallery))
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    val bitmap = originalBitmap
                    if (bitmap != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { canvasSize = it }
                                .pointerInput(bitmap) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            currentStroke = listOf(offset)
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            currentStroke = currentStroke + change.position
                                        },
                                        onDragEnd = {
                                            if (currentStroke.isNotEmpty()) {
                                                strokes = strokes + listOf(currentStroke)
                                                currentStroke = emptyList()
                                            }
                                        },
                                        onDragCancel = {
                                            currentStroke = emptyList()
                                        }
                                    )
                                }
                        ) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "Markiertes Beweisfoto",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(16.dp))
                            )
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val strokeStyle = Stroke(
                                    width = 5.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                                (strokes + listOfNotNull(currentStroke.takeIf { it.isNotEmpty() }))
                                    .forEach { pts ->
                                        if (pts.size >= 2) {
                                            val path = Path().apply {
                                                moveTo(pts[0].x, pts[0].y)
                                                for (i in 1 until pts.size) {
                                                    lineTo(pts[i].x, pts[i].y)
                                                }
                                            }
                                            drawPath(path = path, color = Color.Red, style = strokeStyle)
                                        } else if (pts.size == 1) {
                                            drawCircle(color = Color.Red, radius = 3.dp.toPx(), center = pts[0])
                                        }
                                    }
                            }
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable {
                                    galleryLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                        ) {
                            Icon(
                                imageVector = Icons.Default.AddAPhoto,
                                contentDescription = stringResource(R.string.markup_select_prompt),
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(stringResource(R.string.markup_select_prompt), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            if (loadError != null) {
                Text(
                    text = loadError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (originalBitmap != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (strokes.isNotEmpty()) {
                                strokes = strokes.dropLast(1)
                            }
                            currentStroke = emptyList()
                        },
                        enabled = strokes.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("photo_markup_undo_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.markup_undo))
                    }
                    OutlinedButton(
                        onClick = {
                            strokes = emptyList()
                            currentStroke = emptyList()
                        },
                        enabled = strokes.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("photo_markup_clear_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.markup_clear_all))
                    }
                }
            }

            OutlinedTextField(
                value = findingTitle,
                onValueChange = { findingTitle = it },
                label = { Text(stringResource(R.string.markup_finding_title_label)) },
                placeholder = { Text(stringResource(R.string.markup_finding_title_placeholder)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("photo_markup_title_input")
            )

            OutlinedTextField(
                value = findingNotes,
                onValueChange = { findingNotes = it },
                label = { Text(stringResource(R.string.markup_finding_notes_label)) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3
            )

            Text(
                stringResource(R.string.markup_severity),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Low", "Medium", "High", "Critical").forEach { sev ->
                    FilterChip(
                        selected = selectedSeverity == sev,
                        onClick = { selectedSeverity = sev },
                        label = { Text(ComplianceLabels.severityLabel(sev)) }
                    )
                }
            }

            Text(
                stringResource(R.string.markup_deadline),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1, 3, 7, 14, 30).forEach { days ->
                    FilterChip(
                        selected = selectedDeadlineDays == days,
                        onClick = { selectedDeadlineDays = days },
                        label = { Text(stringResource(R.string.markup_days_short, days)) }
                    )
                }
            }

            Button(
                onClick = {
                    val bitmap = originalBitmap ?: return@Button
                    if (isSaving || findingTitle.isBlank()) return@Button
                    isSaving = true
                    val allStrokes = if (currentStroke.isNotEmpty()) {
                        strokes + listOf(currentStroke)
                    } else {
                        strokes
                    }
                    val annotatedBitmap = renderAnnotatedBitmap(
                        source = bitmap,
                        strokes = allStrokes,
                        canvasSize = canvasSize
                    )
                    onSaveFinding(
                        auditId,
                        annotatedBitmap,
                        findingTitle,
                        findingNotes,
                        selectedSeverity,
                        selectedDeadlineDays
                    ) { success ->
                        isSaving = false
                        if (success) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.markup_save_success),
                                Toast.LENGTH_SHORT
                            ).show()
                            onBack()
                        } else {
                            Toast.makeText(
                                context,
                                context.getString(R.string.markup_save_error),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("photo_markup_save_button"),
                enabled = originalBitmap != null && findingTitle.isNotBlank() && !isSaving
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(Icons.Default.Save, contentDescription = null)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.markup_save_finding), fontWeight = FontWeight.Bold)
            }
        }
    }
}
