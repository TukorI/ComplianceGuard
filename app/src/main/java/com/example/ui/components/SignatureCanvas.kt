package com.example.ui.components

import android.util.Base64
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets

data class SignaturePoint(val x: Float, val y: Float)
data class SignatureStroke(val points: List<SignaturePoint>)
data class SignatureData(val strokes: List<SignatureStroke>) {
    fun encode(): String {
        val root = JSONObject()
        val strokesJson = JSONArray()
        strokes.forEach { stroke ->
            if (stroke.points.isNotEmpty()) {
                val pointsJson = JSONArray()
                stroke.points.forEach { point ->
                    pointsJson.put(
                        JSONObject()
                            .put("x", point.x.toDouble())
                            .put("y", point.y.toDouble())
                    )
                }
                strokesJson.put(pointsJson)
            }
        }
        root.put("strokes", strokesJson)
        return Base64.encodeToString(
            root.toString().toByteArray(StandardCharsets.UTF_8),
            Base64.NO_WRAP
        )
    }

    companion object {
        fun decode(encoded: String): SignatureData? {
            if (encoded.isBlank()) return null
            return try {
                val json = String(Base64.decode(encoded, Base64.DEFAULT), StandardCharsets.UTF_8)
                val root = JSONObject(json)
                val strokesJson = root.optJSONArray("strokes") ?: return null
                val parsedStrokes = buildList {
                    for (i in 0 until strokesJson.length()) {
                        val ptsJson = strokesJson.optJSONArray(i) ?: continue
                        val pts = buildList {
                            for (j in 0 until ptsJson.length()) {
                                val p = ptsJson.optJSONObject(j) ?: continue
                                add(SignaturePoint(p.optDouble("x", 0.0).toFloat(), p.optDouble("y", 0.0).toFloat()))
                            }
                        }
                        if (pts.isNotEmpty()) add(SignatureStroke(pts))
                    }
                }
                if (parsedStrokes.isEmpty()) null else SignatureData(parsedStrokes)
            } catch (_: Exception) {
                null
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SignaturePad(
    title: String,
    initialEncodedSignature: String = "",
    onSignatureCaptured: (SignatureData) -> Unit,
    onClear: () -> Unit
) {
    val hostView = LocalView.current
    var strokes by remember(initialEncodedSignature.isEmpty()) {
        mutableStateOf(SignatureData.decode(initialEncodedSignature)?.strokes.orEmpty())
    }
    var currentStroke by remember { mutableStateOf<List<SignaturePoint>>(emptyList()) }
    val inkColor = MaterialTheme.colorScheme.onSurface
    val guideColor = MaterialTheme.colorScheme.outlineVariant
    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
    val isEmpty = strokes.isEmpty() && currentStroke.isEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                .pointerInteropFilter { event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            hostView.parent?.requestDisallowInterceptTouchEvent(true)
                            currentStroke = listOf(SignaturePoint(event.x, event.y))
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            hostView.parent?.requestDisallowInterceptTouchEvent(true)
                            currentStroke = currentStroke + SignaturePoint(event.x, event.y)
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            hostView.parent?.requestDisallowInterceptTouchEvent(false)
                            if (currentStroke.isNotEmpty()) {
                                val capturedStrokes = strokes + SignatureStroke(currentStroke)
                                strokes = capturedStrokes
                                currentStroke = emptyList()
                                onSignatureCaptured(SignatureData(capturedStrokes))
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
                },
            contentAlignment = Alignment.Center
        ) {
            if (isEmpty) {
                Text(
                    text = stringResource(R.string.signature_placeholder),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                )
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val baselineY = size.height * 0.78f
                drawLine(
                    color = guideColor,
                    start = Offset(24.dp.toPx(), baselineY),
                    end = Offset(size.width - 24.dp.toPx(), baselineY),
                    strokeWidth = 1.dp.toPx()
                )
                val style = Stroke(
                    width = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
                val allStrokes = if (currentStroke.isNotEmpty()) {
                    strokes + SignatureStroke(currentStroke)
                } else {
                    strokes
                }
                allStrokes.forEach { stroke ->
                    val pts = stroke.points
                    if (pts.size >= 2) {
                        val path = Path().apply {
                            moveTo(pts[0].x, pts[0].y)
                            for (i in 1 until pts.size) {
                                lineTo(pts[i].x, pts[i].y)
                            }
                        }
                        drawPath(path = path, color = inkColor, style = style)
                    } else if (pts.size == 1) {
                        drawCircle(color = inkColor, radius = 1.5.dp.toPx(), center = Offset(pts[0].x, pts[0].y))
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(
                onClick = {
                    strokes = emptyList()
                    currentStroke = emptyList()
                    onClear()
                },
                enabled = !isEmpty
            ) {
                Text(stringResource(R.string.signature_clear))
            }
        }
    }
}

@Composable
fun SignaturePreview(
    title: String,
    encodedSignature: String
) {
    val signature = remember(encodedSignature) { SignatureData.decode(encodedSignature) }
    val inkColor = MaterialTheme.colorScheme.onSurface
    val guideColor = MaterialTheme.colorScheme.outlineVariant
    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, borderColor, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (signature == null) {
                Text(
                    text = stringResource(R.string.signature_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val allPts = signature.strokes.flatMap { it.points }
                    val minX = allPts.minOfOrNull { it.x } ?: 0f
                    val maxX = allPts.maxOfOrNull { it.x } ?: 1f
                    val minY = allPts.minOfOrNull { it.y } ?: 0f
                    val maxY = allPts.maxOfOrNull { it.y } ?: 1f
                    val spanX = (maxX - minX).coerceAtLeast(1f)
                    val spanY = (maxY - minY).coerceAtLeast(1f)
                    val pad = 16.dp.toPx()
                    val availW = (size.width - 2 * pad).coerceAtLeast(1f)
                    val availH = (size.height - 2 * pad).coerceAtLeast(1f)
                    val scale = minOf(availW / spanX, availH / spanY)
                    val offsetX = (size.width - spanX * scale) / 2f - minX * scale
                    val offsetY = (size.height - spanY * scale) / 2f - minY * scale

                    drawLine(
                        color = guideColor,
                        start = Offset(20.dp.toPx(), size.height * 0.8f),
                        end = Offset(size.width - 20.dp.toPx(), size.height * 0.8f),
                        strokeWidth = 1.dp.toPx()
                    )

                    val style = Stroke(
                        width = 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                    signature.strokes.forEach { stroke ->
                        val pts = stroke.points
                        if (pts.size >= 2) {
                            val path = Path().apply {
                                moveTo(pts[0].x * scale + offsetX, pts[0].y * scale + offsetY)
                                for (i in 1 until pts.size) {
                                    lineTo(pts[i].x * scale + offsetX, pts[i].y * scale + offsetY)
                                }
                            }
                            drawPath(path = path, color = inkColor, style = style)
                        } else if (pts.size == 1) {
                            drawCircle(
                                color = inkColor,
                                radius = 1.5.dp.toPx(),
                                center = Offset(pts[0].x * scale + offsetX, pts[0].y * scale + offsetY)
                            )
                        }
                    }
                }
            }
        }
    }
}
