package com.example

import androidx.biometric.BiometricPrompt
import com.example.data.AuditEntity
import com.example.data.ChecklistItemEntity
import com.example.ui.screens.ChecklistFilter
import com.example.ui.screens.buildSortedDefects
import com.example.ui.screens.escapeCsv
import com.example.ui.screens.extractSuggestions
import com.example.ui.screens.filterChecklistItems
import com.example.util.AppLockHelper
import com.example.util.ComplianceLabels
import com.example.util.DeadlineReminderHelper
import com.example.util.LocalReportBuilder
import com.example.util.PdfReportGenerator
import com.example.util.ZipBackupManager
import com.example.viewmodel.buildCanonicalAuditContent
import com.example.viewmodel.computeAuditHashV2
import com.example.viewmodel.computeComplianceScore
import com.example.viewmodel.verifyAuditHash
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

/**
 * Example local unit test, which will execute on the development machine (host).
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun csv_export_neutralizes_formula_prefixes() {
    assertEquals("\"'=SUM(1+1)\"", escapeCsv("=SUM(1+1)"))
    assertEquals("\"\"\"quoted\"\"\"", escapeCsv("\"quoted\""))
  }

  @Test
  fun csv_export_neutralizes_all_formula_prefixes() {
    assertEquals("\"'-1\"", escapeCsv("-1"))
    assertEquals("\"'+1\"", escapeCsv("+1"))
    assertEquals("\"'@SUM(A1)\"", escapeCsv("@SUM(A1)"))
  }

  @Test
  fun csv_export_escapes_embedded_quotes() {
    assertEquals("\"\"\"first\"\" and \"\"second\"\"\"", escapeCsv("\"first\" and \"second\""))
  }

  @Test
  fun audit_lock_requires_completed_status() {
    assertFalse(AuditEntity(title = "", category = "", inspectorName = "", companyName = "").isLocked())
    assertTrue(
      AuditEntity(
        title = "",
        category = "",
        inspectorName = "",
        companyName = "",
        status = "Abgeschlossen"
      ).isLocked()
    )
  }

  @Test
  fun audit_entity_defaults_are_unassessed_with_no_fake_gps_and_empty_report() {
    val audit = AuditEntity(
      title = "Test-Audit",
      category = "General Operations",
      inspectorName = "Max",
      companyName = "Muster GmbH"
    )
    assertTrue(audit.locationAddress.isBlank())
    assertEquals("", audit.executiveReport)
    assertEquals(AuditEntity.UNASSESSED_SCORE, audit.complianceScore)
    assertFalse(audit.hasAssessedScore())
  }

  @Test
  fun compute_compliance_score_returns_unassessed_when_no_passed_or_failed_items() {
    val onlyPending = listOf(
      ChecklistItemEntity(auditId = 1L, question = "Q1", category = "A", status = "Pending"),
      ChecklistItemEntity(auditId = 1L, question = "Q2", category = "A", status = "N/A")
    )
    assertEquals(AuditEntity.UNASSESSED_SCORE, computeComplianceScore(onlyPending))

    val mixed = listOf(
      ChecklistItemEntity(auditId = 1L, question = "Q1", category = "A", status = "Passed"),
      ChecklistItemEntity(auditId = 1L, question = "Q2", category = "A", status = "Failed"),
      ChecklistItemEntity(auditId = 1L, question = "Q3", category = "A", status = "N/A"),
      ChecklistItemEntity(auditId = 1L, question = "Q4", category = "A", status = "Pending")
    )
    assertEquals(50, computeComplianceScore(mixed))
  }

  @Test
  fun audit_hash_v2_verifies_and_detects_photo_or_timestamp_tampering() {
    val baseAudit = AuditEntity(
      id = 7L,
      title = "Check",
      category = "Construction Safety",
      inspectorName = "Max",
      companyName = "Bau GmbH",
      createdAt = 1000L,
      complianceScore = 50,
      status = "Abgeschlossen",
      inspectorSignature = "sigA",
      managerSignature = "sigB",
      signedAt = 5000L
    )
    val items = listOf(
      ChecklistItemEntity(id = 1L, auditId = 7L, question = "PSA", category = "Arbeitsschutz", status = "Failed", photoUri = "file:///a.jpg")
    )
    val photoHashes = mapOf(1L to "abc123")
    val hashV2 = computeAuditHashV2(
      audit = baseAudit,
      items = items,
      inspectorSignature = "sigA",
      managerSignature = "sigB",
      signedAt = 5000L,
      photoHashes = photoHashes
    )
    val signedAudit = baseAudit.copy(reportHash = hashV2)

    assertTrue(verifyAuditHash(signedAudit, items, photoHashes))
    assertFalse(verifyAuditHash(signedAudit, items, mapOf(1L to "tampered")))
    assertFalse(verifyAuditHash(signedAudit.copy(signedAt = 9999L), items, photoHashes))

    // Legacy v1 compatibility check
    val v1Canonical = buildCanonicalAuditContent(baseAudit, items, "sigA", "sigB")
    val v1Hash = MessageDigest.getInstance("SHA-256")
      .digest(v1Canonical.toByteArray(StandardCharsets.UTF_8))
      .joinToString("") { "%02x".format(it) }
    val legacyAudit = baseAudit.copy(reportHash = v1Hash)
    assertTrue(verifyAuditHash(legacyAudit, items, emptyMap()))
  }

  @Test
  fun compliance_labels_translate_stored_keys_in_german_and_english() {
    assertEquals("Baustellensicherheit", ComplianceLabels.categoryLabel("Construction Safety", Locale.GERMAN))
    assertEquals("DSGVO / IT-Sicherheit", ComplianceLabels.categoryLabel("GDPR / IT Security", Locale.GERMAN))
    assertEquals("Immobilienprüfung", ComplianceLabels.categoryLabel("Real Estate Inspection", Locale.GERMAN))
    assertEquals("In Bearbeitung", ComplianceLabels.auditStatusLabel("In Progress", Locale.GERMAN))
    assertEquals("Abgeschlossen", ComplianceLabels.auditStatusLabel("Completed", Locale.GERMAN))
    assertEquals("Bestanden", ComplianceLabels.itemStatusLabel("Passed", Locale.GERMAN))
    assertEquals("Mangel", ComplianceLabels.itemStatusLabel("Failed", Locale.GERMAN))
    assertEquals("Offen", ComplianceLabels.itemStatusLabel("Pending", Locale.GERMAN))
    assertEquals("N/V", ComplianceLabels.itemStatusLabel("N/A", Locale.GERMAN))
    assertEquals("Kritisch", ComplianceLabels.severityLabel("Critical", Locale.GERMAN))
    assertEquals("Unbekannt", ComplianceLabels.categoryLabel("Unbekannt", Locale.GERMAN))

    assertEquals("Construction Safety", ComplianceLabels.categoryLabel("Construction Safety", Locale.ENGLISH))
    assertEquals("In Progress", ComplianceLabels.auditStatusLabel("In Progress", Locale.ENGLISH))
    assertEquals("Defect", ComplianceLabels.itemStatusLabel("Failed", Locale.ENGLISH))
    assertEquals("N/A", ComplianceLabels.itemStatusLabel("N/A", Locale.ENGLISH))
    assertEquals("Critical", ComplianceLabels.severityLabel("Critical", Locale.ENGLISH))
  }

  @Test
  fun escape_html_escapes_special_characters() {
    assertEquals(
      "&lt;script&gt;&quot;a&quot; &amp; &#39;b&#39;&lt;/script&gt;",
      ComplianceLabels.escapeHtml("<script>\"a\" & 'b'</script>")
    )
  }

  @Test
  fun app_lock_bypasses_only_unavailable_or_unenrolled_errors() {
    assertTrue(AppLockHelper.shouldBypassOnError(BiometricPrompt.ERROR_NO_BIOMETRICS))
    assertTrue(AppLockHelper.shouldBypassOnError(BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL))
    assertTrue(AppLockHelper.shouldBypassOnError(BiometricPrompt.ERROR_HW_NOT_PRESENT))
    assertTrue(AppLockHelper.shouldBypassOnError(BiometricPrompt.ERROR_HW_UNAVAILABLE))
    assertFalse(AppLockHelper.shouldBypassOnError(BiometricPrompt.ERROR_USER_CANCELED))
    assertFalse(AppLockHelper.shouldBypassOnError(BiometricPrompt.ERROR_LOCKOUT))
  }

  @Test
  fun app_lock_returns_localized_messages_for_auth_errors() {
    assertTrue(AppLockHelper.errorMessageForCode(BiometricPrompt.ERROR_USER_CANCELED, Locale.GERMAN).contains("abgebrochen"))
    assertTrue(AppLockHelper.errorMessageForCode(BiometricPrompt.ERROR_CANCELED, Locale.GERMAN).contains("unterbrochen"))
    assertTrue(AppLockHelper.errorMessageForCode(BiometricPrompt.ERROR_LOCKOUT, Locale.GERMAN).contains("Fehlversuche"))
    assertTrue(AppLockHelper.errorMessageForCode(BiometricPrompt.ERROR_LOCKOUT_PERMANENT, Locale.GERMAN).contains("Geräte-PIN"))

    assertTrue(AppLockHelper.errorMessageForCode(BiometricPrompt.ERROR_USER_CANCELED, Locale.ENGLISH).contains("canceled"))
    assertTrue(AppLockHelper.errorMessageForCode(BiometricPrompt.ERROR_LOCKOUT, Locale.ENGLISH).contains("attempts"))
  }

  @Test
  fun build_sorted_defects_orders_by_due_date_uses_item_created_at_and_ignores_orphans() {
    val dayMs = 86_400_000L
    val now = 100L * dayMs

    val auditOld = AuditEntity(
      id = 1L,
      title = "Altes Audit",
      category = "Construction Safety",
      inspectorName = "Max",
      companyName = "A",
      createdAt = now - (10L * dayMs)
    )
    val auditRecent = AuditEntity(
      id = 2L,
      title = "Neues Audit",
      category = "HACCP",
      inspectorName = "Erika",
      companyName = "B",
      createdAt = now - (1L * dayMs)
    )

    val failedItems = listOf(
      ChecklistItemEntity(id = 10L, auditId = 2L, question = "Später fällig", category = "Allgemein", status = "Failed", severity = "Critical", deadlineDays = 14),
      ChecklistItemEntity(id = 11L, auditId = 1L, question = "Überfällig niedrig", category = "Allgemein", status = "Failed", severity = "Low", deadlineDays = 5),
      ChecklistItemEntity(id = 12L, auditId = 1L, question = "Überfällig kritisch", category = "Allgemein", status = "Failed", severity = "Critical", deadlineDays = 5),
      ChecklistItemEntity(id = 13L, auditId = 2L, question = "Bald fällig", category = "Allgemein", status = "Failed", severity = "High", deadlineDays = 3),
      ChecklistItemEntity(
        id = 15L,
        auditId = 1L,
        question = "Heute erst gemeldet",
        category = "Allgemein",
        status = "Failed",
        severity = "Medium",
        deadlineDays = 5,
        createdAt = now
      ),
      ChecklistItemEntity(id = 14L, auditId = 999L, question = "Verwaist", category = "Allgemein", status = "Failed", severity = "Critical", deadlineDays = 1)
    )

    val sorted = buildSortedDefects(listOf(auditOld, auditRecent), failedItems, nowMillis = now)
    assertEquals(5, sorted.size)
    assertEquals(listOf(12L, 11L, 13L, 15L, 10L), sorted.map { it.item.id })
    assertEquals(-5L, sorted[0].daysRemaining)
    assertEquals(2L, sorted[2].daysRemaining)
    assertEquals(5L, sorted[3].daysRemaining) // Uses item.createdAt = now
    assertEquals(13L, sorted[4].daysRemaining)
  }

  @Test
  fun zip_backup_sanitize_file_name_strips_traversal_and_special_chars() {
    assertEquals("evil.jpg", ZipBackupManager.sanitizeFileName("../../evil.jpg"))
    assertEquals("photo_1_.png", ZipBackupManager.sanitizeFileName("dir\\photo(1).png"))
    assertEquals("photo.jpg", ZipBackupManager.sanitizeFileName(""))
    assertEquals("photo.jpg", ZipBackupManager.sanitizeFileName("   "))
    assertEquals("item_5_12345.jpg", ZipBackupManager.sanitizeFileName("evidence/item_5_12345.jpg"))
  }

  @Test
  fun pdf_summary_metrics_and_ref_id_are_accurate() {
    val audit = AuditEntity(id = 42L, title = "Check", category = "HACCP", inspectorName = "Max", companyName = "A")
    assertEquals("CG-0042", PdfReportGenerator.resolveAuditRefId(audit))

    val items = listOf(
      ChecklistItemEntity(auditId = 42L, question = "1", category = "A", status = "Passed", severity = "Low"),
      ChecklistItemEntity(auditId = 42L, question = "2", category = "A", status = "Failed", severity = "Critical"),
      ChecklistItemEntity(auditId = 42L, question = "3", category = "A", status = "Failed", severity = "Medium"),
      ChecklistItemEntity(auditId = 42L, question = "4", category = "A", status = "Pending", severity = "Low"),
      ChecklistItemEntity(auditId = 42L, question = "5", category = "A", status = "N/A", severity = "Low")
    )
    val metrics = PdfReportGenerator.buildSummaryMetrics(items)
    assertEquals(5, metrics.total)
    assertEquals(1, metrics.passed)
    assertEquals(2, metrics.failed)
    assertEquals(1, metrics.pending)
    assertEquals(1, metrics.notApplicable)
    assertEquals(1, metrics.highOrCriticalFailed)
  }

  @Test
  fun deadline_reminder_summary_detects_overdue_due_soon_and_localizes() {
    val dayMs = 86_400_000L
    val now = 200L * dayMs
    val audit = AuditEntity(id = 9L, title = "Halle 1", category = "Construction Safety", inspectorName = "A", companyName = "B", createdAt = now - (5L * dayMs))

    val distantOnly = listOf(
      ChecklistItemEntity(id = 1L, auditId = 9L, question = "Später", category = "A", status = "Failed", deadlineDays = 20)
    )
    assertNull(DeadlineReminderHelper.buildReminderSummary(listOf(audit), distantOnly, nowMillis = now, locale = Locale.GERMAN))

    val dueSoonOnly = listOf(
      ChecklistItemEntity(id = 2L, auditId = 9L, question = "Bald fällig", category = "A", status = "Failed", deadlineDays = 7)
    )
    val soonSummary = DeadlineReminderHelper.buildReminderSummary(listOf(audit), dueSoonOnly, nowMillis = now, locale = Locale.GERMAN)
    assertNotNull(soonSummary)
    assertEquals(0, soonSummary!!.overdueCount)
    assertEquals(1, soonSummary.dueSoonCount)
    assertTrue(soonSummary.title.contains("Bald fällige"))
    assertEquals(9L, soonSummary.mostUrgentAuditId)

    val mixed = dueSoonOnly + ChecklistItemEntity(id = 3L, auditId = 9L, question = "Überfällig!", category = "A", status = "Failed", deadlineDays = 2)
    val mixedSummaryDe = DeadlineReminderHelper.buildReminderSummary(listOf(audit), mixed, nowMillis = now, locale = Locale.GERMAN)
    assertNotNull(mixedSummaryDe)
    assertEquals(1, mixedSummaryDe!!.overdueCount)
    assertEquals(1, mixedSummaryDe.dueSoonCount)
    assertTrue(mixedSummaryDe.title.contains("Überfällige"))

    val mixedSummaryEn = DeadlineReminderHelper.buildReminderSummary(listOf(audit), mixed, nowMillis = now, locale = Locale.ENGLISH)
    assertNotNull(mixedSummaryEn)
    assertTrue(mixedSummaryEn!!.title.contains("Overdue"))
  }

  @Test
  fun local_report_builder_creates_localized_summary_and_handles_unassessed() {
    val audit = AuditEntity(
      id = 5L,
      title = "Küche Nord",
      category = "Gastronomy (HACCP)",
      inspectorName = "Max",
      companyName = "Bistro Beispiel",
      complianceScore = 67
    )
    val items = listOf(
      ChecklistItemEntity(auditId = 5L, question = "Hygiene OK", category = "Hygiene", status = "Passed", severity = "High"),
      ChecklistItemEntity(auditId = 5L, question = "Kühltemperatur zu hoch", category = "HACCP", status = "Failed", severity = "Critical", deadlineDays = 1, notes = "8 °C gemessen"),
      ChecklistItemEntity(auditId = 5L, question = "Etiketten lesbar", category = "Doku", status = "Pending", severity = "Low")
    )

    val summaryDe = LocalReportBuilder.buildExecutiveSummary(audit, items, nowMillis = 1700000000000L, locale = Locale.GERMAN)
    assertTrue(summaryDe.contains("Bistro Beispiel"))
    assertTrue(summaryDe.contains("Compliance-Score: 67 %"))
    assertTrue(summaryDe.contains("1 bestanden, 1 Mängel, 1 offen"))
    assertTrue(summaryDe.contains("Kühltemperatur zu hoch"))
    assertTrue(summaryDe.contains("8 °C gemessen"))

    val summaryEn = LocalReportBuilder.buildExecutiveSummary(audit, items, nowMillis = 1700000000000L, locale = Locale.ENGLISH)
    assertTrue(summaryEn.contains("Inspection Summary"))
    assertTrue(summaryEn.contains("Compliance Score: 67 %"))
    assertTrue(summaryEn.contains("1 passed, 1 defects, 1 open"))

    val unassessed = audit.copy(complianceScore = AuditEntity.UNASSESSED_SCORE)
    val unassessedSummary = LocalReportBuilder.buildExecutiveSummary(
      unassessed,
      listOf(ChecklistItemEntity(auditId = 5L, question = "Q", category = "Doku", status = "Pending")),
      nowMillis = 1700000000000L,
      locale = Locale.GERMAN
    )
    assertTrue(unassessedSummary.contains("Compliance-Score: —"))
  }

  @Test
  fun extract_suggestions_deduplicates_filters_and_excludes_exact_match() {
    val history = listOf(
      "  Bistro Nord ",
      "bistro nord",
      "Nicht angegeben",
      "Baustelle Süd",
      "Bäckerei Nordwest",
      ""
    )
    assertEquals(
      listOf("Bistro Nord", "Baustelle Süd", "Bäckerei Nordwest"),
      extractSuggestions(history, query = "")
    )
    assertEquals(
      listOf("Bistro Nord", "Bäckerei Nordwest"),
      extractSuggestions(history, query = "nord")
    )
    assertEquals(
      emptyList<String>(),
      extractSuggestions(history, query = "Bistro Nord")
    )
  }

  @Test
  fun filter_checklist_items_filters_by_all_pending_and_failed() {
    val items = listOf(
      ChecklistItemEntity(id = 1L, auditId = 1L, question = "OK", category = "A", status = "Passed"),
      ChecklistItemEntity(id = 2L, auditId = 1L, question = "Offen", category = "A", status = "Pending"),
      ChecklistItemEntity(id = 3L, auditId = 1L, question = "Mangel", category = "A", status = "Failed"),
      ChecklistItemEntity(id = 4L, auditId = 1L, question = "NV", category = "A", status = "N/A")
    )
    assertEquals(4, filterChecklistItems(items, ChecklistFilter.ALL).size)
    assertEquals(listOf(2L), filterChecklistItems(items, ChecklistFilter.PENDING).map { it.id })
    assertEquals(listOf(3L), filterChecklistItems(items, ChecklistFilter.FAILED).map { it.id })
  }
}
