package com.khususiya.vault

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.security.crypto.EncryptedFile
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

data class VaultItem(
    val id: String,
    val name: String,
    val category: String, // "photo", "file", "note"
    val mimeType: String,
    val sizeBytes: Long,
    val fileNameOnDisk: String
)

object VaultManager {
    private const val PREFS_NAME = "khususiya_secure_prefs"
    private const val KEY_PIN = "pin_code"
    private const val KEY_PASSWORD = "password_code"
    private const val KEY_ITEMS = "vault_items_json"
    private const val SESSION_TIMEOUT_MS = 2 * 60 * 1000L

    @Volatile
    private var unlockedUntil: Long = 0L

    fun markSessionUnlocked() {
        unlockedUntil = System.currentTimeMillis() + SESSION_TIMEOUT_MS
    }

    fun lockSession() {
        unlockedUntil = 0L
    }

    fun isSessionUnlocked(): Boolean = System.currentTimeMillis() < unlockedUntil

    private fun masterKey(context: Context): MasterKey =
        MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

    private fun prefs(context: Context) = EncryptedSharedPreferences.create(
        context.applicationContext,
        PREFS_NAME,
        masterKey(context),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun verifyCredential(context: Context, input: String): Boolean {
        val p = prefs(context)
        val pin = p.getString(KEY_PIN, "1234") ?: "1234"
        val pass = p.getString(KEY_PASSWORD, "khususiya123") ?: "khususiya123"
        return input == pin || input == pass
    }

    fun setPin(context: Context, newPin: String) {
        prefs(context).edit().putString(KEY_PIN, newPin).apply()
    }

    private fun vaultDir(context: Context): File {
        val dir = File(context.applicationContext.filesDir, "encrypted_vault")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun listItems(context: Context): List<VaultItem> {
        val raw = prefs(context).getString(KEY_ITEMS, "[]") ?: "[]"
        val arr = JSONArray(raw)
        val list = mutableListOf<VaultItem>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                VaultItem(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    category = o.getString("category"),
                    mimeType = o.getString("mimeType"),
                    sizeBytes = o.getLong("sizeBytes"),
                    fileNameOnDisk = o.getString("fileNameOnDisk")
                )
            )
        }
        return list
    }

    private fun saveItems(context: Context, items: List<VaultItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("category", item.category)
                put("mimeType", item.mimeType)
                put("sizeBytes", item.sizeBytes)
                put("fileNameOnDisk", item.fileNameOnDisk)
            })
        }
        prefs(context).edit().putString(KEY_ITEMS, arr.toString()).apply()
    }

    fun importFromUri(context: Context, uri: Uri, category: String): VaultItem? {
        val resolver = context.contentResolver
        val displayName = resolveName(context, uri) ?: "${category}_${System.currentTimeMillis()}"
        val mime = resolver.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(displayName.substringAfterLast('.', ""))
            ?: "application/octet-stream"

        val id = UUID.randomUUID().toString()
        val diskName = "$id.enc"
        val targetFile = File(vaultDir(context), diskName)
        if (targetFile.exists()) targetFile.delete()

        val encryptedFile = EncryptedFile.Builder(
            context.applicationContext,
            targetFile,
            masterKey(context),
            EncryptedFile.FileEncryptionScheme.AES256_GCM_HKDF_4KB
        ).build()

        var totalBytes = 0L
        resolver.openInputStream(uri)?.use { input ->
            encryptedFile.openFileOutput().use { output ->
                val buf = ByteArray(8192)
                var read: Int
                while (input.read(buf).also { read = it } != -1) {
                    output.write(buf, 0, read)
                    totalBytes += read
                }
            }
        } ?: return null

        val item = VaultItem(id, displayName, category, mime, totalBytes, diskName)
        val updated = listOf(item) + listItems(context)
        saveItems(context, updated)
        return item
    }

    fun saveNote(context: Context, title: String, body: String): VaultItem {
        val safeName = title.replace(Regex("[\\\\/:*?\"<>|]"), "_") + ".txt"
        val content = "$title\n\n$body".toByteArray(Charsets.UTF_8)
        val id = UUID.randomUUID().toString()
        val diskName = "$id.enc"
        val targetFile = File(vaultDir(context), diskName)
        if (targetFile.exists()) targetFile.delete()

        val encryptedFile = EncryptedFile.Builder(
            context.applicationContext,
            targetFile,
            masterKey(context),
            EncryptedFile.FileEncryptionScheme.AES256_GCM_HKDF_4KB
        ).build()

        encryptedFile.openFileOutput().use { it.write(content) }

        val item = VaultItem(id, safeName, "note", "text/plain", content.size.toLong(), diskName)
        saveItems(context, listOf(item) + listItems(context))
        return item
    }

    fun openDecryptedInputStream(context: Context, item: VaultItem): InputStream {
        val file = File(vaultDir(context), item.fileNameOnDisk)
        val encryptedFile = EncryptedFile.Builder(
            context.applicationContext,
            file,
            masterKey(context),
            EncryptedFile.FileEncryptionScheme.AES256_GCM_HKDF_4KB
        ).build()
        return encryptedFile.openFileInput()
    }

    fun exportToUri(context: Context, item: VaultItem, destUri: Uri) {
        context.contentResolver.openOutputStream(destUri)?.use { out ->
            openDecryptedInputStream(context, item).use { input ->
                input.copyTo(out)
            }
        }
    }

    fun deleteItem(context: Context, item: VaultItem) {
        val file = File(vaultDir(context), item.fileNameOnDisk)
        if (file.exists()) file.delete()
        saveItems(context, listItems(context).filterNot { it.id == item.id })
    }

    fun findById(context: Context, id: String): VaultItem? =
        listItems(context).firstOrNull { it.id == id }

    private fun resolveName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return uri.lastPathSegment
    }
}
