package org.booxaosp.carta

import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import org.booxaosp.carta.data.Library
import org.booxaosp.carta.doc.Kind
import java.io.File
import java.io.FileNotFoundException

/**
 * For the home screen: what was open last, of which story, and where it was left (content://org.booxaosp.carta.recent), and the cover of
 * each (/cover?path=). Only for apps that may change the secure settings, see the manifest.
 */
class Recent : ContentProvider() {
    private val library by lazy { Library(context!!) }

    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?) =
        MatrixCursor(arrayOf("path", "title", "kind", "page", "count", "opened", "series")).apply {
            if (!Environment.isExternalStorageManager()) return@apply
            library.recent(uri.getQueryParameter("limit")?.toIntOrNull() ?: 50).forEach {
                addRow(arrayOf<Any?>(it.path, it.title, it.kind.name.lowercase(), it.page, it.count, it.opened, if (it.kind == Kind.COMIC) Library.series(it.file) else null))
            }
        }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Read only")
        val item = uri.getQueryParameter("path")?.let { library.item(File(it)) } ?: throw FileNotFoundException()
        val cover = Covers(context!!, library).file(item) ?: throw FileNotFoundException()
        return ParcelFileDescriptor.open(cover, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri) = "image/png"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}
