package com.example.reader

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.text.font.FontFamily
import com.example.data.local.CustomFontRecord
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LiterataFamily
import com.example.ui.theme.PlusJakartaSansFamily
import java.io.File

class FontManager(private val context: Context) {

    private val fontsDir: File
        get() = File(context.filesDir, "fonts").apply { if (!exists()) mkdirs() }

    private val cache = mutableMapOf<String, FontFamily>()

    fun importFont(uri: Uri): Result<CustomFontRecord> = runCatching {
        val rawName = queryDisplayName(uri) ?: "custom_font_${System.currentTimeMillis()}.ttf"
        val ext = rawName.substringAfterLast('.', "").lowercase()
        require(ext == "ttf" || ext == "otf") { "Please select a .ttf or .otf font file." }

        val cleanBase = rawName.substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9 _-]"), "")
            .trim()
            .ifBlank { "Custom Font" }
        val safeFileName = "${cleanBase.lowercase().replace(Regex("\\s+"), "_")}_${System.currentTimeMillis() % 10000}.$ext"
        val destFile = File(fontsDir, safeFileName)

        context.contentResolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { output -> input.copyTo(output) }
        } ?: error("Unable to open the selected font file.")

        // Validate that Android can load this typeface before saving it
        val tf = Typeface.createFromFile(destFile)
        require(tf != null) { "The selected file could not be loaded as a font." }
        cache[safeFileName] = FontFamily(tf)

        CustomFontRecord(displayName = cleanBase, fileName = safeFileName)
    }

    fun deleteFontFile(fileName: String) {
        cache.remove(fileName)
        runCatching { File(fontsDir, fileName).delete() }
    }

    fun resolveFontFamily(fontKey: String): FontFamily {
        return when {
            fontKey == "serif" -> LiterataFamily
            fontKey == "sans" -> PlusJakartaSansFamily
            fontKey == "mono" -> JetBrainsMonoFamily
            fontKey.startsWith("custom:") -> {
                val fileName = fontKey.removePrefix("custom:")
                cache[fileName] ?: loadCustomFont(fileName) ?: LiterataFamily
            }
            else -> LiterataFamily
        }
    }

    private fun loadCustomFont(fileName: String): FontFamily? {
        val file = File(fontsDir, fileName)
        if (!file.exists()) return null
        return runCatching {
            val tf = Typeface.createFromFile(file)
            FontFamily(tf).also { cache[fileName] = it }
        }.getOrNull()
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
