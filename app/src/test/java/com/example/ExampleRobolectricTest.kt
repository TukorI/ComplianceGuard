package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuditEntity
import com.example.data.BrandingConfig
import com.example.data.BrandingPreferences
import com.example.data.ChecklistItemEntity
import com.example.ui.components.SignatureData
import com.example.ui.components.SignaturePoint
import com.example.ui.components.SignatureStroke
import com.example.ui.screens.buildAuditJsonExport
import com.example.ui.screens.renderAnnotatedBitmap
import com.example.ui.screens.writeCsvReportFile
import android.net.Uri
import com.example.data.ChecklistTemplateStore
import com.example.util.AppLockHelper
import com.example.util.DeadlineReminderHelper
import com.example.util.EncryptedBackupPasswordRequiredException
import com.example.util.EvidencePhotoStorage
import com.example.util.InvalidBackupPasswordException
import com.example.util.PdfReportGenerator
import com.example.util.ZipBackupManager
import java.io.File
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun `signature data can be base64 encoded`() {
    val signature = SignatureData(
      listOf(
        SignatureStroke(
          listOf(SignaturePoint(10f, 20f), SignaturePoint(30f, 40f))
        )
      )
    )

    assertTrue(signature.encode().isNotBlank())
  }

  @Test
  fun `signature data round trips through encode and decode`() {
    val original = SignatureData(
      listOf(
        SignatureStroke(
          listOf(SignaturePoint(12.5f, 24.0f), SignaturePoint(48.0f, 96.5f))
        )
      )
    )

    val decoded = SignatureData.decode(original.encode())
    assertNotNull(decoded)
    assertEquals(1, decoded!!.strokes.size)
    assertEquals(2, decoded.strokes[0].points.size)
    assertEquals(12.5f, decoded.strokes[0].points[0].x, 0.01f)
    assertEquals(96.5f, decoded.strokes[0].points[1].y, 0.01f)
    assertNull(SignatureData.decode(""))
    assertNull(SignatureData.decode("not-valid-base64!!!"))
  }

  @Test
  fun `json report export produces valid json with special characters`() {
    val audit = AuditEntity(
      id = 7L,
      title = "Prüfung \"Nord\"\nZeile 2",
      category = "Construction Safety",
      inspectorName = "A. Beispiel\\Team",
      companyName = "Muster & Söhne",
      locationAddress = "Hauptstraße 1",
      complianceScore = 82,
      status = "Abgeschlossen",
      signedAt = 1700000000000L,
      reportHash = "abc123"
    )
    val items = listOf(
      ChecklistItemEntity(
        id = 1L,
        auditId = 7L,
        question = "Schutzhelm \"Pflicht\"?",
        category = "PSA",
        status = "Failed",
        severity = "High",
        deadlineDays = 3,
        notes = "Fehlt bei\nZugang \"B\""
      )
    )

    val rawJson = buildAuditJsonExport(audit, items, "Bericht mit \"Anführungszeichen\"\nund \\Slash\\")
    val parsed = JSONObject(rawJson)
    assertEquals("Prüfung \"Nord\"\nZeile 2", parsed.getString("auditTitle"))
    assertEquals("Hauptstraße 1", parsed.getString("location"))
    assertEquals("abc123", parsed.getString("reportHash"))
    assertEquals(1700000000000L, parsed.getLong("signedAt"))
    assertEquals(82, parsed.getInt("score"))
    val item = parsed.getJSONArray("items").getJSONObject(0)
    assertEquals("Schutzhelm \"Pflicht\"?", item.getString("question"))
    assertEquals("Fehlt bei\nZugang \"B\"", item.getString("notes"))
  }

  @Test
  @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
  fun `render annotated bitmap draws red pixels onto mutable bitmap`() {
    val source = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
    source.eraseColor(Color.WHITE)
    val strokes = listOf(listOf(Offset(20f, 50f), Offset(80f, 50f)))

    val result = renderAnnotatedBitmap(
      source = source,
      strokes = strokes,
      canvasSize = IntSize(100, 100),
      strokeWidthPx = 8f
    )

    assertTrue(result.isMutable)
    assertEquals(Bitmap.Config.ARGB_8888, result.config)
    val pixel = result.getPixel(50, 50)
    assertTrue("Expected red channel > 200 at (50,50) but was $pixel", Color.red(pixel) > 200)
    assertTrue("Expected green channel < 50 at (50,50) but was $pixel", Color.green(pixel) < 50)
    assertTrue("Expected blue channel < 50 at (50,50) but was $pixel", Color.blue(pixel) < 50)
  }

  @Test
  fun `branding preferences persist company name and footer`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = BrandingPreferences(context)
    val saved = prefs.saveTextConfig("  Mustermann Prüfservice GmbH  ", "  Internes Dokument  ")
    assertEquals("Mustermann Prüfservice GmbH", saved.companyDisplayName)
    assertEquals("Internes Dokument", saved.reportFooterText)

    val reloaded = BrandingPreferences(context).loadConfig()
    assertEquals("Mustermann Prüfservice GmbH", reloaded.companyDisplayName)
    assertEquals("Internes Dokument", reloaded.reportFooterText)
  }

  @Test
  fun `pdf branding helpers apply custom values and localize defaults`() {
    val defaultBranding = BrandingConfig()
    assertEquals("ComplianceGuard", PdfReportGenerator.resolveHeaderTitle(defaultBranding))
    assertEquals(
      "Audit- und Prüfbericht  •  Erstellt am 28.12.2026 10:00",
      PdfReportGenerator.resolveHeaderSubtitle(defaultBranding, "28.12.2026 10:00", Locale.GERMAN)
    )
    assertEquals(
      "ComplianceGuard  •  Automatisch generierter Prüfbericht",
      PdfReportGenerator.resolveFooterLabel(defaultBranding, Locale.GERMAN)
    )
    assertEquals(
      "Audit & Inspection Report  •  Generated 28.12.2026 10:00",
      PdfReportGenerator.resolveHeaderSubtitle(defaultBranding, "28.12.2026 10:00", Locale.ENGLISH)
    )
    assertEquals(
      "ComplianceGuard  •  Locally generated inspection report",
      PdfReportGenerator.resolveFooterLabel(defaultBranding, Locale.ENGLISH)
    )

    val customBranding = BrandingConfig(
      companyDisplayName = "Alpha Gutachten GmbH",
      reportFooterText = "Alpha Gutachten GmbH • Vertraulich"
    )
    assertEquals("Alpha Gutachten GmbH", PdfReportGenerator.resolveHeaderTitle(customBranding))
    assertEquals(
      "Erstellt mit ComplianceGuard  •  28.12.2026 10:00",
      PdfReportGenerator.resolveHeaderSubtitle(customBranding, "28.12.2026 10:00", Locale.GERMAN)
    )
    assertEquals(
      "Alpha Gutachten GmbH • Vertraulich",
      PdfReportGenerator.resolveFooterLabel(customBranding, Locale.GERMAN)
    )
  }

  @Test
  fun `app lock preference defaults to disabled and persists toggle`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals(false, AppLockHelper.isBiometricLockEnabled(context))
    AppLockHelper.setBiometricLockEnabled(context, true)
    assertTrue(AppLockHelper.isBiometricLockEnabled(context))
    AppLockHelper.setBiometricLockEnabled(context, false)
    assertEquals(false, AppLockHelper.isBiometricLockEnabled(context))
  }

  @Test
  fun `checklist template store saves loads and deletes templates`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = ChecklistTemplateStore(context)
    val items = listOf(
      ChecklistItemEntity(
        auditId = 1L,
        question = "Feuerlöscher geprüft?",
        category = "Brandschutz",
        severity = "Critical",
        deadlineDays = 3
      ),
      ChecklistItemEntity(
        auditId = 1L,
        question = "Fluchtwege frei?",
        category = "Sicherheit",
        severity = "High",
        deadlineDays = 1
      )
    )

    val saved = store.saveTemplate("  Baustelle Standard  ", "Construction Safety", items)
    assertNotNull(saved)
    assertEquals("Baustelle Standard", saved!!.name)

    val reloaded = ChecklistTemplateStore(context).loadTemplates()
    assertEquals(1, reloaded.size)
    assertEquals("Construction Safety", reloaded[0].category)
    assertEquals(2, reloaded[0].items.size)
    assertEquals("Feuerlöscher geprüft?", reloaded[0].items[0].question)
    assertEquals("Critical", reloaded[0].items[0].severity)
    assertEquals(3, reloaded[0].items[0].deadlineDays)

    val afterDelete = store.deleteTemplate(saved.id)
    assertTrue(afterDelete.isEmpty())
    assertTrue(ChecklistTemplateStore(context).loadTemplates().isEmpty())
  }

  @Test
  fun `zip backup manager round trips json evidence photo and branding`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val sourcePhotoDir = File(context.cacheDir, "zip_test_src").apply { mkdirs() }
    val sourcePhoto = File(sourcePhotoDir, "item_1_test.jpg").apply {
      writeBytes(byteArrayOf(0x01, 0x02, 0x03, 0x04))
    }
    val logoFile = File(sourcePhotoDir, "logo.png").apply {
      writeBytes(byteArrayOf(0x05, 0x06, 0x07))
    }
    val zipFile = File(context.cacheDir, "test_backup.zip")
    val zipUri = Uri.fromFile(zipFile)

    val backupJson = JSONObject()
      .put(
        "audits",
        JSONArray().put(
          JSONObject()
            .put("title", "Backup Test Audit")
            .put(
              "items",
              JSONArray().put(
                JSONObject()
                  .put("question", "Foto vorhanden?")
                  .put("photoUri", Uri.fromFile(sourcePhoto).toString())
              )
            )
        )
      )
      .toString()

    val branding = BrandingConfig(
      companyDisplayName = "Test GmbH",
      reportFooterText = "Vertraulicher Bericht",
      logoPath = logoFile.absolutePath
    )

    val templatesJson = """{"templates":[{"id":"tpl_1","name":"BackupTpl","category":"General Operations","items":[{"question":"Q1"}]}]}"""
    val packedCount = ZipBackupManager.writeZipBackup(
      context = context,
      targetUri = zipUri,
      backupJson = backupJson,
      branding = branding,
      templatesJson = templatesJson
    )
    assertEquals(1, packedCount)
    assertTrue(zipFile.exists() && zipFile.length() > 0L)

    // Simulate restore where the original source photo is no longer at its cache path
    sourcePhoto.delete()
    val result = ZipBackupManager.readZipBackup(context, zipUri)
    assertEquals(1, result.restoredPhotosCount)
    assertEquals("Test GmbH", result.restoredCompanyName)
    assertEquals("Vertraulicher Bericht", result.restoredFooterText)
    assertTrue(result.hasBrandingMetadata)
    assertNotNull(result.restoredTemplatesJson)
    assertTrue(result.restoredTemplatesJson!!.contains("BackupTpl"))
    assertNotNull(result.restoredLogoPath)
    assertTrue(File(result.restoredLogoPath!!).exists())

    val restoredRoot = JSONObject(result.backupJson)
    val restoredPhotoUri = restoredRoot
      .getJSONArray("audits")
      .getJSONObject(0)
      .getJSONArray("items")
      .getJSONObject(0)
      .getString("photoUri")
    val restoredFile = EvidencePhotoStorage.resolveLocalFile(restoredPhotoUri)
    assertNotNull(restoredFile)
    assertTrue(restoredFile!!.exists())
    assertTrue(restoredFile.readBytes().contentEquals(byteArrayOf(0x01, 0x02, 0x03, 0x04)))
    assertTrue(EvidencePhotoStorage.sha256OfLocalFile(restoredPhotoUri).length == 64)
  }

  @Test
  fun `evidence photo storage resolves local files safely`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val tempFile = File(context.cacheDir, "resolve_check.jpg").apply { writeBytes(byteArrayOf(1, 2)) }

    assertNull(EvidencePhotoStorage.resolveLocalFile(""))
    assertNull(EvidencePhotoStorage.resolveLocalFile("   "))
    assertNull(EvidencePhotoStorage.resolveLocalFile("content://example.provider/item/1"))
    assertNull(EvidencePhotoStorage.resolveLocalFile(Uri.fromFile(File(context.cacheDir, "missing.jpg")).toString()))

    val resolvedFromUri = EvidencePhotoStorage.resolveLocalFile(Uri.fromFile(tempFile).toString())
    assertNotNull(resolvedFromUri)
    assertEquals(tempFile.absolutePath, resolvedFromUri!!.absolutePath)

    val resolvedFromPath = EvidencePhotoStorage.resolveLocalFile(tempFile.absolutePath)
    assertNotNull(resolvedFromPath)
    assertFalse(resolvedFromPath!!.isDirectory)
  }

  @Test
  fun `deadline reminder preference defaults to disabled and persists toggle`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertFalse(DeadlineReminderHelper.isEnabled(context))
    DeadlineReminderHelper.setEnabled(context, true)
    assertTrue(DeadlineReminderHelper.isEnabled(context))
    DeadlineReminderHelper.setEnabled(context, false)
    assertFalse(DeadlineReminderHelper.isEnabled(context))
  }

  @Test
  @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
  fun `evidence photo storage persists annotated bitmap locally`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(Color.BLUE)

    val uriStr = EvidencePhotoStorage.persistBitmap(context, "markup_1", bitmap)
    assertNotNull(uriStr)
    val savedFile = EvidencePhotoStorage.resolveLocalFile(uriStr!!)
    assertNotNull(savedFile)
    assertTrue(savedFile!!.exists() && savedFile.length() > 0L)
  }

  @Test
  fun `checklist template store deduplicates identical imports and adds new ones`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = ChecklistTemplateStore(context)
    store.saveTemplate(
      name = "Brandschutz Export",
      category = "Construction Safety",
      items = listOf(
        ChecklistItemEntity(
          auditId = 1L,
          question = "Notausgang frei?",
          category = "Sicherheit",
          severity = "Critical",
          deadlineDays = 1
        )
      )
    )

    val exportedJson = store.exportTemplatesJson()
    assertTrue(exportedJson.contains("Brandschutz Export"))

    // Re-importing the exact same template should deduplicate to 0 new templates
    val duplicateCount = store.importTemplatesJson(exportedJson)
    assertEquals(0, duplicateCount)

    // Importing a template with new content adds it cleanly
    val newJson = exportedJson.replace("Notausgang frei?", "Rauchmelder getestet?")
    val importedCount = store.importTemplatesJson(newJson)
    assertEquals(1, importedCount)

    val allTemplates = store.loadTemplates()
    assertEquals(2, allTemplates.size)
    assertTrue(allTemplates[0].id != allTemplates[1].id)
    assertEquals("Rauchmelder getestet?", allTemplates[0].items[0].question)
    assertEquals("Notausgang frei?", allTemplates[1].items[0].question)
  }

  @Test
  fun `zip backup manager supports aes256 password encryption and error handling`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val sourcePhotoDir = File(context.cacheDir, "zip_enc_src").apply { mkdirs() }
    val sourcePhoto = File(sourcePhotoDir, "item_9_enc.jpg").apply {
      writeBytes(byteArrayOf(0x11, 0x22, 0x33, 0x44))
    }
    val encryptedFile = File(context.cacheDir, "test_encrypted_backup.zip")
    val encryptedUri = Uri.fromFile(encryptedFile)

    val backupJson = JSONObject()
      .put(
        "audits",
        JSONArray().put(
          JSONObject()
            .put("title", "Verschlüsseltes Audit")
            .put(
              "items",
              JSONArray().put(
                JSONObject()
                  .put("question", "Geheimes Foto?")
                  .put("photoUri", Uri.fromFile(sourcePhoto).toString())
              )
            )
        )
      )
      .toString()

    val packedCount = ZipBackupManager.writeZipBackup(
      context = context,
      targetUri = encryptedUri,
      backupJson = backupJson,
      branding = BrandingConfig(companyDisplayName = "Secret GmbH"),
      password = "StarkesPasswort!42"
    )
    assertEquals(1, packedCount)
    assertTrue(ZipBackupManager.hasEncryptedHeader(encryptedFile.readBytes()))

    var missingPasswordThrown = false
    try {
      ZipBackupManager.readZipBackup(context, encryptedUri, password = "")
    } catch (_: EncryptedBackupPasswordRequiredException) {
      missingPasswordThrown = true
    }
    assertTrue("Expected EncryptedBackupPasswordRequiredException", missingPasswordThrown)

    var wrongPasswordThrown = false
    try {
      ZipBackupManager.readZipBackup(context, encryptedUri, password = "FalschesPasswort")
    } catch (_: InvalidBackupPasswordException) {
      wrongPasswordThrown = true
    }
    assertTrue("Expected InvalidBackupPasswordException", wrongPasswordThrown)

    sourcePhoto.delete()
    val restored = ZipBackupManager.readZipBackup(context, encryptedUri, password = "StarkesPasswort!42")
    assertTrue(restored.wasEncrypted)
    assertEquals(1, restored.restoredPhotosCount)
    assertEquals("Secret GmbH", restored.restoredCompanyName)
    assertTrue(restored.backupJson.contains("Verschlüsseltes Audit"))
  }

  @Test
  fun `evidence photo storage cleans up only unreferenced files inside evidence directory`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val evidenceDir = File(context.filesDir, "evidence").apply { mkdirs() }
    evidenceDir.listFiles()?.forEach { it.delete() }

    val keptFile = File(evidenceDir, "kept.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
    val orphanFile = File(evidenceDir, "orphan.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }
    val outsideFile = File(context.cacheDir, "outside.jpg").apply { writeBytes(byteArrayOf(7, 8, 9)) }

    val deleted = EvidencePhotoStorage.cleanupUnreferencedPhotos(
      context = context,
      referencedUris = setOf(Uri.fromFile(keptFile).toString())
    )
    assertEquals(1, deleted)
    assertTrue(keptFile.exists())
    assertFalse(orphanFile.exists())

    // Must refuse to delete files outside filesDir/evidence
    assertFalse(EvidencePhotoStorage.deletePhotoIfOwned(context, Uri.fromFile(outsideFile).toString()))
    assertTrue(outsideFile.exists())
    assertTrue(EvidencePhotoStorage.deletePhotoIfOwned(context, Uri.fromFile(keptFile).toString()))
    assertFalse(keptFile.exists())
  }

  @Test
  fun `writeCsvReportFile creates utf8 bom file with escaped cells`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val audit = AuditEntity(id = 12L, title = "Bäckerei Süd", category = "HACCP", inspectorName = "Max", companyName = "GmbH")
    val items = listOf(
      ChecklistItemEntity(id = 1L, auditId = 12L, question = "=SUM(A1)", category = "Hygiene", status = "Failed", severity = "Critical", deadlineDays = 3, notes = "Kühlung defekt")
    )

    val csvFile = writeCsvReportFile(context, audit, items)
    assertTrue(csvFile.exists() && csvFile.name.endsWith(".csv"))
    val content = csvFile.readText(Charsets.UTF_8)
    assertTrue(content.startsWith("\uFEFF"))
    assertTrue(content.contains("\"'=SUM(A1)\""))
    assertTrue(content.contains("Kühlung defekt"))
  }

  @Test
  fun `cleanupOldExportCaches deletes stale cache files and keeps recent ones`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val staleFile = File(exportsDir, "old.pdf").apply {
      writeBytes(byteArrayOf(1, 2))
      setLastModified(1_000L)
    }
    val freshFile = File(exportsDir, "fresh.pdf").apply {
      writeBytes(byteArrayOf(3, 4))
    }

    val deleted = EvidencePhotoStorage.cleanupOldExportCaches(context)
    assertTrue(deleted >= 1)
    assertFalse(staleFile.exists())
    assertTrue(freshFile.exists())
  }

  @Test
  @Config(sdk = [36], qualifiers = "en")
  fun `english string resources load when locale is english`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("Create New Audit", context.getString(R.string.new_audit_title))
    assertEquals("Analytics & Score Trend", context.getString(R.string.analytics_title))
    assertEquals("Unlock encrypted backup", context.getString(R.string.backup_decrypt_title))
    assertEquals("Open Defects & Deadlines", context.getString(R.string.defects_title))
    assertEquals("Undo", context.getString(R.string.markup_undo))
    assertEquals("Report & PDF Export", context.getString(R.string.report_title))
    assertEquals("Biometric App Lock", context.getString(R.string.settings_biometric_title))
    assertEquals("Verify integrity", context.getString(R.string.report_verify_integrity))
    assertEquals("Sign here with your finger", context.getString(R.string.signature_placeholder))
  }
}
