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
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.util.ComplianceLabels
import com.example.util.EvidencePhotoStorage
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

private const val MAX_BITMAP_DIMENSION_PX = 1600

/**
 * Renders normalized [0..1] strokes onto a mutable ARGB_8888 copy of [source]
 * so annotations stay aligned across screen rotations and aspect ratios.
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

private fun encodeStrokes(strokes: List<List<Offset>>): String {
    if (strokes.isEmpty()) return ""
    val root = JSONArray()
    strokes.forEach { stroke ->
        val pts = JSONArray()
        stroke.forEach { pt ->
            pts.put(JSONArray().put(pt.x.toDouble()).put(pt.y.toDouble()))
        }
        root.put(pts)
    }
    return root.toString()
}

private fun decodeStrokes(raw: String): List<List<Offset>> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val root = JSONArray(raw)
        buildList {
            for (i in 0 until root.length()) {
                val pts = root.optJSONArray(i) ?: continue
                val stroke = buildList {
                    for (j in 0 until pts.length()) {
                        val pt = pts.optJSONArray(j) ?: continue
                        add(Offset(pt.optDouble(0, 0.0).toFloat(), pt.optDouble(1, 0.0).toFloat()))
                    }
                }
                if (stroke.isNotEmpty()) add(stroke)
            }
        }
    }.getOrDefault(emptyList())
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun PhotoMarkupScreen(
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
    val hostView = LocalView.current

    var cachedPhotoPath by rememberSaveable { mutableStateOf("") }
    var strokesJson by rememberSaveable { mutableStateOf("") }
    var findingTitle by rememberSaveable { mutableStateOf("") }
    var findingNotes by rememberSaveable { mutableStateOf("") }
    var selectedSeverity by rememberSaveable { mutableStateOf("High") }
    var selectedDeadlineDays by rememberSaveable { mutableIntStateOf(7) }
    var pendingCameraPath by rememberSaveable { mutableStateOf("") }
    var pendingCameraUriStr by rememberSaveable { mutableStateOf("") }

    var originalBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var strokes by remember { mutableStateOf(decodeStrokes(strokesJson)) }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var isSaving by remember { mutableStateOf(false) }

    fun decodeScaled(uri: Uri): Bitmap {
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
        return decoded.copy(Bitmap.Config.ARGB_8888, true)
    }

    // Restore bitmap from cache path after configuration changes (rotation)
    LaunchedEffect(cachedPhotoPath) {
        if (cachedPhotoPath.isNotBlank() && originalBitmap == null) {
            val file = File(cachedPhotoPath)
            if (file.exists()) {
                originalBitmap = runCatching { decodeScaled(Uri.fromFile(file)) }.getOrNull()
            }
        }
    }

    fun loadAndCachePhoto(uri: Uri) {
        loadError = null
        try {
            val bitmap = decodeScaled(uri)
            val tmpDir = File(context.cacheDir, "camera").apply { mkdirs() }
            if (cachedPhotoPath.isNotBlank()) {
                runCatching { File(cachedPhotoPath).delete() }
            }
            val tmpFile = File(tmpDir, "markup_draft_${auditId}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(tmpFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            cachedPhotoPath = tmpFile.absolutePath
            originalBitmap = bitmap
            strokes = emptyList()
            strokesJson = ""
            currentStroke = emptyList()
        } catch (e: Exception) {
            loadError = context.getString(R.string.markup_load_error, e.localizedMessage ?: "?")
            originalBitmap = null
        }
    }

    fun updateStrokes(next: List<List<Offset>>) {
        strokes = next
        strokesJson = encodeStrokes(next)
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            loadAndCachePhoto(uri)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val tempFile = pendingCameraPath.takeIf { it.isNotBlank() }?.let(::File)
        val capturedUri = pendingCameraUriStr.takeIf { it.isNotBlank() }?.let(Uri::parse)
        if (success && capturedUri != null) {
            loadAndCachePhoto(capturedUri)
        }
        runCatching { tempFile?.delete() }
        pendingCameraPath = ""
        pendingCameraUriStr = ""
    }

    fun launchCamera() {
        try {
            val (file, uri) = EvidencePhotoStorage.createTempCameraUri(context)
            pendingCameraPath = file.absolutePath
            pendingCameraUriStr = uri.toString()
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

    // Convert normalized [0..1] strokes to view coordinates when drawing or exporting
    fun denormalize(normalized: List<List<Offset>>, size: IntSize): List<List<Offset>> {
        if (size.width <= 0 || size.height <= 0) return emptyList()
        return normalized.map { stroke ->
            stroke.map { pt -> Offset(pt.x * size.width, pt.y * size.height) }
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
                                .pointerInteropFilter { event ->
                                    val w = canvasSize.width.toFloat()
                                    val h = canvasSize.height.toFloat()
                                    if (w <= 0f || h <= 0f) return@pointerInteropFilter false
                                    val normPt = Offset(
                                        (event.x / w).coerceIn(0f, 1f),
                                        (event.y / h).coerceIn(0f, 1f)
                                    )
                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_DOWN -> {
                                            hostView.parent?.requestDisallowInterceptTouchEvent(true)
                                            currentStroke = listOf(normPt)
                                            true
                                        }
                                        MotionEvent.ACTION_MOVE -> {
                                            hostView.parent?.requestDisallowInterceptTouchEvent(true)
                                            currentStroke = currentStroke + normPt
                                            true
                                        }
                                        MotionEvent.ACTION_UP -> {
                                            hostView.parent?.requestDisallowInterceptTouchEvent(false)
                                            if (currentStroke.isNotEmpty()) {
                                                updateStrokes(strokes + listOf(currentStroke))
                                                currentStroke = emptyList()
                                            }
                                            true
                                        }
                                        MotionEvent.ACTION_CANCEL -> {
                                            hostView.parent?.requestDisallowInterceptTouchEvent(false)
                                            currentStroke = emptyList()
                                            true
                                        }
                                        else -> false
                                    }
                                }
                        ) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = stringResource(R.string.markup_photo_desc),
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
                                    .forEach { normPts ->
                                        if (normPts.size >= 2) {
                                            val path = Path().apply {
                                                moveTo(normPts[0].x * size.width, normPts[0].y * size.height)
                                                for (i in 1 until normPts.size) {
                                                    lineTo(normPts[i].x * size.width, normPts[i].y * size.height)
                                                }
                                            }
                                            drawPath(path = path, color = Color.Red, style = strokeStyle)
                                        } else if (normPts.size == 1) {
                                            drawCircle(
                                                color = Color.Red,
                                                radius = 3.dp.toPx(),
                                                center = Offset(normPts[0].x * size.width, normPts[0].y * size.height)
                                            )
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
                                updateStrokes(strokes.dropLast(1))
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
                            updateStrokes(emptyList())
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
                    val allNormalized = if (currentStroke.isNotEmpty()) {
                        strokes + listOf(currentStroke)
                    } else {
                        strokes
                    }
                    val viewStrokes = denormalize(allNormalized, canvasSize)
                    val annotatedBitmap = renderAnnotatedBitmap(
                        source = bitmap,
                        strokes = viewStrokes,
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
                            if (cachedPhotoPath.isNotBlank()) {
                                runCatching { File(cachedPhotoPath).delete() }
                                cachedPhotoPath = ""
                            }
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
