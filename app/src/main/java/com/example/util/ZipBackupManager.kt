package com.example.util

import android.content.Context
import android.net.Uri
import com.example.data.BrandingConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class ZipBackupImportResult(
    val backupJson: String,
    val restoredPhotosCount: Int,
    val restoredCompanyName: String?,
    val restoredFooterText: String?,
    val restoredLogoPath: String?,
    val wasEncrypted: Boolean = false
)

class EncryptedBackupPasswordRequiredException :
    IllegalStateException("Dieses Backup ist passwortgeschützt. Bitte geben Sie das Passwort ein.")

class InvalidBackupPasswordException :
    IllegalStateException("Falsches Passwort oder beschädigte Backup-Datei.")

/**
 * Erstellt und liest vollständige ZIP-Backups (backup.json + Beweisfotos + optionales Branding/Logo).
 * Unterstützt optional eine AES-256-GCM-Verschlüsselung (PBKDF2WithHmacSHA256) rein mit Standard-Android-Kryptografie.
 * Schützt beim Import vor Zip-Slip-Pfadtraversal und übergroßen Einträgen.
 */
object ZipBackupManager {
    private const val ENTRY_BACKUP_JSON = "backup.json"
    private const val ENTRY_BRANDING_JSON = "branding.json"
    private const val ENTRY_BRANDING_LOGO = "branding/company_logo.png"
    private const val DIR_EVIDENCE = "evidence"
    private const val MAX_ENTRY_BYTES = 25L * 1024L * 1024L // 25 MB per file safety cap
    private const val MAX_TOTAL_BYTES = 250L * 1024L * 1024L // 250 MB total safety cap

    private val ENCRYPTED_MAGIC = "CGENC1".toByteArray(StandardCharsets.US_ASCII)
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 120_000
    private const val KEY_BITS = 256

    fun writeZipBackup(
        context: Context,
        targetUri: Uri,
        backupJson: String,
        branding: BrandingConfig,
        password: String = ""
    ): Int {
        val rewrittenRoot = JSONObject(backupJson)
        val auditsArray = rewrittenRoot.optJSONArray("audits") ?: JSONArray()
        val filesToPack = linkedMapOf<String, File>()

        for (i in 0 until auditsArray.length()) {
            val auditObj = auditsArray.optJSONObject(i) ?: continue
            val itemsArray = auditObj.optJSONArray("items") ?: continue
            for (j in 0 until itemsArray.length()) {
                val itemObj = itemsArray.optJSONObject(j) ?: continue
                val originalUri = itemObj.optString("photoUri", "")
                val localFile = EvidencePhotoStorage.resolveLocalFile(originalUri)
                if (localFile != null && localFile.exists()) {
                    val safeFileName = sanitizeFileName(localFile.name)
                    val entryName = "$DIR_EVIDENCE/$safeFileName"
                    filesToPack[entryName] = localFile
                    itemObj.put("photoZipEntry", entryName)
                }
            }
        }

        val output = context.contentResolver.openOutputStream(targetUri)
            ?: throw IllegalStateException("Ziel-Datei konnte nicht geöffnet werden.")

        if (password.isBlank()) {
            output.use { rawOut ->
                ZipOutputStream(BufferedOutputStream(rawOut)).use { zos ->
                    writeZipEntries(zos, rewrittenRoot, branding, filesToPack)
                }
            }
        } else {
            val zipBuffer = ByteArrayOutputStream()
            ZipOutputStream(BufferedOutputStream(zipBuffer)).use { zos ->
                writeZipEntries(zos, rewrittenRoot, branding, filesToPack)
            }
            val encryptedBytes = encryptBytes(zipBuffer.toByteArray(), password)
            output.use { rawOut ->
                rawOut.write(encryptedBytes)
                rawOut.flush()
            }
        }
        return filesToPack.size
    }

    private fun writeZipEntries(
        zos: ZipOutputStream,
        rewrittenRoot: JSONObject,
        branding: BrandingConfig,
        filesToPack: Map<String, File>
    ) {
        // 1. backup.json
        zos.putNextEntry(ZipEntry(ENTRY_BACKUP_JSON))
        zos.write(rewrittenRoot.toString(2).toByteArray(StandardCharsets.UTF_8))
        zos.closeEntry()

        // 2. branding.json + optional logo
        val brandingJson = JSONObject()
            .put("companyDisplayName", branding.companyDisplayName)
            .put("reportFooterText", branding.reportFooterText)
        zos.putNextEntry(ZipEntry(ENTRY_BRANDING_JSON))
        zos.write(brandingJson.toString(2).toByteArray(StandardCharsets.UTF_8))
        zos.closeEntry()

        if (branding.logoPath.isNotBlank()) {
            val logoFile = File(branding.logoPath)
            if (logoFile.exists()) {
                zos.putNextEntry(ZipEntry(ENTRY_BRANDING_LOGO))
                logoFile.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }

        // 3. evidence photos
        filesToPack.forEach { (entryName, file) ->
            zos.putNextEntry(ZipEntry(entryName))
            file.inputStream().use { it.copyTo(zos) }
            zos.closeEntry()
        }
    }

    fun readZipBackup(
        context: Context,
        sourceUri: Uri,
        password: String = ""
    ): ZipBackupImportResult {
        val rawBytes = context.contentResolver.openInputStream(sourceUri)?.use { input ->
            readAllBounded(input, MAX_TOTAL_BYTES)
        } ?: throw IllegalStateException("Backup-Datei konnte nicht geöffnet werden.")

        val encrypted = hasEncryptedHeader(rawBytes)
        val zipBytes = if (encrypted) {
            if (password.isBlank()) {
                throw EncryptedBackupPasswordRequiredException()
            }
            decryptBytes(rawBytes, password)
        } else {
            rawBytes
        }

        val evidenceDir = File(context.filesDir, DIR_EVIDENCE).apply { mkdirs() }
        val brandingDir = File(context.filesDir, "branding").apply { mkdirs() }
        val evidenceCanonical = evidenceDir.canonicalPath + File.separator

        var backupJsonText: String? = null
        var brandingJsonText: String? = null
        var restoredLogoPath: String? = null
        val restoredPhotoMap = mutableMapOf<String, String>()
        var totalBytesRead = 0L

        ZipInputStream(BufferedInputStream(ByteArrayInputStream(zipBytes))).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val name = entry.name
                    when {
                        name == ENTRY_BACKUP_JSON -> {
                            val bytes = readBoundedBytes(zis, MAX_ENTRY_BYTES)
                            totalBytesRead += bytes.size
                            backupJsonText = String(bytes, StandardCharsets.UTF_8)
                        }
                        name == ENTRY_BRANDING_JSON -> {
                            val bytes = readBoundedBytes(zis, MAX_ENTRY_BYTES)
                            totalBytesRead += bytes.size
                            brandingJsonText = String(bytes, StandardCharsets.UTF_8)
                        }
                        name == ENTRY_BRANDING_LOGO -> {
                            val logoFile = File(brandingDir, "company_logo.png")
                            val written = copyBoundedToFile(zis, logoFile, MAX_ENTRY_BYTES)
                            totalBytesRead += written
                            restoredLogoPath = logoFile.absolutePath
                        }
                        name.startsWith("$DIR_EVIDENCE/") -> {
                            val fileName = sanitizeFileName(name.removePrefix("$DIR_EVIDENCE/"))
                            val targetFile = File(evidenceDir, fileName)
                            if (!targetFile.canonicalPath.startsWith(evidenceCanonical)) {
                                throw SecurityException("Ungültiger Dateipfad im Backup.")
                            }
                            val written = copyBoundedToFile(zis, targetFile, MAX_ENTRY_BYTES)
                            totalBytesRead += written
                            restoredPhotoMap[name] = Uri.fromFile(targetFile).toString()
                        }
                    }
                    if (totalBytesRead > MAX_TOTAL_BYTES) {
                        throw IllegalStateException("Backup überschreitet das Größenlimit.")
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val rawBackup = backupJsonText
            ?: throw IllegalStateException("Im Backup fehlt die Datei backup.json.")

        val root = JSONObject(rawBackup)
        val auditsArray = root.optJSONArray("audits") ?: JSONArray()
        for (i in 0 until auditsArray.length()) {
            val auditObj = auditsArray.optJSONObject(i) ?: continue
            val itemsArray = auditObj.optJSONArray("items") ?: continue
            for (j in 0 until itemsArray.length()) {
                val itemObj = itemsArray.optJSONObject(j) ?: continue
                val zipEntryKey = itemObj.optString("photoZipEntry", "")
                if (zipEntryKey.isNotBlank()) {
                    restoredPhotoMap[zipEntryKey]?.let { restoredUri ->
                        itemObj.put("photoUri", restoredUri)
                    }
                }
            }
        }

        val brandingObj = brandingJsonText?.let { runCatching { JSONObject(it) }.getOrNull() }
        return ZipBackupImportResult(
            backupJson = root.toString(),
            restoredPhotosCount = restoredPhotoMap.size,
            restoredCompanyName = brandingObj?.optString("companyDisplayName", ""),
            restoredFooterText = brandingObj?.optString("reportFooterText", ""),
            restoredLogoPath = restoredLogoPath,
            wasEncrypted = encrypted
        )
    }

    internal fun hasEncryptedHeader(bytes: ByteArray): Boolean {
        if (bytes.size < ENCRYPTED_MAGIC.size + SALT_BYTES + IV_BYTES + 16) return false
        for (i in ENCRYPTED_MAGIC.indices) {
            if (bytes[i] != ENCRYPTED_MAGIC[i]) return false
        }
        return true
    }

    internal fun encryptBytes(plain: ByteArray, password: String): ByteArray {
        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val key = deriveAesKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val cipherText = cipher.doFinal(plain)
        return ByteArrayOutputStream(ENCRYPTED_MAGIC.size + SALT_BYTES + IV_BYTES + cipherText.size).apply {
            write(ENCRYPTED_MAGIC)
            write(salt)
            write(iv)
            write(cipherText)
        }.toByteArray()
    }

    internal fun decryptBytes(envelope: ByteArray, password: String): ByteArray {
        val headerSize = ENCRYPTED_MAGIC.size + SALT_BYTES + IV_BYTES
        if (!hasEncryptedHeader(envelope) || envelope.size <= headerSize) {
            throw InvalidBackupPasswordException()
        }
        val salt = envelope.copyOfRange(ENCRYPTED_MAGIC.size, ENCRYPTED_MAGIC.size + SALT_BYTES)
        val iv = envelope.copyOfRange(ENCRYPTED_MAGIC.size + SALT_BYTES, headerSize)
        val cipherText = envelope.copyOfRange(headerSize, envelope.size)
        return try {
            val key = deriveAesKey(password, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(cipherText)
        } catch (_: GeneralSecurityException) {
            throw InvalidBackupPasswordException()
        }
    }

    private fun deriveAesKey(password: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        return try {
            SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    internal fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        return base.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "photo.jpg" }
    }

    private fun readAllBounded(input: InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) throw IllegalStateException("Backup überschreitet das Größenlimit.")
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun readBoundedBytes(zis: ZipInputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = zis.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) throw IllegalStateException("Backup-Eintrag zu groß.")
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun copyBoundedToFile(zis: ZipInputStream, target: File, maxBytes: Long): Long {
        var total = 0L
        FileOutputStream(target).use { out ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = zis.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    runCatching { target.delete() }
                    throw IllegalStateException("Backup-Eintrag zu groß.")
                }
                out.write(buffer, 0, read)
            }
        }
        return total
    }
}
