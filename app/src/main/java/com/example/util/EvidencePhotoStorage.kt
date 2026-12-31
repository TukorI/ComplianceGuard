package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min

/**
 * Stores selected or captured evidence photos in app-private storage,
 * handles safe cleanup, image dimension queries, and file hashing.
 */
object EvidencePhotoStorage {
    private const val MAX_DIMENSION_PX = 1600
    private const val JPEG_QUALITY = 85

    fun createTempCameraUri(context: Context): Pair<File, Uri> {
        val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(cameraDir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return file to uri
    }

    fun resolveLocalFile(photoUri: String): File? {
        if (photoUri.isBlank()) return null
        val parsed = runCatching { Uri.parse(photoUri) }.getOrNull() ?: return null
        return when (parsed.scheme) {
            "file" -> parsed.path?.let(::File)?.takeIf { it.exists() && it.isFile }
            null -> File(photoUri).takeIf { it.exists() && it.isFile }
            else -> null
        }
    }

    fun readImageDimensions(context: Context, photoUri: String): Pair<Int, Int>? {
        if (photoUri.isBlank()) return null
        return try {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val localFile = resolveLocalFile(photoUri)
            if (localFile != null) {
                BitmapFactory.decodeFile(localFile.absolutePath, options)
            } else {
                context.contentResolver.openInputStream(Uri.parse(photoUri))?.use { input ->
                    BitmapFactory.decodeStream(input, null, options)
                }
            }
            if (options.outWidth > 0 && options.outHeight > 0) {
                options.outWidth to options.outHeight
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun sha256OfLocalFile(photoUri: String): String {
        val file = resolveLocalFile(photoUri) ?: return ""
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            ""
        }
    }

    fun deletePhotoIfOwned(context: Context, photoUri: String): Boolean {
        val file = resolveLocalFile(photoUri) ?: return false
        val evidenceDir = File(context.filesDir, "evidence")
        val canonicalEvidence = runCatching { evidenceDir.canonicalFile }.getOrNull() ?: return false
        val canonicalTarget = runCatching { file.canonicalFile }.getOrNull() ?: return false
        if (canonicalTarget.parentFile != canonicalEvidence) return false
        return runCatching { canonicalTarget.delete() }.getOrDefault(false)
    }

    fun cleanupUnreferencedPhotos(context: Context, referencedUris: Set<String>): Int {
        val evidenceDir = File(context.filesDir, "evidence")
        if (!evidenceDir.exists()) return 0
        val referencedPaths = referencedUris.mapNotNull { uri ->
            resolveLocalFile(uri)?.let { runCatching { it.canonicalPath }.getOrNull() }
        }.toSet()
        var deletedCount = 0
        evidenceDir.listFiles()?.forEach { file ->
            if (file.isFile) {
                val canonical = runCatching { file.canonicalPath }.getOrNull()
                if (canonical != null && !referencedPaths.contains(canonical)) {
                    if (runCatching { file.delete() }.getOrDefault(false)) {
                        deletedCount++
                    }
                }
            }
        }
        return deletedCount
    }

    fun cleanupOldExportCaches(
        context: Context,
        maxAgeMillis: Long = 24L * 60L * 60L * 1000L,
        nowMillis: Long = System.currentTimeMillis()
    ): Int {
        val dirs = listOf("reports", "exports", "camera", "backup_tmp")
        var deleted = 0
        dirs.forEach { name ->
            val dir = File(context.cacheDir, name)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile && (nowMillis - file.lastModified()) > maxAgeMillis) {
                        if (runCatching { file.delete() }.getOrDefault(false)) {
                            deleted++
                        }
                    }
                }
            }
        }
        return deleted
    }

    fun loadScaledBitmap(context: Context, photoUri: String, maxDimensionPx: Int = 360): Bitmap? {
        if (photoUri.isBlank()) return null
        return try {
            val localFile = resolveLocalFile(photoUri)
            val raw = if (localFile != null) {
                BitmapFactory.decodeFile(localFile.absolutePath)
            } else {
                decodeBitmap(context, Uri.parse(photoUri), maxDimensionPx)
            } ?: return null
            val scaled = scaleDown(raw, maxDimensionPx)
            if (scaled !== raw) {
                raw.recycle()
            }
            scaled
        } catch (_: Exception) {
            null
        }
    }

    fun persistPhoto(context: Context, itemId: Long, sourceUri: Uri): String? {
        return try {
            val rawBitmap = decodeBitmap(context, sourceUri, MAX_DIMENSION_PX) ?: return null
            val scaled = scaleDown(rawBitmap, MAX_DIMENSION_PX)
            val evidenceDir = File(context.filesDir, "evidence").apply { mkdirs() }
            val targetFile = File(evidenceDir, "item_${itemId}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(targetFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            if (scaled !== rawBitmap) {
                scaled.recycle()
            }
            rawBitmap.recycle()
            Uri.fromFile(targetFile).toString()
        } catch (_: Exception) {
            null
        }
    }

    fun persistBitmap(context: Context, prefix: String, bitmap: Bitmap): String? {
        return try {
            val scaled = scaleDown(bitmap, MAX_DIMENSION_PX)
            val evidenceDir = File(context.filesDir, "evidence").apply { mkdirs() }
            val safePrefix = prefix.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "finding" }
            val targetFile = File(evidenceDir, "${safePrefix}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(targetFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            if (scaled !== bitmap) {
                scaled.recycle()
            }
            Uri.fromFile(targetFile).toString()
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun decodeBitmap(context: Context, uri: Uri, maxDimensionPx: Int): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = max(info.size.width, info.size.height)
                if (longest > maxDimensionPx) {
                    val sample = max(1, longest / maxDimensionPx)
                    decoder.setTargetSampleSize(sample)
                }
            }
        } else {
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
    }

    private fun scaleDown(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxDimension || longest <= 0) return bitmap
        val ratio = min(maxDimension.toFloat() / bitmap.width, maxDimension.toFloat() / bitmap.height)
        val width = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val height = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }
}
