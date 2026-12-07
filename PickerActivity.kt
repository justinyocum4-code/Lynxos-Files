package com.lynxosfiles.app

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.io.File

/**
 * The folder/file picker other apps see.
 *
 * Google TV ships no working system picker, so when an app such
 * as Lemuroid asks Android to open a folder (ACTION_OPEN_DOCUMENT_TREE)
 * or a file (ACTION_OPEN_DOCUMENT / ACTION_GET_CONTENT), this
 * activity answers. It is a big, D-pad friendly browser with
 * TalkBack labels on every row. Picking a folder returns a tree
 * URI from FilesProvider with a persistable grant, so the other
 * app keeps access across reboots.
 */
class PickerActivity : Activity() {

    companion object {
        const val EXTRA_TEST = "com.lynxosfiles.app.extra.TEST"
        val GOLD = 0xFFF5C518.toInt()
        val BLACK = 0xFF000000.toInt()
        val WHITE = 0xFFFFFFFF.toInt()
        val DARK = 0xFF222222.toInt()
    }

    private var treeMode = true
    private var atRootList = true
    private var currentVolume: Volume? = null
    private var currentDir: File? = null
    private var entries: List<File> = emptyList()
    private var rootVolumes: List<Volume> = emptyList()

    private lateinit var titleView: TextView
    private lateinit var pathView: TextView
    private lateinit var listView: ListView
    private lateinit var selectButton: Button
    private lateinit var adapter: PickerAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val action = intent?.action
        treeMode = action == Intent.ACTION_OPEN_DOCUMENT_TREE ||
            intent?.getBooleanExtra(EXTRA_TEST, false) == true

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(BLACK)
        val pad = dp(20)
        root.setPadding(pad, pad, pad, pad)

        titleView = TextView(this)
        titleView.text = if (treeMode) "Choose a folder" else "Choose a file"
        titleView.setTextColor(GOLD)
        titleView.textSize = 26f
        titleView.typeface = Typeface.DEFAULT_BOLD
        root.addView(titleView)

        pathView = TextView(this)
        pathView.setTextColor(WHITE)
        pathView.textSize = 17f
        pathView.setPadding(0, dp(8), 0, dp(8))
        root.addView(pathView)

        listView = ListView(this)
        listView.setBackgroundColor(BLACK)
        listView.dividerHeight = dp(2)
        val listParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        )
        root.addView(listView, listParams)

        selectButton = Button(this)
        selectButton.text = "Use this folder"
        selectButton.setTextColor(BLACK)
        selectButton.setBackgroundColor(GOLD)
        selectButton.textSize = 20f
        selectButton.contentDescription = "Use this folder"
        selectButton.setOnClickListener {
            val dir = currentDir
            if (dir != null) selectFolder(dir)
        }
        root.addView(selectButton)

        adapter = PickerAdapter()
        listView.adapter = adapter
        listView.setOnItemClickListener { _, _, position, _ -> onEntryClicked(position) }

        setContentView(root)
        showRoots()
        listView.requestFocus()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun showRoots() {
        atRootList = true
        currentDir = null
        currentVolume = null
        rootVolumes = FilesProvider.listVolumes()
        entries = emptyList()
        pathView.text = "Choose where your files are stored."
        selectButton.visibility = View.GONE
        adapter.notifyDataSetChanged()
    }

    private fun showDir(dir: File) {
        atRootList = false
        currentDir = dir
        val kids = dir.listFiles() ?: emptyArray<File>()
        val sorted = kids.sortedWith(
            compareBy({ f: File -> !f.isDirectory }, { f: File -> f.name.lowercase() })
        )
        entries = sorted
        pathView.text = dir.path
        selectButton.visibility = if (treeMode) View.VISIBLE else View.GONE
        adapter.notifyDataSetChanged()
    }

    private fun onEntryClicked(position: Int) {
        if (atRootList) {
            if (position < 0 || position >= rootVolumes.size) return
            val vol = rootVolumes[position]
            currentVolume = vol
            showDir(vol.dir)
            return
        }
        // Row 0 is the "up one level" row when a parent exists.
        val dir = currentDir ?: return
        val hasUp = parentOf(dir) != null
        var idx = position
        if (hasUp) {
            if (position == 0) {
                goUp()
                return
            }
            idx = position - 1
        }
        if (idx < 0 || idx >= entries.size) return
        val f = entries[idx]
        if (f.isDirectory) {
            showDir(f)
        } else if (!treeMode) {
            selectFile(f)
        }
    }

    private fun parentOf(dir: File): File? {
        val vol = currentVolume ?: return null
        val base = vol.dir.canonicalPath
        val path = dir.canonicalPath
        if (path == base) return null
        val parent = dir.parentFile ?: return null
        val parentPath = parent.canonicalPath
        if (parentPath.length < base.length) return null
        return parent
    }

    private fun goUp() {
        val dir = currentDir ?: return
        val parent = parentOf(dir)
        if (parent == null) {
            showRoots()
        } else {
            showDir(parent)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (!atRootList) {
                goUp()
                return true
            }
            setResult(RESULT_CANCELED)
            finish()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun finishWithUri(uri: Uri) {
        val grantFlags =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        val result = Intent()
        result.data = uri
        result.addFlags(grantFlags)
        // Some receivers read the granted URI from ClipData instead of data.
        try {
            result.clipData = android.content.ClipData.newUri(contentResolver, "Selected folder", uri)
        } catch (e: Exception) {
            // data alone is the standard path.
        }
        val caller = callingPackage
        if (caller != null) {
            try {
                grantUriPermission(caller, uri, grantFlags)
            } catch (e: Exception) {
                // The flags on the result intent still carry the grant.
            }
        }
        setResult(RESULT_OK, result)
        finish()
    }

    private fun selectFolder(dir: File) {
        val vol = currentVolume ?: return
        val docId = FilesProvider.docIdFor(vol, dir)
        val uri = DocumentsContract.buildTreeDocumentUri(FilesProvider.AUTHORITY, docId)
        finishWithUri(uri)
    }

    private fun selectFile(file: File) {
        val vol = currentVolume ?: return
        val docId = FilesProvider.docIdFor(vol, file)
        val uri = DocumentsContract.buildDocumentUri(FilesProvider.AUTHORITY, docId)
        finishWithUri(uri)
    }

    inner class PickerAdapter : ArrayAdapter<File>(this, 0) {
        override fun getCount(): Int {
            if (atRootList) return rootVolumes.size
            val up = if (currentDir != null && parentOf(currentDir!!) != null) 1 else 0
            return entries.size + up
        }

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val tv = (convertView as? TextView) ?: TextView(this@PickerActivity)
            tv.setPadding(dp(16), dp(14), dp(16), dp(14))
            tv.textSize = 20f
            tv.setTextColor(WHITE)
            tv.setBackgroundColor(DARK)
            if (atRootList) {
                val vol = rootVolumes[position]
                tv.text = vol.title
                tv.contentDescription = "Storage: " + vol.title + ". Folder."
                return tv
            }
            val dir = currentDir
            val hasUp = dir != null && parentOf(dir) != null
            if (hasUp && position == 0) {
                tv.text = ".. Up one level"
                tv.contentDescription = "Go up one level"
                return tv
            }
            val idx = if (hasUp) position - 1 else position
            val f = entries[idx]
            if (f.isDirectory) {
                tv.text = f.name + "/"
                tv.contentDescription = "Folder: " + f.name
            } else {
                tv.text = f.name
                tv.contentDescription = "File: " + f.name
            }
            return tv
        }
    }
}
