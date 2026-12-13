package com.lynxosfiles.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * Lynxos Files home screen.
 *
 * Explains the one permission the app needs (All files access),
 * links to the system setting that grants it, offers a test
 * run of the folder picker so the flow can be proven here before
 * trying it from inside another app such as Lemuroid, and opens
 * the built-in file browser (create folders, move files).
 */
class MainActivity : Activity() {

    companion object {
        val GOLD = 0xFFF5C518.toInt()
        val BLACK = 0xFF000000.toInt()
        val WHITE = 0xFFFFFFFF.toInt()
        private const val PICK_TEST_REQUEST = 7001
    }

    private lateinit var statusView: TextView
    private lateinit var grantButton: Button
    private lateinit var resultView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(BLACK)
        val pad = dp(24)
        root.setPadding(pad, pad, pad, pad)

        val title = TextView(this)
        title.text = "Lynxos Files"
        title.setTextColor(GOLD)
        title.textSize = 30f
        title.typeface = Typeface.DEFAULT_BOLD
        root.addView(title)

        val intro = TextView(this)
        intro.text = "The file picker your TV is missing. When an app like Lemuroid asks you to choose a folder, Lynxos Files answers, so you can point it at your games. You can also browse your storage here, create folders, and move files from one folder to another."
        intro.setTextColor(WHITE)
        intro.textSize = 18f
        intro.setPadding(0, dp(12), 0, dp(12))
        root.addView(intro)

        statusView = TextView(this)
        statusView.setTextColor(WHITE)
        statusView.textSize = 19f
        statusView.setPadding(0, dp(8), 0, dp(8))
        root.addView(statusView)

        grantButton = Button(this)
        grantButton.text = "Grant all files access"
        grantButton.setTextColor(BLACK)
        grantButton.setBackgroundColor(GOLD)
        grantButton.textSize = 20f
        grantButton.setOnClickListener { openAccessSettings() }
        root.addView(grantButton)

        val browseButton = Button(this)
        browseButton.text = "Browse files"
        browseButton.setTextColor(BLACK)
        browseButton.setBackgroundColor(GOLD)
        browseButton.textSize = 20f
        browseButton.setOnClickListener {
            startActivity(Intent(this, BrowserActivity::class.java))
        }
        val browseParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        browseParams.topMargin = dp(16)
        root.addView(browseButton, browseParams)

        val testButton = Button(this)
        testButton.text = "Test the folder picker"
        testButton.setTextColor(BLACK)
        testButton.setBackgroundColor(GOLD)
        testButton.textSize = 20f
        testButton.setOnClickListener { startPickerTest() }
        val testParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        testParams.topMargin = dp(16)
        root.addView(testButton, testParams)

        resultView = TextView(this)
        resultView.setTextColor(WHITE)
        resultView.textSize = 18f
        resultView.setPadding(0, dp(16), 0, 0)
        root.addView(resultView)

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun hasAccess(): Boolean {
        if (Build.VERSION.SDK_INT >= 30) {
            return Environment.isExternalStorageManager()
        }
        return checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun refreshStatus() {
        if (hasAccess()) {
            statusView.text = "All files access: ON. Lynxos Files can show your full storage to other apps."
            grantButton.visibility = View.GONE
        } else {
            statusView.text = "All files access: OFF. Turn it on so Lynxos Files can show your full storage. Without it, other apps only see part of the storage."
            grantButton.visibility = View.VISIBLE
        }
    }

    private fun openAccessSettings() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + packageName)
                )
                startActivity(intent)
                return
            } catch (e: Exception) {
                // Fall through to the general setting.
            }
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                return
            } catch (e: Exception) {
                // Fall through to the toast.
            }
        }
        Toast.makeText(this, "Open Settings, then Apps, then Lynxos Files, and allow file access.", Toast.LENGTH_LONG).show()
    }

    private fun startPickerTest() {
        val intent = Intent(this, PickerActivity::class.java)
        intent.action = Intent.ACTION_OPEN_DOCUMENT_TREE
        intent.putExtra(PickerActivity.EXTRA_TEST, true)
        startActivityForResult(intent, PICK_TEST_REQUEST)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_TEST_REQUEST) return
        if (resultCode != RESULT_OK || data == null || data.data == null) {
            resultView.text = "Picker test: no folder was chosen."
            return
        }
        val uri = data.data!!
        var where = uri.toString()
        try {
            val docId = DocumentsContract.getTreeDocumentId(uri)
            val file = FilesProvider.fileForDocId(docId)
            where = file.path
        } catch (e: Exception) {
            // Keep the URI text as the fallback description.
        }
        resultView.text = "Picker test worked. The folder an app would receive is: " + where
    }
}

/**
 * The built-in file browser (v1.1.0).
 *
 * Browse internal storage and USB volumes, create folders, and
 * move files or whole folders from one place to another. Moving
 * across volumes is a copy-then-delete done on a background
 * thread, with progress spoken through accessibility
 * announcements so a long move is never silent. The picker and
 * provider that other apps use are untouched by this screen.
 */
class BrowserActivity : Activity() {

    companion object {
        val GOLD = 0xFFF5C518.toInt()
        val BLACK = 0xFF000000.toInt()
        val WHITE = 0xFFFFFFFF.toInt()
        val DARK = 0xFF222222.toInt()
    }

    private var atRootList = true
    private var currentVolume: Volume? = null
    private var currentDir: File? = null
    private var entries: List<File> = emptyList()
    private var rootVolumes: List<Volume> = emptyList()
    private var selectMode = false
    private var pendingMove: File? = null
    private var busy = false

    private lateinit var titleView: TextView
    private lateinit var statusView: TextView
    private lateinit var listView: ListView
    private lateinit var newFolderButton: Button
    private lateinit var moveStartButton: Button
    private lateinit var moveHereButton: Button
    private lateinit var cancelMoveButton: Button
    private lateinit var adapter: BrowserAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(BLACK)
        val pad = dp(20)
        root.setPadding(pad, pad, pad, pad)

        titleView = TextView(this)
        titleView.text = "Browse files"
        titleView.setTextColor(GOLD)
        titleView.textSize = 26f
        titleView.typeface = Typeface.DEFAULT_BOLD
        root.addView(titleView)

        statusView = TextView(this)
        statusView.setTextColor(WHITE)
        statusView.textSize = 17f
        statusView.setPadding(0, dp(8), 0, dp(8))
        root.addView(statusView)

        listView = ListView(this)
        listView.setBackgroundColor(BLACK)
        listView.dividerHeight = dp(2)
        val listParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        )
        root.addView(listView, listParams)

        newFolderButton = makeButton("New folder") { showNewFolderDialog() }
        root.addView(newFolderButton)
        moveStartButton = makeButton("Move a file or folder") { startMoveSelection() }
        root.addView(moveStartButton)
        moveHereButton = makeButton("Move here") { doMoveHere() }
        root.addView(moveHereButton)
        cancelMoveButton = makeButton("Cancel move") { cancelMove() }
        root.addView(cancelMoveButton)

        adapter = BrowserAdapter()
        listView.adapter = adapter
        listView.setOnItemClickListener { _, _, position, _ -> onEntryClicked(position) }
        listView.setOnItemLongClickListener { _, _, position, _ ->
            onEntryLongPressed(position)
        }

        setContentView(root)
        showRoots()
        listView.requestFocus()
    }

    private fun makeButton(label: String, action: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        b.setTextColor(BLACK)
        b.setBackgroundColor(GOLD)
        b.textSize = 20f
        b.contentDescription = label
        b.setOnClickListener { action() }
        return b
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun announce(msg: String) {
        statusView.text = msg
        statusView.announceForAccessibility(msg)
    }

    private fun updateButtons() {
        val inDir = !atRootList
        val moving = pendingMove != null
        newFolderButton.visibility =
            if (inDir && !selectMode && !moving && !busy) View.VISIBLE else View.GONE
        moveStartButton.visibility =
            if (inDir && !selectMode && !moving && !busy) View.VISIBLE else View.GONE
        moveHereButton.visibility = if (moving && !busy) View.VISIBLE else View.GONE
        cancelMoveButton.visibility =
            if ((selectMode || moving) && !busy) View.VISIBLE else View.GONE
    }

    private fun showRoots() {
        atRootList = true
        currentDir = null
        currentVolume = null
        rootVolumes = FilesProvider.listVolumes()
        entries = emptyList()
        statusView.text = "Choose where your files are stored."
        adapter.notifyDataSetChanged()
        updateButtons()
    }

    private fun showDir(dir: File) {
        atRootList = false
        currentDir = dir
        val kids = dir.listFiles() ?: emptyArray<File>()
        val sorted = kids.sortedWith(
            compareBy({ f: File -> !f.isDirectory }, { f: File -> f.name.lowercase() })
        )
        entries = sorted
        if (pendingMove == null && !selectMode) {
            statusView.text = dir.path
        }
        adapter.notifyDataSetChanged()
        updateButtons()
    }

    private fun refreshCurrent() {
        val dir = currentDir
        if (dir == null) showRoots() else showDir(dir)
    }

    private fun onEntryClicked(position: Int) {
        if (busy) return
        if (atRootList) {
            if (position < 0 || position >= rootVolumes.size) return
            val vol = rootVolumes[position]
            currentVolume = vol
            showDir(vol.dir)
            return
        }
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
        if (selectMode) {
            pickMoveSource(f)
            return
        }
        if (f.isDirectory) {
            showDir(f)
        } else {
            announce("File: " + f.name + ", " + humanSize(f.length()) + ". To move it, hold down on it and choose Move.")
        }
    }

    /**
     * Hold-down menu on a file or folder (v1.1.1): the file list can
     * be long, so the move action lives on the item itself instead
     * of only on a button below the list. TalkBack reaches this with
     * double-tap and hold. Returns true when the press was handled.
     */
    private fun onEntryLongPressed(position: Int): Boolean {
        if (busy || atRootList) return false
        if (selectMode || pendingMove != null) return true
        val dir = currentDir ?: return false
        val hasUp = parentOf(dir) != null
        var idx = position
        if (hasUp) {
            if (position == 0) return true
            idx = position - 1
        }
        if (idx < 0 || idx >= entries.size) return false
        val f = entries[idx]
        val moveLabel = if (f.isDirectory) "Move this folder" else "Move this file"
        val deleteLabel = if (f.isDirectory) "Delete this folder" else "Delete this file"
        AlertDialog.Builder(this)
            .setTitle(f.name)
            .setItems(arrayOf(moveLabel, deleteLabel, "Cancel")) { _, which ->
                if (which == 0) pickMoveSource(f)
                if (which == 1) confirmDelete(f)
            }
            .show()
        return true
    }

    // ---- Delete ----

    private fun confirmDelete(f: File) {
        val msg = if (f.isDirectory) {
            "This folder and everything inside it will be deleted. This cannot be undone."
        } else {
            "This file will be deleted. This cannot be undone."
        }
        AlertDialog.Builder(this)
            .setTitle("Delete " + f.name + "?")
            .setMessage(msg)
            .setPositiveButton("Delete") { _, _ -> doDelete(f) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun doDelete(f: File) {
        busy = true
        updateButtons()
        announce("Deleting " + f.name + ".")
        Thread {
            try {
                val total = countItems(f)
                val progress = DeleteProgress(f.name, total)
                deleteCounter = 0L
                deleteCounting(f) { n -> progress.onDeleted(n) }
                if (f.exists()) {
                    throw IOException(f.name + " is still there")
                }
                runOnUiThread {
                    busy = false
                    refreshCurrent()
                    announce("Deleted " + f.name + ".")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    busy = false
                    refreshCurrent()
                    announce("Delete failed: " + f.name + " could not be fully deleted. It may be in use, or this storage may not allow changes here.")
                }
            }
        }.start()
    }

    /** Speaks delete progress at 25 percent steps so a long delete is never silent. */
    inner class DeleteProgress(private val name: String, private val total: Long) {
        private var lastStep = 0
        fun onDeleted(done: Long) {
            if (total <= 0L) return
            val pct = ((done * 100L) / total).toInt()
            val step = pct / 25
            if (step > lastStep && pct < 100) {
                lastStep = step
                val msg = "Deleting " + name + ": " + (step * 25) + " percent."
                runOnUiThread { announce(msg) }
            }
        }
    }

    private fun countItems(f: File): Long {
        if (!f.isDirectory) return 1L
        var n = 1L
        val kids = f.listFiles() ?: return n
        for (k in kids) n += countItems(k)
        return n
    }

    private var deleteCounter = 0L

    private fun deleteCounting(f: File, onDeleted: (Long) -> Unit) {
        if (f.isDirectory) {
            val kids = f.listFiles()
            if (kids != null) {
                for (k in kids) deleteCounting(k, onDeleted)
            }
        }
        f.delete()
        deleteCounter += 1L
        onDeleted(deleteCounter)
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
            if (busy) return true
            if (selectMode || pendingMove != null) {
                cancelMove()
                return true
            }
            if (!atRootList) {
                goUp()
                return true
            }
            finish()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun humanSize(bytes: Long): String {
        if (bytes < 1024L) return bytes.toString() + " bytes"
        if (bytes < 1024L * 1024L) return (bytes / 1024L).toString() + " KB"
        if (bytes < 1024L * 1024L * 1024L) return (bytes / (1024L * 1024L)).toString() + " MB"
        val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        return String.format("%.1f GB", gb)
    }

    // ---- Create folder ----

    private fun showNewFolderDialog() {
        val dir = currentDir ?: return
        val input = EditText(this)
        input.hint = "Folder name"
        input.contentDescription = "Folder name"
        input.setSingleLine(true)
        AlertDialog.Builder(this)
            .setTitle("New folder in " + dir.name)
            .setView(input)
            .setPositiveButton("Create") { _, _ -> createFolder(input.text.toString()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun createFolder(rawName: String) {
        val dir = currentDir ?: return
        val name = rawName.trim()
        if (name.isEmpty()) {
            announce("Folder not created. The name was empty.")
            return
        }
        if (name.contains("/") || name.contains("\\")) {
            announce("Folder not created. The name cannot contain a slash.")
            return
        }
        val target = File(dir, name)
        if (target.exists()) {
            announce("A file or folder named " + name + " already exists here.")
            return
        }
        val ok = try {
            target.mkdirs()
        } catch (e: Exception) {
            false
        }
        if (ok && target.isDirectory) {
            refreshCurrent()
            announce("Folder " + name + " created.")
        } else {
            announce("Could not create the folder. This storage may not allow changes here.")
        }
    }

    // ---- Move ----

    private fun startMoveSelection() {
        selectMode = true
        announce("Tap the file or folder you want to move.")
        updateButtons()
    }

    private fun cancelMove() {
        selectMode = false
        pendingMove = null
        announce("Move cancelled.")
        refreshCurrent()
    }

    private fun pickMoveSource(f: File) {
        pendingMove = f
        selectMode = false
        announce("Moving " + f.name + ". Go to the folder where you want it, then tap Move here.")
        updateButtons()
    }

    private fun uniqueTarget(dest: File, src: File): File {
        var n = 2
        while (true) {
            val candidate: File
            if (src.isDirectory) {
                candidate = File(dest, src.name + " (" + n + ")")
            } else {
                val dot = src.name.lastIndexOf('.')
                candidate = if (dot > 0) {
                    File(
                        dest,
                        src.name.substring(0, dot) + " (" + n + ")" + src.name.substring(dot)
                    )
                } else {
                    File(dest, src.name + " (" + n + ")")
                }
            }
            if (!candidate.exists()) return candidate
            n++
        }
    }

    private fun doMoveHere() {
        val src = pendingMove ?: return
        val dest = currentDir
        if (dest == null) {
            announce("Open the storage and folder where you want " + src.name + " first, then tap Move here.")
            return
        }
        val srcParent = src.parentFile
        if (srcParent != null && srcParent.canonicalPath == dest.canonicalPath) {
            announce(src.name + " is already in this folder. Pick a different folder, or tap Cancel move.")
            return
        }
        if (src.isDirectory) {
            val srcPath = src.canonicalPath
            val destPath = dest.canonicalPath
            if (destPath == srcPath || destPath.startsWith(srcPath + "/")) {
                announce("You cannot move a folder into itself. Pick a different folder.")
                return
            }
        }
        busy = true
        updateButtons()
        announce("Moving " + src.name + ". This can take a while for a big file.")
        Thread {
            var target: File? = null
            try {
                var t = File(dest, src.name)
                if (t.exists()) t = uniqueTarget(dest, src)
                target = t
                var renamed = false
                try {
                    renamed = src.renameTo(t)
                } catch (e: Exception) {
                    renamed = false
                }
                if (!renamed) {
                    copyCounter = 0L
                    val total = totalSize(src)
                    val progress = MoveProgress(src.name, total)
                    copyRecursive(src, t) { copied -> progress.onCopied(copied) }
                    if (totalSize(t) != total) {
                        throw IOException("the copy did not finish, sizes do not match")
                    }
                    deleteRecursive(src)
                    if (src.exists()) {
                        throw IOException("the original could not be removed after copying")
                    }
                }
                val doneName = t.name
                runOnUiThread {
                    busy = false
                    pendingMove = null
                    refreshCurrent()
                    announce("Moved " + doneName + " to " + dest.path + ".")
                }
            } catch (e: Exception) {
                try {
                    val tt = target
                    if (tt != null && tt.exists()) deleteRecursive(tt)
                } catch (ignored: Exception) {
                    // Best effort cleanup of the partial copy.
                }
                val reason = e.message ?: "unknown error"
                runOnUiThread {
                    busy = false
                    refreshCurrent()
                    announce("Move failed: " + reason + ". The original was not changed.")
                }
            }
        }.start()
    }

    /** Speaks move progress at 25 percent steps so a long move is never silent. */
    inner class MoveProgress(private val name: String, private val total: Long) {
        private var lastStep = 0
        fun onCopied(copied: Long) {
            if (total <= 0L) return
            val pct = ((copied * 100L) / total).toInt()
            val step = pct / 25
            if (step > lastStep && pct < 100) {
                lastStep = step
                val msg = "Moving " + name + ": " + (step * 25) + " percent."
                runOnUiThread { announce(msg) }
            }
        }
    }

    private fun totalSize(f: File): Long {
        if (!f.isDirectory) return f.length()
        var sum = 0L
        val kids = f.listFiles() ?: return 0L
        for (k in kids) sum += totalSize(k)
        return sum
    }

    private fun copyRecursive(src: File, dst: File, onBytes: (Long) -> Unit) {
        copyFolder(src, dst, onBytes)
    }

    private fun copyFolder(src: File, dst: File, onBytes: (Long) -> Unit) {
        if (src.isDirectory) {
            if (!dst.exists()) dst.mkdirs()
            val kids = src.listFiles() ?: emptyArray<File>()
            for (k in kids) copyFolder(k, File(dst, k.name), onBytes)
        } else {
            copyFileCounted(src, dst, onBytes)
        }
    }

    private var copyCounter = 0L

    private fun copyFileCounted(src: File, dst: File, onBytes: (Long) -> Unit) {
        FileInputStream(src).use { input ->
            FileOutputStream(dst).use { output ->
                val buf = ByteArray(1024 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    copyCounter += n.toLong()
                    onBytes(copyCounter)
                }
                output.flush()
            }
        }
    }

    private fun deleteRecursive(f: File) {
        if (f.isDirectory) {
            val kids = f.listFiles()
            if (kids != null) {
                for (k in kids) deleteRecursive(k)
            }
        }
        f.delete()
    }

    inner class BrowserAdapter : ArrayAdapter<File>(this, 0) {
        override fun getCount(): Int {
            if (atRootList) return rootVolumes.size
            val up = if (currentDir != null && parentOf(currentDir!!) != null) 1 else 0
            return entries.size + up
        }

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val tv = (convertView as? TextView) ?: TextView(this@BrowserActivity)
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
                tv.contentDescription =
                    if (selectMode) "Move this folder: " + f.name else "Folder: " + f.name
            } else {
                tv.text = f.name
                tv.contentDescription =
                    if (selectMode) "Move this file: " + f.name else "File: " + f.name
            }
            return tv
        }
    }
}
