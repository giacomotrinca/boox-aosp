package org.booxaosp.carta

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Lends one file at a time to the app chosen by the user. Only what was handed to [send] can be read. */
class Share : ContentProvider() {
    override fun onCreate() = true

    private fun file(uri: Uri) = lent[uri.pathSegments.firstOrNull()]

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r") throw SecurityException("Read only")
        return ParcelFileDescriptor.open(file(uri) ?: throw java.io.FileNotFoundException(), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?) =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { file(uri)?.let { addRow(arrayOf(it.name, it.length())) } }

    override fun getType(uri: Uri) = type(file(uri)?.extension.orEmpty())

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
        private val lent = ConcurrentHashMap<String, File>()

        private fun type(extension: String) = when (extension.lowercase()) {
            "pdf" -> "application/pdf"
            "epub" -> "application/epub+zip"
            "cbz" -> "application/vnd.comicbook+zip"
            else -> "application/octet-stream"
        }

        fun send(context: Context, file: File) {
            val key = UUID.randomUUID().toString()
            lent[key] = file
            val uri = Uri.Builder().scheme("content").authority("org.booxaosp.carta.share").appendPath(key).appendPath(file.name).build()
            val send = Intent(Intent.ACTION_SEND).setType(type(file.extension)).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = android.content.ClipData.newRawUri(null, uri)
            context.startActivity(Intent.createChooser(send, null))
        }
    }
}
