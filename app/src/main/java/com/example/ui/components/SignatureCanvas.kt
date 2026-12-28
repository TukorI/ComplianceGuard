package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.util.Base64
import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONObject

data class SignaturePoint(val x: Float, val y: Float)
data class SignatureStroke(val points: List<SignaturePoint>)
data class SignatureData(val strokes: List<SignatureStroke>) {
    fun encode(): String {
        val root = JSONObject()
        val strokesJson = JSONArray()
        strokes.forEach { stroke ->
            val pointsJson = JSONArray()
            stroke.points.forEach { point ->
                pointsJson.put(JSONObject().put("x", point.x.toDouble()).put("y", point.y.toDouble()))
            }
            strokesJson.put(pointsJson)
        }
        root.put("strokes", strokesJson)
        return Base64.encodeToString(
            root.toString().toByteArray(StandardCharsets.UTF_8),
            Base64.NO_WRAP
        )
    }
}

@Composable
fun SignaturePad(
    title: String,
    onSignatureCaptured: (SignatureData) -> Unit,
    onClear: () -> Unit
) {
    var paths by remember { mutableStateOf(listOf<Path>()) }
    var currentPath by remember { mutableStateOf(Path()) }
    var strokes by remember { mutableStateOf(listOf<SignatureStroke>()) }
    var currentStroke by remember { mutableStateOf(listOf<SignaturePoint>()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            currentPath = Path().apply { moveTo(offset.x, offset.y) }
                            currentStroke = listOf(SignaturePoint(offset.x, offset.y))
                        },
                        onDrag = { change, _ ->
                            currentPath.lineTo(change.position.x, change.position.y)
                            currentStroke = currentStroke + SignaturePoint(change.position.x, change.position.y)
                            paths = paths + listOf(currentPath)
                        },
                        onDragEnd = {
                            paths = paths + listOf(currentPath)
                            val capturedStrokes = strokes + SignatureStroke(currentStroke)
                            strokes = capturedStrokes
                            currentPath = Path()
                            currentStroke = emptyList()
                            onSignatureCaptured(SignatureData(capturedStrokes))
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                paths.forEach { path ->
                    drawPath(
                        path = path,
                        color = Color.Black,
                        style = Stroke(width = 3.dp.toPx())
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = {
                paths = emptyList()
                strokes = emptyList()
                currentStroke = emptyList()
                currentPath = Path()
                onClear()
            }) {
                Text("Unterschrift löschen")
            }
        }
    }
}
