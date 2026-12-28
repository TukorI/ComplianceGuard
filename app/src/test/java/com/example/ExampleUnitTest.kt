package com.example

import org.junit.Assert.*
import org.junit.Test
import com.example.ui.screens.escapeCsv
import com.example.data.AuditEntity
import androidx.biometric.BiometricPrompt
import com.example.monetization.OpenPreviewEntitlementProvider
import com.example.monetization.PlanCatalog
import com.example.monetization.PlanTier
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

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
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
  fun audit_entity_defaults_have_no_fake_gps_and_empty_report() {
    val audit = AuditEntity(
      title = "Test-Audit",
      category = "General Operations",
      inspectorName = "Max",
      companyName = "Muster GmbH"
    )
    assertTrue(audit.locationAddress.isBlank())
    assertEquals("", audit.executiveReport)
  }

  @Test
  fun compliance_labels_translate_stored_keys_to_german() {
    assertEquals("Baustellensicherheit", ComplianceLabels.categoryLabel("Construction Safety"))
    assertEquals("DSGVO / IT-Sicherheit", ComplianceLabels.categoryLabel("GDPR / IT Security"))
    assertEquals("Immobilienprüfung", ComplianceLabels.categoryLabel("Real Estate Inspection"))
    assertEquals("In Bearbeitung", ComplianceLabels.auditStatusLabel("In Progress"))
    assertEquals("Abgeschlossen", ComplianceLabels.auditStatusLabel("Completed"))
    assertEquals("Bestanden", ComplianceLabels.itemStatusLabel("Passed"))
    assertEquals("Mangel", ComplianceLabels.itemStatusLabel("Failed"))
    assertEquals("Offen", ComplianceLabels.itemStatusLabel("Pending"))
    assertEquals("N/V", ComplianceLabels.itemStatusLabel("N/A"))
    assertEquals("Kritisch", ComplianceLabels.severityLabel("Critical"))
    assertEquals("Unbekannt", ComplianceLabels.categoryLabel("Unbekannt"))
  }

  @Test
  fun escape_html_escapes_special_characters() {
    assertEquals(
      "&lt;script&gt;&quot;a&quot; &amp; &#39;b&#39;&lt;/script&gt;",
      ComplianceLabels.escapeHtml("<script>\"a\" & 'b'</script>")
    )
  }

  @Test
  fun plan_catalog_has_expected_product_ids_and_play_title_limit() {
    assertTrue(PlanCatalog.PLAY_STORE_TITLE.length <= PlanCatalog.MAX_PLAY_TITLE_LENGTH)
    assertEquals(
      listOf("cg_pro_monthly", "cg_pro_yearly", "cg_team_seat_monthly"),
      PlanCatalog.allPlayProductIds()
    )
  }

  @Test
  fun plan_entitlements_gate_features_by_tier() {
    val free = PlanCatalog.entitlementsFor(PlanTier.FREE)
    assertEquals(3, free.maxActiveAudits)
    assertFalse(free.aiFeaturesEnabled)
    assertFalse(free.customPdfBranding)
    assertFalse(free.teamSyncEnabled)

    val pro = PlanCatalog.entitlementsFor(PlanTier.PRO)
    assertNull(pro.maxActiveAudits)
    assertTrue(pro.aiFeaturesEnabled)
    assertTrue(pro.customPdfBranding)
    assertFalse(pro.teamSyncEnabled)

    val team = PlanCatalog.entitlementsFor(PlanTier.TEAM)
    assertTrue(team.teamSyncEnabled)

    val preview = OpenPreviewEntitlementProvider()
    assertTrue(preview.isPreviewMode)
    assertTrue(preview.entitlements.customPdfBranding)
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
  fun app_lock_returns_german_messages_for_auth_errors() {
    assertTrue(AppLockHelper.errorMessageForCode(BiometricPrompt.ERROR_USER_CANCELED).contains("abgebrochen"))
    assertTrue(AppLockHelper.errorMessageForCode(BiometricPrompt.ERROR_CANCELED).contains("unterbrochen"))
    assertTrue(AppLockHelper.errorMessageForCode(BiometricPrompt.ERROR_LOCKOUT).contains("Fehlversuche"))
    assertTrue(AppLockHelper.errorMessageForCode(BiometricPrompt.ERROR_LOCKOUT_PERMANENT).contains("Geräte-PIN"))
  }

  @Test
  fun build_sorted_defects_orders_by_due_date_and_severity_and_ignores_orphans() {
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
      ChecklistItemEntity(id = 14L, auditId = 999L, question = "Verwaist", category = "Allgemein", status = "Failed", severity = "Critical", deadlineDays = 1)
    )

    val sorted = buildSortedDefects(listOf(auditOld, auditRecent), failedItems, nowMillis = now)
    assertEquals(4, sorted.size)
    assertEquals(listOf(12L, 11L, 13L, 10L), sorted.map { it.item.id })
    assertEquals(-5L, sorted[0].daysRemaining)
    assertEquals(2L, sorted[2].daysRemaining)
    assertEquals(13L, sorted[3].daysRemaining)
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
  fun deadline_reminder_summary_detects_overdue_due_soon_and_ignores_distant() {
    val dayMs = 86_400_000L
    val now = 200L * dayMs
    val audit = AuditEntity(id = 9L, title = "Halle 1", category = "Construction Safety", inspectorName = "A", companyName = "B", createdAt = now - (5L * dayMs))

    val distantOnly = listOf(
      ChecklistItemEntity(id = 1L, auditId = 9L, question = "Später", category = "A", status = "Failed", deadlineDays = 20)
    )
    assertNull(DeadlineReminderHelper.buildReminderSummary(listOf(audit), distantOnly, nowMillis = now))

    val dueSoonOnly = listOf(
      ChecklistItemEntity(id = 2L, auditId = 9L, question = "Bald fällig", category = "A", status = "Failed", deadlineDays = 7)
    )
    val soonSummary = DeadlineReminderHelper.buildReminderSummary(listOf(audit), dueSoonOnly, nowMillis = now)
    assertNotNull(soonSummary)
    assertEquals(0, soonSummary!!.overdueCount)
    assertEquals(1, soonSummary.dueSoonCount)
    assertTrue(soonSummary.title.contains("Bald fällige"))
    assertEquals(9L, soonSummary.mostUrgentAuditId)

    val mixed = dueSoonOnly + ChecklistItemEntity(id = 3L, auditId = 9L, question = "Überfällig!", category = "A", status = "Failed", deadlineDays = 2)
    val mixedSummary = DeadlineReminderHelper.buildReminderSummary(listOf(audit), mixed, nowMillis = now)
    assertNotNull(mixedSummary)
    assertEquals(1, mixedSummary!!.overdueCount)
    assertEquals(1, mixedSummary.dueSoonCount)
    assertTrue(mixedSummary.title.contains("Überfällige"))
  }

  @Test
  fun local_report_builder_creates_structured_german_summary() {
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

    val summary = LocalReportBuilder.buildExecutiveSummary(audit, items, nowMillis = 1700000000000L)
    assertTrue(summary.contains("Bistro Beispiel"))
    assertTrue(summary.contains("Compliance-Score: 67 %"))
    assertTrue(summary.contains("1 bestanden, 1 Mängel, 1 offen"))
    assertTrue(summary.contains("Kühltemperatur zu hoch"))
    assertTrue(summary.contains("8 °C gemessen"))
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
