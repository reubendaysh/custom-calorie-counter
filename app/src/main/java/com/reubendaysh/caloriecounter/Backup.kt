package com.reubendaysh.caloriecounter

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private const val FILE = "calorie-backup.zip"

// Keeps one zip (foods.json plus the photos) in a folder you pick. It isn't part of
// the app's storage, so uninstalling the app leaves it there.
class Backup(private val context: Context, private val store: Store) {
    private val prefs = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
    private val resolver = context.contentResolver

    private val folder: Uri? get() = prefs.getString("folder", null)?.let(Uri::parse)
    val on get() = folder != null
    val failed get() = prefs.getBoolean("failed", false)

    // Anything already backed up in the folder is brought in BEFORE we write to it,
    // so choosing your old folder after reinstalling restores your foods.
    // Returns how many came back, or null if it didn't work.
    fun choose(uri: Uri): Int? = try {
        resolver.takePersistableUriPermission(uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val restored = find(uri)?.let { restore(it) } ?: 0
        prefs.edit().putString("folder", uri.toString()).apply()
        write()
        restored
    } catch (e: Exception) {
        null
    }

    fun write() {
        val tree = folder ?: return
        val foods = store.foods()
        // Never replace a good backup with an empty one.
        if (foods.isEmpty()) return
        val ok = try {
            val file = find(tree) ?: DocumentsContract.createDocument(
                resolver, document(tree), "application/zip", FILE)!!
            resolver.openOutputStream(file, "wt")!!.use { out ->
                ZipOutputStream(out).use { zip ->
                    val list = JSONArray()
                    foods.forEach {
                        list.put(JSONObject().put("id", it.id).put("name", it.name)
                            .put("calories", it.calories).put("category", it.category))
                    }
                    zip.putNextEntry(ZipEntry("foods.json"))
                    zip.write(JSONObject().put("target", store.target).put("foods", list).toString(2).toByteArray())
                    foods.map { store.photo(it.id) }.filter { it.exists() }.forEach { photo ->
                        zip.putNextEntry(ZipEntry(photo.name))
                        photo.inputStream().use { it.copyTo(zip) }
                    }
                }
            }
            true
        } catch (e: Exception) {
            false
        }
        prefs.edit().putBoolean("failed", !ok).apply()
    }

    private fun document(tree: Uri) =
        DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    private fun find(tree: Uri): Uri? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME)
        resolver.query(children, columns, null, null, null)!!.use {
            while (it.moveToNext()) {
                if (it.getString(1) == FILE) return DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0))
            }
        }
        return null
    }

    // Adds foods the app doesn't already have. Nothing on the phone gets overwritten.
    private fun restore(file: Uri): Int {
        val have = store.foods().map { it.id }.toSet()
        val photos = mutableMapOf<String, ByteArray>()
        var json: JSONObject? = null
        ZipInputStream(resolver.openInputStream(file)!!).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == "foods.json") json = JSONObject(zip.readBytes().decodeToString())
                else photos[entry.name] = zip.readBytes()
            }
        }
        val data = json ?: error("Not a backup")
        if (store.target == 0) store.target = data.getInt("target")
        val list = data.getJSONArray("foods")
        var count = 0
        for (i in 0 until list.length()) {
            val item = list.getJSONObject(i)
            val id = item.getString("id")
            if (id in have) continue
            // Only names the app itself would create, so a file can't be written anywhere else.
            val safe = File(id).name
            photos["$safe.jpg"]?.let { store.photo(safe).writeBytes(it) }
            store.save(Food(safe, item.getString("name"), item.getInt("calories"), item.getString("category")))
            count++
        }
        return count
    }
}
