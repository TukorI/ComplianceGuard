package com.example.util

import android.content.Context
import android.net.Uri
import com.example.data.BrandingConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Locale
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
    val restoredTemplatesJson: String? = null,
    val hasBrandingMetadata: Boolean = false,
    val wasEncrypted: Boolean = false
)

class EncryptedBackupPasswordRequiredException(
    message: String = if (Locale.getDefault().language.equals("de", ignoreCase = true)) {
        "Dieses Backup ist passwortgeschützt. Bitte geben Sie das Passwort ein."
    } else {
        "This backup is password-protected. Please enter the password."
    }
) : IllegalStateException(message)

class InvalidBackupPasswordException(
    message: String = if (Locale.getDefault().language.equals("de", ignoreCase = true)) {
        "Falsches Passwort oder beschädigte Backup-Datei."
    } else {
        "Wrong password or corrupted backup file."
    }
) : IllegalStateException(message)

/**
 * Creates and reads full ZIP backups (backup.json + templates.json + evidence photos + branding/logo).
 * Supports streaming AES-256-GCM encryption (PBKDF2WithHmacSHA256) with low memory footprint
 * and guards against Zip-Slip traversal and oversized archives.
 */
object ZipBackupManager {
    private const val ENTRY_BACKUP_JSON = "backup.json"
    private const val ENTRY_TEMPLATES_JSON = "templates.json"
    private const val ENTRY_BRANDING_JSON = "branding.json"
    private const val ENTRY_BRANDING_LOGO = "branding/company_logo.png"
    private const val DIR_EVIDENCE = "evidence"
    private const val MAX_ENTRY_BYTES = 25L * 1024L * 1024L // 25 MB per file safety cap
    private const val MAX_TOTAL_BYTES = 250L * 1024L * 1024L // 250 MB total safety cap
    private const val IO_BUFFER_SIZE = 64 * 1024

    private val ENCRYPTED_MAGIC = "CGENC1".toByteArray(StandardCharsets.US_ASCII)
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 120_000
    private const val KEY_BITS = 256

    private fun isGerman(): Boolean = Locale.getDefault().language.equals("de", ignoreCase = true)

    fun writeZipBackup(
        context: Context,
        targetUri: Uri,
        backupJson: String,
        branding: BrandingConfig,
        password: String = "",
        templatesJson: String = ""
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
            ?: throw IllegalStateException(
                if (isGerman()) "Ziel-Datei konnte nicht geöffnet werden." else "Could not open destination file."
            )

        if (password.isBlank()) {
            output.use { rawOut ->
                ZipOutputStream(BufferedOutputStream(rawOut)).use { zos ->
                    writeZipEntries(zos, rewrittenRoot, branding, filesToPack, templatesJson)
                }
            }
        } else {
            val tmpDir = File(context.cacheDir, "backup_tmp").apply { mkdirs() }
            val tempZip = File.createTempFile("cg_plain_", ".zip", tmpDir)
            try {
                FileOutputStream(tempZip).use { fos ->
                    ZipOutputStream(BufferedOutputStream(fos)).use { zos ->
                        writeZipEntries(zos, rewrittenRoot, branding, filesToPack, templatesJson)
                    }
                }
                output.use { rawOut ->
                    BufferedOutputStream(rawOut).use { bufferedOut ->
                        FileInputStream(tempZip).use { plainIn ->
                            encryptStream(plainIn, bufferedOut, password)
                        }
                        bufferedOut.flush()
                    }
                }
            } finally {
                runCatching { tempZip.delete() }
            }
        }
        return filesToPack.size
    }

    private fun writeZipEntries(
        zos: ZipOutputStream,
        rewrittenRoot: JSONObject,
        branding: BrandingConfig,
        filesToPack: Map<String, File>,
        templatesJson: String
    ) {
        // 1. backup.json
        zos.putNextEntry(ZipEntry(ENTRY_BACKUP_JSON))
        zos.write(rewrittenRoot.toString(2).toByteArray(StandardCharsets.UTF_8))
        zos.closeEntry()

        // 2. templates.json (custom checklist templates)
        if (templatesJson.isNotBlank()) {
            zos.putNextEntry(ZipEntry(ENTRY_TEMPLATES_JSON))
            zos.write(templatesJson.toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }

        // 3. branding.json + optional logo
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

        // 4. evidence photos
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
        val rawInput = context.contentResolver.openInputStream(sourceUri)
            ?: throw IllegalStateException(
                if (isGerman()) "Backup-Datei konnte nicht geöffnet werden." else "Could not open backup file."
            )

        val tmpDir = File(context.cacheDir, "backup_tmp").apply { mkdirs() }
        var tempDecryptedZip: File? = null
        var encrypted = false

        try {
            val pushback = PushbackInputStream(BufferedInputStream(rawInput), ENCRYPTED_MAGIC.size)
            val magicProbe = ByteArray(ENCRYPTED_MAGIC.size)
            val probeRead = readFully(pushback, magicProbe)
            encrypted = probeRead == ENCRYPTED_MAGIC.size && magicProbe.contentEquals(ENCRYPTED_MAGIC)

            val zipStream: InputStream = if (encrypted) {
                if (password.isBlank()) {
                    pushback.close()
                    throw EncryptedBackupPasswordRequiredException()
                }
                val decryptedFile = File.createTempFile("cg_dec_", ".zip", tmpDir)
                tempDecryptedZip = decryptedFile
                pushback.use { encIn ->
                    FileOutputStream(decryptedFile).use { decOut ->
                        BufferedOutputStream(decOut).use { bufferedDecOut ->
                            decryptStreamAfterMagic(encIn, bufferedDecOut, password, MAX_TOTAL_BYTES)
                            bufferedDecOut.flush()
                        }
                    }
                }
                BufferedInputStream(FileInputStream(decryptedFile))
            } else {
                if (probeRead > 0) {
                    pushback.unread(magicProbe, 0, probeRead)
                }
                pushback
            }

            return extractZipStream(context, zipStream, encrypted)
        } finally {
            runCatching { tempDecryptedZip?.delete() }
        }
    }

    private fun extractZipStream(
        context: Context,
        zipInput: InputStream,
        wasEncrypted: Boolean
    ): ZipBackupImportResult {
        val evidenceDir = File(context.filesDir, DIR_EVIDENCE).apply { mkdirs() }
        val brandingDir = File(context.filesDir, "branding").apply { mkdirs() }
        val evidenceCanonical = evidenceDir.canonicalPath + File.separator

        var backupJsonText: String? = null
        var templatesJsonText: String? = null
        var brandingJsonText: String? = null
        var restoredLogoPath: String? = null
        val restoredPhotoMap = mutableMapOf<String, String>()
        var totalBytesRead = 0L

        ZipInputStream(zipInput).use { zis ->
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
                        name == ENTRY_TEMPLATES_JSON -> {
                            val bytes = readBoundedBytes(zis, MAX_ENTRY_BYTES)
                            totalBytesRead += bytes.size
                            templatesJsonText = String(bytes, StandardCharsets.UTF_8)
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
                                throw SecurityException(
                                    if (isGerman()) "Ungültiger Dateipfad im Backup." else "Invalid file path in backup."
                                )
                            }
                            val written = copyBoundedToFile(zis, targetFile, MAX_ENTRY_BYTES)
                            totalBytesRead += written
                            restoredPhotoMap[name] = Uri.fromFile(targetFile).toString()
                        }
                    }
                    if (totalBytesRead > MAX_TOTAL_BYTES) {
                        throw IllegalStateException(
                            if (isGerman()) "Backup überschreitet das Größenlimit." else "Backup exceeds size limit."
                        )
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val rawBackup = backupJsonText
            ?: throw IllegalStateException(
                if (isGerman()) "Im Backup fehlt die Datei backup.json." else "Backup is missing backup.json."
            )

        val root = JSONObject(rawBackup)
        val auditsArray = root.optJSONArray("audits") ?: JSONArray()
        for (i in 0 until auditsArray.length()) {
            val auditObj = auditsArray.optJSONObject(i) ?: continue
            val itemsArray = auditObj.optJSONArray("items") ?: continue
            for (j in 0 until itemsArray.length()) {
                val itemObj = itemsArray.optJSONObject(j) ?: continue
                val zipEntryKey = itemObj.optString("photoZipEntry", "")
                val restoredUri = if (zipEntryKey.isNotBlank()) restoredPhotoMap[zipEntryKey] else null
                if (restoredUri != null) {
                    itemObj.put("photoUri", restoredUri)
                } else {
                    val existingUri = itemObj.optString("photoUri", "")
                    if (existingUri.isNotBlank() && EvidencePhotoStorage.resolveLocalFile(existingUri) == null) {
                        itemObj.put("photoUri", "")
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
            restoredTemplatesJson = templatesJsonText,
            hasBrandingMetadata = brandingObj != null,
            wasEncrypted = wasEncrypted
        )
    }

    internal fun hasEncryptedHeader(bytes: ByteArray): Boolean {
        if (bytes.size < ENCRYPTED_MAGIC.size + SALT_BYTES + IV_BYTES + 16) return false
        for (i in ENCRYPTED_MAGIC.indices) {
            if (bytes[i] != ENCRYPTED_MAGIC[i]) return false
        }
        return true
    }

    private fun encryptStream(plainIn: InputStream, out: OutputStream, password: String) {
        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val key = deriveAesKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))

        out.write(ENCRYPTED_MAGIC)
        out.write(salt)
        out.write(iv)

        val buffer = ByteArray(IO_BUFFER_SIZE)
        while (true) {
            val read = plainIn.read(buffer)
            if (read <= 0) break
            val encryptedChunk = cipher.update(buffer, 0, read)
            if (encryptedChunk != null && encryptedChunk.isNotEmpty()) {
                out.write(encryptedChunk)
            }
        }
        val finalBlock = cipher.doFinal()
        if (finalBlock != null && finalBlock.isNotEmpty()) {
            out.write(finalBlock)
        }
    }

    private fun decryptStreamAfterMagic(
        encIn: InputStream,
        plainOut: OutputStream,
        password: String,
        maxEncryptedBytes: Long
    ) {
        val salt = ByteArray(SALT_BYTES)
        val iv = ByteArray(IV_BYTES)
        if (readFully(encIn, salt) != SALT_BYTES || readFully(encIn, iv) != IV_BYTES) {
            throw InvalidBackupPasswordException()
        }
        try {
            val key = deriveAesKey(password, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))

            val buffer = ByteArray(IO_BUFFER_SIZE)
            var totalRead = 0L
            while (true) {
                val read = encIn.read(buffer)
                if (read <= 0) break
                totalRead += read
                if (totalRead > maxEncryptedBytes) {
                    throw IllegalStateException(
                        if (isGerman()) "Backup überschreitet das Größenlimit." else "Backup exceeds size limit."
                    )
                }
                val plainChunk = cipher.update(buffer, 0, read)
                if (plainChunk != null && plainChunk.isNotEmpty()) {
                    plainOut.write(plainChunk)
                }
            }
            val finalBlock = cipher.doFinal()
            if (finalBlock != null && finalBlock.isNotEmpty()) {
                plainOut.write(finalBlock)
            }
        } catch (_: GeneralSecurityException) {
            throw InvalidBackupPasswordException()
        }
    }

    private fun readFully(input: InputStream, target: ByteArray): Int {
        var offset = 0
        while (offset < target.size) {
            val read = input.read(target, offset, target.size - offset)
            if (read <= 0) break
            offset += read
        }
        return offset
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

    private fun readBoundedBytes(zis: ZipInputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = zis.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalStateException(
                    if (isGerman()) "Backup-Eintrag zu groß." else "Backup entry too large."
                )
            }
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
                    throw IllegalStateException(
                        if (isGerman()) "Backup-Eintrag zu groß." else "Backup entry too large."
                    )
                }
                out.write(buffer, 0, read)
            }
        }
        return total
    }
}
