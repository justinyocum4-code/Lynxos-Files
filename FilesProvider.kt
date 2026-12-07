package com.lynxosfiles.app

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileNotFoundException

/**
 * Lynxos Files storage provider.
 *
 * Exposes the device's internal storage and any USB volumes as
 * document trees. This is the half that makes the folder picker
 * useful: when an app such as Lemuroid receives a tree URI from
 * our picker, it reads the folder through this provider, and the
 * permission grant survives reboots because the document IDs are
 * stable (volume id + relative path).
 */
/** One storage volume the provider can expose (internal storage or a USB drive). */
data class Volume(val id: String, val title: String, val dir: File)

class FilesProvider : DocumentsProvider() {

    companion object {
        const val AUTHORITY = "com.lynxosfiles.app.files"
        private const val SEP = "|"

        fun listVolumes(): List<Volume> {
            val out = ArrayList<Volume>()
            val internal = Environment.getExternalStorageDirectory()
            out.add(Volume("internal", "Internal storage", internal))
            val storageDir = File("/storage")
            val kids = storageDir.listFiles()
            if (kids != null) {
                for (k in kids) {
                    if (!k.isDirectory) continue
                    val name = k.name
                    if (name == "emulated" || name == "self") continue
                    out.add(Volume("usb_" + name, "USB drive " + name, k))
                }
            }
            return out
        }

        fun docIdFor(volume: Volume, file: File): String {
            val base = volume.dir.canonicalPath
            val path = file.canonicalPath
            val rel = if (path == base) "" else path.removePrefix(base + "/")
            return volume.id + SEP + rel
        }

        fun volumeForDocId(documentId: String): Volume {
            val idx = documentId.indexOf(SEP)
            val volId = if (idx < 0) documentId else documentId.substring(0, idx)
            return listVolumes().firstOrNull { it.id == volId }
                ?: throw FileNotFoundException("Unknown volume: " + volId)
        }

        fun fileForDocId(documentId: String): File {
            val idx = documentId.indexOf(SEP)
            if (idx < 0) throw FileNotFoundException("Bad document id: " + documentId)
            val vol = volumeForDocId(documentId)
            val rel = documentId.substring(idx + 1)
            val f = if (rel.isEmpty()) vol.dir else File(vol.dir, rel)
            val canon = f.canonicalFile
            val base = vol.dir.canonicalFile
            if (canon.path != base.path && !canon.path.startsWith(base.path + "/")) {
                throw FileNotFoundException("Outside volume: " + documentId)
            }
            return canon
        }
    }

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val cols = projection?.toList() ?: listOf(
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_TITLE,
            Root.COLUMN_FLAGS,
            Root.COLUMN_MIME_TYPES,
            Root.COLUMN_AVAILABLE_BYTES
        )
        val cursor = MatrixCursor(cols.toTypedArray())
        for (v in listVolumes()) {
            if (!v.dir.exists()) continue
            val row = cursor.newRow()
            for (col in cols) {
                when (col) {
                    Root.COLUMN_ROOT_ID -> row.add(v.id)
                    Root.COLUMN_DOCUMENT_ID -> row.add(docIdFor(v, v.dir))
                    Root.COLUMN_TITLE -> row.add(v.title)
                    Root.COLUMN_FLAGS -> row.add(
                        Root.FLAG_LOCAL_ONLY or Root.FLAG_SUPPORTS_CREATE or Root.FLAG_SUPPORTS_IS_CHILD
                    )
                    Root.COLUMN_MIME_TYPES -> row.add("*/*")
                    Root.COLUMN_AVAILABLE_BYTES -> row.add(v.dir.usableSpace)
                    else -> row.add(null)
                }
            }
        }
        return cursor
    }

    private fun defaultDocColumns(): List<String> = listOf(
        Document.COLUMN_DOCUMENT_ID,
        Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE,
        Document.COLUMN_FLAGS,
        Document.COLUMN_SIZE,
        Document.COLUMN_LAST_MODIFIED
    )

    private fun mimeOf(file: File): String {
        if (file.isDirectory) return Document.MIME_TYPE_DIR
        val ext = file.extension.lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream"
    }

    private fun flagsOf(file: File): Int {
        var flags = 0
        if (file.canWrite()) {
            flags = flags or Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_DELETE
        }
        if (file.isDirectory) {
            flags = flags or Document.FLAG_DIR_SUPPORTS_CREATE
        }
        return flags
    }

    private fun includeFile(cursor: MatrixCursor, file: File, docId: String) {
        val row = cursor.newRow()
        for (col in cursor.columnNames) {
            when (col) {
                Document.COLUMN_DOCUMENT_ID -> row.add(docId)
                Document.COLUMN_DISPLAY_NAME -> row.add(
                    if (file.name.isEmpty()) file.path else file.name
                )
                Document.COLUMN_MIME_TYPE -> row.add(mimeOf(file))
                Document.COLUMN_FLAGS -> row.add(flagsOf(file))
                Document.COLUMN_SIZE -> row.add(if (file.isDirectory) null else file.length())
                Document.COLUMN_LAST_MODIFIED -> row.add(file.lastModified())
                else -> row.add(null)
            }
        }
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val cols = projection?.toList() ?: defaultDocColumns()
        val cursor = MatrixCursor(cols.toTypedArray())
        val file = fileForDocId(documentId)
        if (!file.exists()) throw FileNotFoundException("No such document: " + documentId)
        includeFile(cursor, file, documentId)
        return cursor
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val cols = projection?.toList() ?: defaultDocColumns()
        val cursor = MatrixCursor(cols.toTypedArray())
        val parent = fileForDocId(parentDocumentId)
        val vol = volumeForDocId(parentDocumentId)
        val kids = parent.listFiles() ?: emptyArray<File>()
        val sorted = kids.sortedWith(
            compareBy({ f: File -> !f.isDirectory }, { f: File -> f.name.lowercase() })
        )
        for (k in sorted) {
            includeFile(cursor, k, docIdFor(vol, k))
        }
        val ctx = context
        if (ctx != null) {
            cursor.setNotificationUri(
                ctx.contentResolver,
                DocumentsContract.buildChildDocumentsUri(AUTHORITY, parentDocumentId)
            )
        }
        return cursor
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        val f = fileForDocId(documentId)
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.parseMode(mode))
    }

    override fun getDocumentType(documentId: String): String {
        return mimeOf(fileForDocId(documentId))
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        return try {
            val parent = fileForDocId(parentDocumentId)
            val child = fileForDocId(documentId)
            child.path == parent.path || child.path.startsWith(parent.path + "/")
        } catch (e: Exception) {
            false
        }
    }

    override fun createDocument(
        parentDocumentId: String,
        mimeType: String,
        displayName: String
    ): String {
        val parent = fileForDocId(parentDocumentId)
        val vol = volumeForDocId(parentDocumentId)
        var target = File(parent, displayName)
        var n = 1
        while (target.exists()) {
            n++
            target = File(parent, displayName + " (" + n + ")")
        }
        if (mimeType == Document.MIME_TYPE_DIR) {
            target.mkdirs()
        } else {
            val p = target.parentFile
            if (p != null && !p.exists()) p.mkdirs()
            target.createNewFile()
        }
        if (!target.exists()) throw FileNotFoundException("Could not create: " + displayName)
        return docIdFor(vol, target)
    }

    override fun deleteDocument(documentId: String) {
        val f = fileForDocId(documentId)
        deleteRecursive(f)
        if (f.exists()) throw FileNotFoundException("Could not delete: " + documentId)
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
}
