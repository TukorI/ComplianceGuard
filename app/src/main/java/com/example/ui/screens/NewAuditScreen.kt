package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AuditEntity
import com.example.data.CustomChecklistTemplate
import com.example.util.ComplianceLabels

internal fun extractSuggestions(
    values: List<String>,
    query: String,
    limit: Int = 6
): List<String> {
    val cleanQuery = query.trim()
    return values
        .map { it.trim() }
        .filter { it.isNotBlank() && it != "Nicht angegeben" }
        .distinctBy { it.lowercase() }
        .filter { candidate ->
            if (cleanQuery.isBlank()) true
            else candidate.contains(cleanQuery, ignoreCase = true) && !candidate.equals(cleanQuery, ignoreCase = true)
        }
        .take(limit)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewAuditScreen(
    existingAudits: List<AuditEntity> = emptyList(),
    customTemplates: List<CustomChecklistTemplate> = emptyList(),
    onDeleteTemplate: (String) -> Unit = {},
    onExportTemplates: (Uri) -> Unit = {},
    onImportTemplates: (Uri) -> Unit = {},
    onBack: () -> Unit,
    onSubmit: (
        title: String,
        category: String,
        inspector: String,
        company: String,
        location: String,
        templateId: String?
    ) -> Unit
) {
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf(ComplianceLabels.supportedCategories.first()) }
    var selectedTemplateId by rememberSaveable { mutableStateOf<String?>(null) }
    var inspector by rememberSaveable { mutableStateOf("") }
    var company by rememberSaveable { mutableStateOf("") }
    var location by rememberSaveable { mutableStateOf("") }
    var categoryExpanded by remember { mutableStateOf(false) }
    var templateExpanded by remember { mutableStateOf(false) }

    val categories = ComplianceLabels.supportedCategories
    val selectedTemplate = customTemplates.firstOrNull { it.id == selectedTemplateId }

    val companySuggestions = remember(existingAudits, company) {
        extractSuggestions(existingAudits.map { it.companyName }, company)
    }
    val inspectorSuggestions = remember(existingAudits, inspector) {
        extractSuggestions(existingAudits.map { it.inspectorName }, inspector)
    }
    val locationSuggestions = remember(existingAudits, location) {
        extractSuggestions(existingAudits.map { it.locationAddress }, location)
    }

    val exportTemplatesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) onExportTemplates(uri)
    }

    val importTemplatesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportTemplates(uri)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.new_audit_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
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
                stringResource(R.string.new_audit_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.new_audit_name_label)) },
                modifier = Modifier.fillMaxWidth().testTag("new_audit_title_input"),
                singleLine = true
            )

            ExposedDropdownMenuBox(
                expanded = categoryExpanded,
                onExpandedChange = { categoryExpanded = !categoryExpanded },
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = ComplianceLabels.categoryLabel(selectedCategory),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.new_audit_category_label)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                )
                ExposedDropdownMenu(
                    expanded = categoryExpanded,
                    onDismissRequest = { categoryExpanded = false }
                ) {
                    categories.forEach { category ->
                        DropdownMenuItem(
                            text = { Text(ComplianceLabels.categoryLabel(category)) },
                            onClick = {
                                selectedCategory = category
                                categoryExpanded = false
                            }
                        )
                    }
                }
            }

            if (customTemplates.isNotEmpty()) {
                ExposedDropdownMenuBox(
                    expanded = templateExpanded,
                    onExpandedChange = { templateExpanded = !templateExpanded },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = selectedTemplate?.let { "${it.name} (${it.items.size})" }
                            ?: stringResource(R.string.new_audit_default_template),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.new_audit_template_label)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = templateExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = templateExpanded,
                        onDismissRequest = { templateExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.new_audit_default_template)) },
                            onClick = {
                                selectedTemplateId = null
                                templateExpanded = false
                            }
                        )
                        customTemplates.forEach { template ->
                            DropdownMenuItem(
                                text = { Text("${template.name} (${template.items.size})") },
                                trailingIcon = {
                                    IconButton(onClick = {
                                        if (selectedTemplateId == template.id) {
                                            selectedTemplateId = null
                                        }
                                        onDeleteTemplate(template.id)
                                    }) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = stringResource(R.string.action_delete_template)
                                        )
                                    }
                                },
                                onClick = {
                                    selectedTemplateId = template.id
                                    if (template.category in categories) {
                                        selectedCategory = template.category
                                    }
                                    templateExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            // Template JSON import / export row for offline team sharing
            Text(
                text = stringResource(R.string.new_audit_templates_section),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        try {
                            importTemplatesLauncher.launch(arrayOf("application/json", "text/plain"))
                        } catch (_: Exception) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.file_dialog_error),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("templates_import_button")
                ) {
                    Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_import_templates), maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        try {
                            exportTemplatesLauncher.launch("ComplianceGuard_Vorlagen.json")
                        } catch (_: Exception) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.save_dialog_error),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    enabled = customTemplates.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("templates_export_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_export_templates), maxLines = 1)
                }
            }

            OutlinedTextField(
                value = company,
                onValueChange = { company = it },
                label = { Text(stringResource(R.string.new_audit_company_label)) },
                modifier = Modifier.fillMaxWidth().testTag("new_audit_company_input"),
                singleLine = true
            )
            SuggestionChipRow(
                suggestions = companySuggestions,
                onSelect = { company = it }
            )

            OutlinedTextField(
                value = inspector,
                onValueChange = { inspector = it },
                label = { Text(stringResource(R.string.new_audit_inspector_label)) },
                modifier = Modifier.fillMaxWidth().testTag("new_audit_inspector_input"),
                singleLine = true
            )
            SuggestionChipRow(
                suggestions = inspectorSuggestions,
                onSelect = { inspector = it }
            )

            OutlinedTextField(
                value = location,
                onValueChange = { location = it },
                label = { Text(stringResource(R.string.new_audit_location_label)) },
                modifier = Modifier.fillMaxWidth().testTag("new_audit_location_input"),
                singleLine = true
            )
            SuggestionChipRow(
                suggestions = locationSuggestions,
                onSelect = { location = it }
            )

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        onSubmit(
                            title.trim(),
                            selectedCategory,
                            inspector.trim(),
                            company.trim(),
                            location.trim(),
                            selectedTemplateId
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("new_audit_submit_button"),
                enabled = title.isNotBlank()
            ) {
                Text(stringResource(R.string.new_audit_submit), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SuggestionChipRow(
    suggestions: List<String>,
    onSelect: (String) -> Unit
) {
    if (suggestions.isEmpty()) return
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(suggestions) { suggestion ->
            SuggestionChip(
                onClick = { onSelect(suggestion) },
                label = { Text(suggestion, maxLines = 1) }
            )
        }
    }
}
