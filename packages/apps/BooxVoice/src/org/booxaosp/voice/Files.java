package org.booxaosp.voice;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/** Lends the sound of a recording to the app one shares it with. */
public class Files extends ContentProvider {
    static Uri uri(Take t) {
        return new Uri.Builder().scheme("content").authority("org.booxaosp.voice.files")
                .appendPath(t.id).appendPath(t.text().getName().replaceFirst("\\.txt$", ".m4a")).build();
    }

    private File file(Uri u) throws FileNotFoundException {
        String id = u.getPathSegments().get(0);
        if (!id.matches("[0-9a-z]+")) throw new FileNotFoundException();
        return new File(Take.ROOM, ".data/" + id + ".m4a");
    }

    @Override
    public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read only");
        return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri u, String[] columns, String s, String[] a, String o) {
        MatrixCursor c = new MatrixCursor(new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        try {
            c.addRow(new Object[] {u.getLastPathSegment(), file(u).length()});
        } catch (FileNotFoundException e) {
            // no such recording: no rows
        }
        return c;
    }

    @Override
    public String getType(Uri u) {
        return "audio/mp4";
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Uri insert(Uri u, ContentValues v) {
        return null;
    }

    @Override
    public int delete(Uri u, String s, String[] a) {
        return 0;
    }

    @Override
    public int update(Uri u, ContentValues v, String s, String[] a) {
        return 0;
    }
}
