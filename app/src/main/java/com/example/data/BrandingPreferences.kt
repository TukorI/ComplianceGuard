package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

data class BrandingConfig(
    val companyDisplayName: String = "",
    val reportFooterText: String = "",
    val logoPath: String = ""
)

class BrandingPreferences(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadConfig(): BrandingConfig {
        val storedLogo = prefs.getString(KEY_LOGO_PATH, "").orEmpty()
        val validLogo = if (storedLogo.isNotBlank() && File(storedLogo).exists()) storedLogo else ""
        return BrandingConfig(
            companyDisplayName = prefs.getString(KEY_COMPANY_NAME, "").orEmpty(),
            reportFooterText = prefs.getString(KEY_FOOTER_TEXT, "").orEmpty(),
            logoPath = validLogo
        )
    }

    fun saveTextConfig(companyDisplayName: String, reportFooterText: String): BrandingConfig {
        val cleanName = companyDisplayName.trim().take(60)
        val cleanFooter = reportFooterText.trim().take(90)
        prefs.edit()
            .putString(KEY_COMPANY_NAME, cleanName)
            .putString(KEY_FOOTER_TEXT, cleanFooter)
            .apply()
        return loadConfig()
    }

    fun restoreFromBackup(
        companyName: String?,
        footerText: String?,
        logoPath: String?,
        clearMissingLogo: Boolean = false
    ): BrandingConfig {
        val editor = prefs.edit()
        if (companyName != null) editor.putString(KEY_COMPANY_NAME, companyName.trim().take(60))
        if (footerText != null) editor.putString(KEY_FOOTER_TEXT, footerText.trim().take(90))
        if (!logoPath.isNullOrBlank() && File(logoPath).exists()) {
            editor.putString(KEY_LOGO_PATH, logoPath)
        } else if (clearMissingLogo) {
            val storedLogo = prefs.getString(KEY_LOGO_PATH, "").orEmpty()
            if (storedLogo.isNotBlank()) {
                runCatching { File(storedLogo).delete() }
            }
            editor.remove(KEY_LOGO_PATH)
        }
        editor.apply()
        return loadConfig()
    }

    fun saveLogoFromUri(uri: Uri): BrandingConfig? {
        return try {
            val rawBitmap = decodeBitmap(uri) ?: return null
            val scaled = scaleDown(rawBitmap, MAX_LOGO_DIMENSION_PX)
            val brandingDir = File(context.filesDir, "branding").apply { mkdirs() }
            val targetFile = File(brandingDir, "company_logo.png")
            FileOutputStream(targetFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            if (scaled !== rawBitmap) {
                scaled.recycle()
            }
            rawBitmap.recycle()

            prefs.edit().putString(KEY_LOGO_PATH, targetFile.absolutePath).apply()
            loadConfig()
        } catch (_: Exception) {
            null
        }
    }

    fun clearLogo(): BrandingConfig {
        val storedLogo = prefs.getString(KEY_LOGO_PATH, "").orEmpty()
        if (storedLogo.isNotBlank()) {
            runCatching { File(storedLogo).delete() }
        }
        prefs.edit().remove(KEY_LOGO_PATH).apply()
        return loadConfig()
    }

    @Suppress("DEPRECATION")
    private fun decodeBitmap(uri: Uri): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = max(info.size.width, info.size.height)
                if (longest > MAX_LOGO_DIMENSION_PX) {
                    val sample = max(1, longest / MAX_LOGO_DIMENSION_PX)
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

    companion object {
        private const val PREFS_NAME = "compliance_guard_branding"
        private const val KEY_COMPANY_NAME = "company_display_name"
        private const val KEY_FOOTER_TEXT = "report_footer_text"
        private const val KEY_LOGO_PATH = "company_logo_path"
        private const val MAX_LOGO_DIMENSION_PX = 512
    }
}
