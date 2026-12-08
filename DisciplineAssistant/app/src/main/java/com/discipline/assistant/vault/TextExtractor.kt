package com.discipline.assistant.vault

import android.content.Context
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** Everything here runs on-device: no document bytes leave the phone during extraction. */
object TextExtractor {
    private const val MAX_CHARS = 2_000_000
    private val TEXT_EXT = setOf("txt", "md", "csv", "json", "log", "xml", "html", "rtf", "yaml", "yml")
    private val IMG_EXT = setOf("png", "jpg", "jpeg", "webp", "bmp")
    @Volatile private var pdfReady = false

    suspend fun extract(ctx: Context, name: String, mime: String?, bytes: ByteArray): String =
        withContext(Dispatchers.IO) {
            val ext = name.substringAfterLast('.', "").lowercase()
            val raw = when {
                ext in TEXT_EXT || mime?.startsWith("text/") == true -> String(bytes, Charsets.UTF_8)
                ext == "pdf" || mime == "application/pdf" -> pdf(ctx, bytes)
                ext == "docx" -> docx(bytes)
                ext in IMG_EXT || mime?.startsWith("image/") == true -> ocr(bytes)
                else -> ""
            }
            raw.replace("\u0000", "").trim().take(MAX_CHARS)
        }

    private fun pdf(ctx: Context, bytes: ByteArray): String {
        if (!pdfReady) {
            PDFBoxResourceLoader.init(ctx.applicationContext)
            pdfReady = true
        }
        // Scanned (image-only) PDFs yield "" here; OCR for them is not implemented.
        return PDDocument.load(bytes).use { PDFTextStripper().getText(it) }
    }

    private fun docx(bytes: ByteArray): String {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                if (e.name == "word/document.xml") {
                    return zip.readBytes().toString(Charsets.UTF_8)
                        .replace("</w:p>", "\n")
                        .replace("<w:tab/>", "\t")
                        .replace(Regex("<[^>]+>"), "")
                        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                        .replace("&quot;", "\"").replace("&apos;", "'")
                }
                e = zip.nextEntry
            }
        }
        return ""
    }

    private suspend fun ocr(bytes: ByteArray): String {
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return ""
        val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            rec.process(InputImage.fromBitmap(bmp, 0)).await().text
        } finally {
            rec.close()
        }
    }
}
