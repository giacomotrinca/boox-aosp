package org.booxaosp.home;

import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * The comics that Telegram has downloaded, as a folder. Telegram keeps them in a place of its own, closed to the other
 * apps: only comics are shown here, to be read, renamed and deleted by the apps to which the user opens this folder.
 */
public final class ChatComics extends DocumentsProvider {
    private static final String TOP = "telegram";
    private static final String TYPES = " cbz cbr cb7 cbt ";
    private static final String[] ROOT = {Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_SUMMARY,
            Root.COLUMN_ICON, Root.COLUMN_FLAGS};
    private static final String[] DOCUMENT = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS};

    @Override
    public boolean onCreate() {
        return true;
    }

    /** The id of a file is its name: whoever asks cannot walk out of the folders. */
    private static File file(String id) throws FileNotFoundException {
        for (File f : Chat.files(TYPES)) if (f.getName().equals(id)) return f;
        throw new FileNotFoundException(id);
    }

    private static void add(MatrixCursor c, File f) {
        c.newRow().add(Document.COLUMN_DOCUMENT_ID, f.getName()).add(Document.COLUMN_DISPLAY_NAME, f.getName())
                .add(Document.COLUMN_MIME_TYPE, "application/octet-stream").add(Document.COLUMN_SIZE, f.length())
                .add(Document.COLUMN_LAST_MODIFIED, f.lastModified())
                .add(Document.COLUMN_FLAGS, Document.FLAG_SUPPORTS_DELETE | Document.FLAG_SUPPORTS_RENAME);
    }

    @Override
    public Cursor queryRoots(String[] projection) {
        MatrixCursor c = new MatrixCursor(projection == null ? ROOT : projection);
        c.newRow().add(Root.COLUMN_ROOT_ID, TOP).add(Root.COLUMN_DOCUMENT_ID, TOP).add(Root.COLUMN_TITLE, "Telegram")
                .add(Root.COLUMN_SUMMARY, getContext().getString(R.string.comics)).add(Root.COLUMN_ICON, R.drawable.ic_comics)
                .add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_IS_CHILD | Root.FLAG_LOCAL_ONLY);
        return c;
    }

    @Override
    public Cursor queryDocument(String id, String[] projection) throws FileNotFoundException {
        MatrixCursor c = new MatrixCursor(projection == null ? DOCUMENT : projection);
        if (id.equals(TOP)) {
            c.newRow().add(Document.COLUMN_DOCUMENT_ID, TOP).add(Document.COLUMN_DISPLAY_NAME, "Telegram")
                    .add(Document.COLUMN_MIME_TYPE, Document.MIME_TYPE_DIR).add(Document.COLUMN_FLAGS, 0);
        } else {
            add(c, file(id));
        }
        return c;
    }

    @Override
    public Cursor queryChildDocuments(String parent, String[] projection, String order) throws FileNotFoundException {
        if (!parent.equals(TOP)) throw new FileNotFoundException(parent);
        MatrixCursor c = new MatrixCursor(projection == null ? DOCUMENT : projection);
        for (File f : Chat.files(TYPES)) add(c, f);
        return c;
    }

    @Override
    public boolean isChildDocument(String parent, String id) {
        return parent.equals(TOP) && !id.equals(TOP);
    }

    /** Another name in the same folder. It stays a comic, and takes the place of no other file. */
    @Override
    public String renameDocument(String id, String name) throws FileNotFoundException {
        File f = file(id);
        File to = new File(f.getParentFile(), name);
        if (name.indexOf('/') >= 0 || !Chat.is(name, TYPES)) throw new IllegalArgumentException(name);
        for (File other : Chat.files(TYPES)) if (other.getName().equalsIgnoreCase(name) && !other.equals(f)) throw new IllegalStateException("Name taken");
        if (!f.renameTo(to)) throw new IllegalStateException("Not renamed");
        return to.getName();
    }

    @Override
    public void deleteDocument(String id) throws FileNotFoundException {
        File f = file(id);
        if (!f.delete()) throw new IllegalStateException("Not deleted");
        revokeDocumentPermission(id);
    }

    @Override
    public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal signal) throws FileNotFoundException {
        if (!mode.equals("r")) throw new FileNotFoundException("Only for reading");
        return ParcelFileDescriptor.open(file(id), ParcelFileDescriptor.MODE_READ_ONLY);
    }
}
