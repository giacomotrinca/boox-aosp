package org.booxaosp.carta

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.provider.Settings
import android.system.Os
import android.util.Log
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import org.booxaosp.carta.data.Library
import org.booxaosp.carta.ui.LibraryScreen
import org.booxaosp.carta.ui.NoFiles
import org.booxaosp.carta.ui.PageScreen
import java.io.File
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    private val desk: Desk by viewModels()
    private var allowed by mutableStateOf(false)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        allowed = Environment.isExternalStorageManager()
        if (state == null) asked(intent)
        setContent {
            val book = desk.book
            val kept = rememberSaveableStateHolder()
            LaunchedEffect(book != null) { bars(book == null) }
            when {
                !allowed -> NoFiles {
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                }
                book != null -> PageScreen(desk, book)
                else -> kept.SaveableStateProvider("library") { LibraryScreen(desk) }
            }
        }
    }

    /** With a page open the whole panel is for it. */
    private fun bars(shown: Boolean) = window.insetsController?.run {
        systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (shown) show(WindowInsets.Type.systemBars()) else hide(WindowInsets.Type.systemBars())
    }

    override fun onStart() {
        super.onStart()
        allowed = Environment.isExternalStorageManager()
        if (allowed) desk.look()
    }

    override fun onStop() {
        desk.saveNow()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        asked(intent)
    }

    /** A file from another app. One that is not in our folders is copied, so that it can be found again. */
    private fun asked(intent: Intent) {
        if (intent.action == ACTION_NEW) {
            intent.action = null
            if (Environment.isExternalStorageManager()) desk.create(getString(R.string.notebook_name, DateFormat.getDateInstance(DateFormat.LONG).format(Date())), desk.lastPaper)
            return
        }
        if (intent.action == ACTION_LIBRARY) {
            desk.folder = null
            if (desk.book != null) desk.close()
            return
        }
        val uri = intent.data?.takeIf { intent.action == Intent.ACTION_VIEW } ?: return
        intent.data = null
        if (!Environment.isExternalStorageManager()) return
        Thread {
            val file = runCatching { if (uri.scheme == "file") File(uri.path!!).canonicalFile.takeIf { it.canRead() } else here(uri) ?: copy(uri) }
                .onFailure { Log.w("Carta", "Cannot take the file", it) }.getOrNull()
            val item = file?.let(desk.library::item) ?: return@Thread
            runOnUiThread { desk.open(item) }
        }.start()
    }

    private companion object {
        const val ACTION_NEW = "org.booxaosp.carta.action.NEW"
        const val ACTION_LIBRARY = "org.booxaosp.carta.action.LIBRARY"
    }

    /** The file itself, if it is already in one of our folders, as a download is: then a copy would only be a second one. */
    private fun here(uri: Uri): File? = runCatching {
        val path = contentResolver.openFileDescriptor(uri, "r")?.use { Os.readlink("/proc/self/fd/${it.fd}") } ?: return null
        val file = File(path.replaceFirst(Regex("^(/mnt/user/\\d+/emulated|/data/media)/\\d+"), Library.ROOT.path))
        file.takeIf { Library.holds(it) && it.canRead() }
    }.onFailure { Log.w("Carta", "Cannot see where the file is", it) }.getOrNull()

    private fun copy(uri: Uri): File? {
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: return null
        val ending = when (contentResolver.getType(uri)) {
            "application/pdf" -> "pdf"
            "application/epub+zip" -> "epub"
            "application/vnd.comicbook+zip", "application/x-cbz" -> "cbz"
            else -> name.substringAfterLast('.', "")
        }
        val part = File.createTempFile("in", ".$ending", cacheDir)
        contentResolver.openInputStream(uri)?.use { from -> part.outputStream().use { from.copyTo(it) } } ?: return null
        val folder = File(Library.ROOT, "Books")
        val base = Library.clean(name.removeSuffix(".$ending"))
        val same = File(folder, "$base.$ending")
        if (same.exists() && same.length() == part.length() && Library.fingerprint(same) == Library.fingerprint(part)) {
            part.delete()
            return same
        }
        val to = Library.free(folder, base, ending)
        part.copyTo(to)
        part.delete()
        return to
    }
}
