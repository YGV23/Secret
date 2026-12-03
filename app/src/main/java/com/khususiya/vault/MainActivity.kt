package com.khususiya.vault

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private var itemPendingExport: VaultItem? = null

    private val pickPhotoLauncher = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        uris.forEach { VaultManager.importFromUri(this, it, "photo") }
        refreshList()
    }

    private val pickFileLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { VaultManager.importFromUri(this, it, "file") }
        refreshList()
    }

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { destUri ->
        val item = itemPendingExport ?: return@registerForActivityResult
        itemPendingExport = null
        if (destUri != null) {
            VaultManager.exportToUri(this, item, destUri)
            Toast.makeText(this, "تم تصدير ${item.name}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!VaultManager.isSessionUnlocked()) {
            startActivity(Intent(this, AuthActivity::class.java))
            finish()
            return
        }
        setContentView(R.layout.activity_main)

        recycler = findViewById(R.id.vaultRecycler)
        recycler.layoutManager = LinearLayoutManager(this)

        findViewById<Button>(R.id.btnAddPhoto).setOnClickListener {
            pickPhotoLauncher.launch("image/*")
        }
        findViewById<Button>(R.id.btnAddFile).setOnClickListener {
            pickFileLauncher.launch(arrayOf("*/*"))
        }
        findViewById<Button>(R.id.btnAddNote).setOnClickListener {
            showNewNoteDialog()
        }
        findViewById<Button>(R.id.btnChangePin).setOnClickListener {
            showChangePinDialog()
        }
        findViewById<Button>(R.id.btnLock).setOnClickListener {
            VaultManager.lockSession()
            startActivity(Intent(this, AuthActivity::class.java))
            finish()
        }

        refreshList()
    }

    private fun refreshList() {
        val items = VaultManager.listItems(this)
        recycler.adapter = VaultAdapter(
            items = items,
            onExport = { item -> promptAuthBeforeExport(item) },
            onDelete = { item -> confirmDelete(item) }
        )
    }

    private fun showNewNoteDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val titleInput = EditText(this).apply { hint = "عنوان الملاحظة" }
        val bodyInput = EditText(this).apply {
            hint = "محتوى الملاحظة..."
            minLines = 4
        }
        container.addView(titleInput)
        container.addView(bodyInput)

        AlertDialog.Builder(this)
            .setTitle("ملاحظة جديدة")
            .setView(container)
            .setPositiveButton("حفظ") { _, _ ->
                val t = titleInput.text.toString().trim()
                val b = bodyInput.text.toString().trim()
                if (t.isNotEmpty() && b.isNotEmpty()) {
                    VaultManager.saveNote(this, t, b)
                    refreshList()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showChangePinDialog() {
        val input = EditText(this).apply { hint = "أدخل رمز PIN الجديد (4 أرقام)" }
        AlertDialog.Builder(this)
            .setTitle("تغيير رمز المرور")
            .setView(input)
            .setPositiveButton("حفظ") { _, _ ->
                val pin = input.text.toString().trim()
                if (pin.length == 4 && pin.all { it.isDigit() }) {
                    VaultManager.setPin(this, pin)
                    Toast.makeText(this, "تم تحديث الرمز", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "يجب أن يكون 4 أرقام", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun promptAuthBeforeExport(item: VaultItem) {
        val input = EditText(this).apply { hint = "أدخل رمز المرور للتصدير" }
        AlertDialog.Builder(this)
            .setTitle("تأكيد التصدير")
            .setView(input)
            .setPositiveButton("تأكيد") { _, _ ->
                if (VaultManager.verifyCredential(this, input.text.toString().trim())) {
                    itemPendingExport = item
                    exportLauncher.launch(item.name)
                } else {
                    Toast.makeText(this, "رمز غير صحيح", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun confirmDelete(item: VaultItem) {
        AlertDialog.Builder(this)
            .setTitle("تأكيد الحذف")
            .setMessage("هل أنت متأكد من حذف «${item.name}» نهائياً؟")
            .setPositiveButton("حذف") { _, _ ->
                VaultManager.deleteItem(this, item)
                refreshList()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private class VaultAdapter(
        private val items: List<VaultItem>,
        private val onExport: (VaultItem) -> Unit,
        private val onDelete: (VaultItem) -> Unit
    ) : RecyclerView.Adapter<VaultAdapter.VH>() {

        class VH(view: View) : RecyclerView.ViewHolder(view) {
            val title: TextView = view.findViewById(R.id.itemTitle)
            val meta: TextView = view.findViewById(R.id.itemMeta)
            val btnExport: Button = view.findViewById(R.id.btnExportItem)
            val btnDelete: Button = view.findViewById(R.id.btnDeleteItem)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_vault, parent, false)
            return VH(v)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.title.text = item.name
            holder.meta.text = "${item.category} • ${(item.sizeBytes / 1024).coerceAtLeast(1)} KB"
            holder.btnExport.setOnClickListener { onExport(item) }
            holder.btnDelete.setOnClickListener { onDelete(item) }
        }
    }
}
