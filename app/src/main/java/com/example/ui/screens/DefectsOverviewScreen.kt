package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.data.AuditEntity
import com.example.data.ChecklistItemEntity
import com.example.ui.components.PhotoPreviewDialog
import com.example.ui.theme.StatusFailed
import com.example.ui.theme.StatusPassed
import com.example.ui.theme.StatusWarning
import com.example.util.ComplianceLabels
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

private const val MILLIS_PER_DAY = 86_400_000L

data class DefectEntry(
    val item: ChecklistItemEntity,
    val audit: AuditEntity,
    val dueAtMillis: Long,
    val daysRemaining: Long
)

internal fun buildSortedDefects(
    audits: List<AuditEntity>,
    failedItems: List<ChecklistItemEntity>,
    nowMillis: Long = System.currentTimeMillis()
): List<DefectEntry> {
    val auditsById = audits.associateBy { it.id }
    return failedItems.mapNotNull { item ->
        val audit = auditsById[item.auditId] ?: return@mapNotNull null
        val baseTime = if (item.createdAt > 0L) item.createdAt else audit.createdAt
        val dueAt = baseTime + (item.deadlineDays.coerceAtLeast(0) * MILLIS_PER_DAY)
        val remainingMs = dueAt - nowMillis
        val daysRemaining = ceil(remainingMs.toDouble() / MILLIS_PER_DAY.toDouble()).toLong()
        DefectEntry(
            item = item,
            audit = audit,
            dueAtMillis = dueAt,
            daysRemaining = daysRemaining
        )
    }.sortedWith(compareBy<DefectEntry> { it.dueAtMillis }.thenByDescending { severityRank(it.item.severity) })
}

private fun severityRank(severity: String): Int = when (severity) {
    "Critical" -> 4
    "High" -> 3
    "Medium" -> 2
    "Low" -> 1
    else -> 0
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DefectsOverviewScreen(
    audits: List<AuditEntity>,
    failedItems: List<ChecklistItemEntity>,
    onBack: () -> Unit,
    onOpenAudit: (Long) -> Unit
) {
    val defects = remember(audits, failedItems) {
        buildSortedDefects(audits, failedItems)
    }
    val dateFormat = remember { SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()) }
    val overdueCount = defects.count { it.daysRemaining < 0 }
    var previewDefect by remember { mutableStateOf<DefectEntry?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.defects_title), fontWeight = FontWeight.Bold)
                        Text(
                            if (defects.isEmpty()) stringResource(R.string.defects_none_subtitle)
                            else stringResource(R.string.defects_count_subtitle, defects.size, overdueCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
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
        if (defects.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = StatusPassed,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.defects_empty_body),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                items(defects, key = { it.item.id }) { entry ->
                    val isOverdue = entry.daysRemaining < 0
                    val isDueSoon = entry.daysRemaining in 0..3
                    val badgeColor = when {
                        isOverdue -> StatusFailed
                        isDueSoon -> StatusWarning
                        else -> MaterialTheme.colorScheme.primary
                    }
                    val dueText = when {
                        isOverdue -> stringResource(R.string.defects_overdue_days, -entry.daysRemaining)
                        entry.daysRemaining == 0L -> stringResource(R.string.defects_due_today)
                        else -> stringResource(R.string.defects_due_in_days, entry.daysRemaining)
                    }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenAudit(entry.audit.id) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = badgeColor.copy(alpha = 0.14f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (isOverdue) Icons.Default.Warning else Icons.Default.Schedule,
                                            contentDescription = null,
                                            tint = badgeColor,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "$dueText (${dateFormat.format(Date(entry.dueAtMillis))})",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = badgeColor
                                        )
                                    }
                                }
                                Text(
                                    text = ComplianceLabels.severityLabel(entry.item.severity),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StatusFailed,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            Text(
                                text = entry.item.question,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${entry.audit.title}  •  ${ComplianceLabels.categoryLabel(entry.audit.category)}" +
                                    if (entry.audit.isLocked()) " (${stringResource(R.string.detail_locked_icon)})" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (entry.item.notes.isNotBlank()) {
                                Text(
                                    text = stringResource(R.string.detail_note_prefix, entry.item.notes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                            if (entry.item.photoUri.isNotBlank()) {
                                Image(
                                    painter = rememberAsyncImagePainter(model = Uri.parse(entry.item.photoUri)),
                                    contentDescription = stringResource(R.string.photo_evidence_desc),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(100.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { previewDefect = entry }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    previewDefect?.let { entry ->
        if (entry.item.photoUri.isNotBlank()) {
            PhotoPreviewDialog(
                photoUri = entry.item.photoUri,
                title = entry.item.question,
                canRemove = false,
                onDismiss = { previewDefect = null }
            )
        }
    }
}
