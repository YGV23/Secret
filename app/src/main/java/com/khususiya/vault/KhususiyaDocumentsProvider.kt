package com.khususiya.vault

import android.app.AuthenticationRequiredException
import android.app.PendingIntent
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import java.io.FileNotFoundException

class KhususiyaDocumentsProvider : DocumentsProvider() {

    private val defaultRootProjection = arrayOf(
        Root.COLUMN_ROOT_ID,
        Root.COLUMN_MIME_TYPES,
        Root.COLUMN_FLAGS,
        Root.COLUMN_ICON,
        Root.COLUMN_TITLE,
        Root.COLUMN_SUMMARY,
        Root.COLUMN_DOCUMENT_ID
    )

    private val defaultDocumentProjection = arrayOf(
        Document.COLUMN_DOCUMENT_ID,
        Document.COLUMN_MIME_TYPE,
        Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_LAST_MODIFIED,
        Document.COLUMN_FLAGS,
        Document.COLUMN_SIZE
    )

    companion object {
        private const val ROOT_ID = "khususiya_root"
        private const val ROOT_DOC_ID = "root_dir"
    }

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: defaultRootProjection)
        result.newRow().apply {
            add(Root.COLUMN_ROOT_ID, ROOT_ID)
            add(Root.COLUMN_DOCUMENT_ID, ROOT_DOC_ID)
            add(Root.COLUMN_TITLE, "خصوصية")
            add(Root.COLUMN_SUMMARY, "الصور والملفات والملاحظات المحمية")
            add(Root.COLUMN_FLAGS, Root.FLAG_LOCAL_ONLY)
            add(Root.COLUMN_MIME_TYPES, "*/*")
            add(Root.COLUMN_ICON, android.R.drawable.ic_lock_lock)
        }
        return result
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: defaultDocumentProjection)
        if (documentId == ROOT_DOC_ID) {
            result.newRow().apply {
                add(Document.COLUMN_DOCUMENT_ID, ROOT_DOC_ID)
                add(Document.COLUMN_MIME_TYPE, Document.MIME_TYPE_DIR)
                add(Document.COLUMN_DISPLAY_NAME, "خصوصية")
                add(Document.COLUMN_FLAGS, 0)
                add(Document.COLUMN_SIZE, 0L)
                add(Document.COLUMN_LAST_MODIFIED, System.currentTimeMillis())
            }
            return result
        }

        val ctx = context ?: throw FileNotFoundException()
        val item = VaultManager.findById(ctx, documentId) ?: throw FileNotFoundException()
        addItemRow(result, item)
        return result
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val ctx = context ?: throw FileNotFoundException()
        if (!VaultManager.isSessionUnlocked()) {
            val authIntent = Intent(ctx, AuthActivity::class.java).apply {
                putExtra(AuthActivity.EXTRA_RETURN_RESULT_ONLY, true)
            }
            val pending = PendingIntent.getActivity(
                ctx,
                1001,
                authIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            throw AuthenticationRequiredException(
                IllegalStateException("يتطلب فتح خزنة خصوصية أولاً"),
                pending
            )
        }

        val result = MatrixCursor(projection ?: defaultDocumentProjection)
        VaultManager.listItems(ctx).forEach { addItemRow(result, it) }
        return result
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        val ctx = context ?: throw FileNotFoundException()
        if (!VaultManager.isSessionUnlocked()) {
            throw SecurityException("الخزنة مقفلة")
        }
        val item = VaultManager.findById(ctx, documentId) ?: throw FileNotFoundException()
        val pipe = ParcelFileDescriptor.createPipe()
        val readSide = pipe[0]
        val writeSide = pipe[1]

        Thread {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(writeSide).use { out ->
                    VaultManager.openDecryptedInputStream(ctx, item).use { input ->
                        input.copyTo(out)
                    }
                }
            } catch (_: Exception) {
            }
        }.start()

        return readSide
    }

    private fun addItemRow(cursor: MatrixCursor, item: VaultItem) {
        cursor.newRow().apply {
            add(Document.COLUMN_DOCUMENT_ID, item.id)
            add(Document.COLUMN_MIME_TYPE, item.mimeType)
            add(Document.COLUMN_DISPLAY_NAME, item.name)
            add(Document.COLUMN_FLAGS, 0)
            add(Document.COLUMN_SIZE, item.sizeBytes)
            add(Document.COLUMN_LAST_MODIFIED, System.currentTimeMillis())
        }
    }
}
