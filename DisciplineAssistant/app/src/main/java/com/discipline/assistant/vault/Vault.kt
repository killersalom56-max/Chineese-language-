package com.discipline.assistant.vault

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.security.crypto.EncryptedFile
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class VaultDoc(val id: String, val name: String, val mime: String, val addedAt: Long, val chars: Int)
data class Snippet(val docName: String, val text: String)

/**
 * Local-only document vault. Original files, extracted text and the index are each encrypted
 * with AES-256-GCM (Jetpack Security EncryptedFile, key held in the Android Keystore).
 * Files live in the app-private directory and are excluded from backups.
 */
class Vault(private val ctx: Context) {
    private val dir = File(ctx.filesDir, "vault").apply { mkdirs() }
    private val masterKey = MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()

    private fun enc(f: File) = EncryptedFile.Builder(
        ctx, f, masterKey, EncryptedFile.FileEncryptionScheme.AES256_GCM_HKDF_4KB
    ).build()

    private fun write(f: File, bytes: ByteArray) {
        if (f.exists()) f.delete() // EncryptedFile refuses to overwrite
        enc(f).openFileOutput().use { it.write(bytes) }
    }

    private fun read(f: File): ByteArray = enc(f).openFileInput().use { it.readBytes() }

    @Synchronized
    fun list(): List<VaultDoc> {
        val idx = File(dir, "index.json")
        if (!idx.exists()) return emptyList()
        val arr = JSONArray(String(read(idx)))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            VaultDoc(o.getString("id"), o.getString("name"), o.getString("mime"), o.getLong("at"), o.getInt("chars"))
        }.sortedByDescending { it.addedAt }
    }

    private fun saveIndex(docs: List<VaultDoc>) {
        val arr = JSONArray()
        docs.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("mime", it.mime)
                .put("at", it.addedAt).put("chars", it.chars))
        }
        write(File(dir, "index.json"), arr.toString().toByteArray())
    }

    suspend fun import(uri: Uri): VaultDoc = withContext(Dispatchers.IO) {
        val cr = ctx.contentResolver
        val name = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "document"
        val mime = cr.getType(uri) ?: "application/octet-stream"
        val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: error("Cannot read file")
        require(bytes.size <= 50 * 1024 * 1024) { "File is larger than 50 MB" }

        val text = TextExtractor.extract(ctx, name, mime, bytes)
        val id = UUID.randomUUID().toString()
        write(File(dir, "$id.bin"), bytes)
        write(File(dir, "$id.txt"), text.toByteArray())

        val doc = VaultDoc(id, name, mime, System.currentTimeMillis(), text.length)
        synchronized(this@Vault) { saveIndex(list() + doc) }
        doc
    }

    @Synchronized
    fun delete(id: String) {
        File(dir, "$id.bin").delete()
        File(dir, "$id.txt").delete()
        saveIndex(list().filter { it.id != id })
    }

    fun readText(id: String): String = File(dir, "$id.txt").let { if (it.exists()) String(read(it)) else "" }

    /** Plain keyword scoring over ~800-char chunks; fine for a personal-scale vault. */
    fun search(query: String, limit: Int = 3): List<Snippet> {
        val terms = query.lowercase().split(Regex("\\W+")).filter { it.length > 2 }.toSet()
        if (terms.isEmpty()) return emptyList()
        val scored = mutableListOf<Pair<Int, Snippet>>()
        for (doc in list()) {
            val text = readText(doc.id)
            var i = 0
            while (i < text.length) {
                val chunk = text.substring(i, minOf(i + 800, text.length))
                val lower = chunk.lowercase()
                val score = terms.sumOf { t -> lower.windowed(t.length).count { it == t } }
                if (score > 0) scored += score to Snippet(doc.name, chunk)
                i += 700 // 100-char overlap
            }
        }
        return scored.sortedByDescending { it.first }.take(limit).map { it.second }
    }

    @Synchronized
    fun wipe() {
        dir.listFiles()?.forEach { it.delete() }
    }
}
