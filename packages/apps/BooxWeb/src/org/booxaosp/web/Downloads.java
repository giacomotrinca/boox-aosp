package org.booxaosp.web;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.webkit.CookieManager;
import android.webkit.MimeTypeMap;
import android.webkit.URLUtil;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Files go to the Download folder. A document asked for while one looks opens by itself: a PDF, in Carta. */
final class Downloads extends BroadcastReceiver {
    private final Activity mActivity;
    private final DownloadManager mManager;
    private final BiConsumer<Long, String> mDone;
    private final Set<Long> mAsked = new HashSet<>();
    boolean looking; // the browser is in front

    /** done: a file is here that did not open by itself. */
    Downloads(Activity a, BiConsumer<Long, String> done) {
        mActivity = a;
        mDone = done;
        mManager = a.getSystemService(DownloadManager.class);
        a.registerReceiver(this, new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE));
    }

    void get(String url, String agent, String disposition, String type, String from) {
        if (!URLUtil.isNetworkUrl(url)) {
            say(mActivity.getString(R.string.not_downloaded));
            return;
        }
        String name = name(url, disposition, type);
        type = type(name, type);
        try {
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
            if (type != null) r.setMimeType(type);
            String cookies = CookieManager.getInstance().getCookie(url);
            if (cookies != null) r.addRequestHeader("Cookie", cookies);
            r.addRequestHeader("User-Agent", agent);
            if (from != null && URLUtil.isHttpsUrl(from) == URLUtil.isHttpsUrl(url)) r.addRequestHeader("Referer", from);
            r.setTitle(name);
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            mAsked.add(mManager.enqueue(r));
            say(mActivity.getString(R.string.downloading, name));
        } catch (RuntimeException e) { // no folder, no download service
            say(mActivity.getString(R.string.not_downloaded));
        }
    }

    @Override
    public void onReceive(Context c, Intent i) {
        long id = i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
        if (!mAsked.remove(id)) return;
        try (Cursor q = mManager.query(new DownloadManager.Query().setFilterById(id))) {
            if (q == null || !q.moveToFirst()) return;
            String name = q.getString(q.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE));
            if (q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) != DownloadManager.STATUS_SUCCESSFUL) {
                say(c.getString(R.string.not_downloaded));
                return;
            }
            String type = type(name, mManager.getMimeTypeForDownloadedFile(id));
            boolean document = "application/pdf".equals(type) || "application/epub+zip".equals(type);
            if (!looking) say(c.getString(R.string.downloaded, name));
            else if (!document || !open(id, name)) mDone.accept(id, name);
        }
    }

    /** The last ones, newest first: number, name, whether it is here. */
    List<Object[]> last(int most) {
        List<Object[]> all = new ArrayList<>();
        try (Cursor q = mManager.query(new DownloadManager.Query())) { // only those of this app
            if (q == null) return all;
            for (boolean more = q.moveToFirst(); more; more = q.moveToNext()) {
                int state = q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                if (state == DownloadManager.STATUS_FAILED) continue;
                all.add(new Object[] {q.getLong(q.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)),
                        q.getString(q.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)), state == DownloadManager.STATUS_SUCCESSFUL});
            }
        }
        all.sort((a, b) -> Long.compare((Long) b[0], (Long) a[0]));
        return all.size() > most ? all.subList(0, most) : all;
    }

    /** False if no app can. */
    boolean open(long id, String name) {
        Uri file = mManager.getUriForDownloadedFile(id);
        String type = type(name, mManager.getMimeTypeForDownloadedFile(id));
        if (file == null || type == null) return false;
        try {
            mActivity.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(file, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    /**
     * The name the server gives, or the end of the address. URLUtil.guessFileName is not used: for a file sent as "some
     * bytes" it takes away the extension there is, and an application becomes a .bin that nothing opens.
     */
    static String name(String url, String disposition, String type) {
        String name = null;
        if (disposition != null) {
            Matcher m = Pattern.compile("filename\\*\\s*=\\s*[\\w-]+'[^']*'([^;]+)", Pattern.CASE_INSENSITIVE).matcher(disposition);
            if (m.find()) {
                name = Uri.decode(m.group(1).trim());
            } else {
                m = Pattern.compile("filename\\s*=\\s*(?:\"([^\"]*)\"|([^;]+))", Pattern.CASE_INSENSITIVE).matcher(disposition);
                if (m.find()) name = m.group(1) != null ? m.group(1) : m.group(2).trim();
            }
        }
        if (name == null || name.trim().isEmpty()) name = Uri.parse(url).getLastPathSegment();
        if (name == null) name = "";
        name = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", "_").replaceFirst("^[.\\s]+", "").trim();
        if (name.isEmpty()) name = "file";
        MimeTypeMap types = MimeTypeMap.getSingleton();
        String end = end(name);
        String right = generic(type) ? null : types.getExtensionFromMimeType(bare(type));
        if (right != null && !right.equals(end)) {
            // "2401.12345" is a number, not an extension, and what a program makes is not a program
            if (end.matches("php|aspx?|jsp|cgi|html?") && !right.startsWith("htm")) name = name.substring(0, name.length() - end.length()) + right;
            else if (types.getMimeTypeFromExtension(end) == null) name += "." + right;
        }
        int long_ = name.length() - 120;
        if (long_ > 0) {
            int dot = Math.max(name.lastIndexOf('.'), name.length() - 10);
            name = name.substring(0, dot - long_) + name.substring(dot);
        }
        return name;
    }

    /** What it is: as the server says, or as its name does when that says nothing. Null if nobody knows. */
    static String type(String name, String type) {
        return generic(type) ? MimeTypeMap.getSingleton().getMimeTypeFromExtension(end(name)) : bare(type);
    }

    private static String end(String name) {
        return name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }

    private static String bare(String type) {
        return type.split(";")[0].trim().toLowerCase(Locale.ROOT);
    }

    private static boolean generic(String type) {
        return type == null || bare(type).matches("|\\*/\\*|(application|binary)/(x-)?(octet-stream|binary|download|force-download|unknown)");
    }

    void close() {
        mActivity.unregisterReceiver(this);
    }

    private void say(String s) {
        Toast.makeText(mActivity, s, Toast.LENGTH_LONG).show();
    }
}
