package com.lynxosfiles.app

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Lynxos Files home screen.
 *
 * Explains the one permission the app needs (All files access),
 * links to the system setting that grants it, and offers a test
 * run of the folder picker so the flow can be proven here before
 * trying it from inside another app such as Lemuroid.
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
        intro.text = "The file picker your TV is missing. When an app like Lemuroid asks you to choose a folder, Lynxos Files answers, so you can point it at your games."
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
