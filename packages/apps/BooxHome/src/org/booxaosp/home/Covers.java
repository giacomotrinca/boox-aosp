package org.booxaosp.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Real covers: first page of a PDF, cover image of EPUB and CBZ. Not for the UI thread. */
final class Covers {
    private static final int WIDTH = 540;
    private static final int MAX_BYTES = 24 << 20;

    /** @return null if the file has no cover we can read. */
    static Bitmap get(Context c, File book) {
        File cache = new File(c.getCacheDir(),
                Integer.toHexString((book.getPath() + book.lastModified()).hashCode()) + ".png");
        if (cache.exists()) return BitmapFactory.decodeFile(cache.getPath());
        Bitmap b = null;
        try {
            switch (Books.type(book)) {
                case "PDF": b = pdf(book); break;
                case "EPUB": b = epub(book); break;
                case "CBZ": b = cbz(book); break;
                default: break;
            }
            if (b != null) {
                try (FileOutputStream out = new FileOutputStream(cache)) {
                    b.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
            }
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            android.util.Log.w("BooxHome", "Cover not read", e); // damaged or protected book
        }
        return b;
    }

    /** The top of a page of a PDF, from where its text begins; null for other books. */
    static Bitmap page(File f, int page, int width, int height) {
        if (!Books.type(f).equals("PDF")) return null;
        try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
                PdfRenderer r = new PdfRenderer(fd);
                PdfRenderer.Page p = r.openPage(Math.max(0, Math.min(r.getPageCount() - 1, page - 1)))) {
            int h = Math.max(1, Math.min(width * 3, width * p.getHeight() / Math.max(1, p.getWidth())));
            Bitmap all = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888);
            new Canvas(all).drawColor(Color.WHITE);
            p.render(all, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            int top = 0;
            int[] line = new int[width];
            for (boolean empty = true; empty && top < h - height; top += empty ? 4 : 0) {
                all.getPixels(line, 0, width, 0, top, width, 1);
                for (int x = 0; empty && x < width; x += 3) empty = Color.green(line[x]) > 160;
            }
            top = Math.max(0, top - width / 40);
            return Bitmap.createBitmap(all, 0, top, width, Math.min(height, h - top));
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            android.util.Log.w("BooxHome", "Page not read", e);
            return null;
        }
    }

    private static Bitmap pdf(File f) throws IOException {
        try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
                PdfRenderer r = new PdfRenderer(fd); PdfRenderer.Page p = r.openPage(0)) {
            int h = Math.min(WIDTH * 3, WIDTH * p.getHeight() / Math.max(1, p.getWidth()));
            Bitmap b = Bitmap.createBitmap(WIDTH, Math.max(1, h), Bitmap.Config.ARGB_8888);
            new Canvas(b).drawColor(Color.WHITE);
            p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            return b;
        }
    }

    private static Bitmap epub(File f) throws IOException {
        try (ZipFile z = new ZipFile(f)) {
            String opfPath = find(text(z, "META-INF/container.xml"), "full-path=\"([^\"]+)\"");
            String opf = opfPath == null ? "" : text(z, opfPath);
            String item = find(opf, "(<item\\b[^>]*properties=\"[^\"]*cover-image[^\"]*\"[^>]*>)");
            if (item == null) {
                String meta = find(opf, "(<meta\\b[^>]*name=\"cover\"[^>]*>)");
                String id = meta == null ? null : find(meta, "content=\"([^\"]+)\"");
                if (id != null) item = find(opf, "(<item\\b[^>]*\\bid=\"" + Pattern.quote(id) + "\"[^>]*>)");
            }
            String href = item == null ? null : find(item, "href=\"([^\"]+)\"");
            if (href != null) {
                String dir = opfPath.contains("/") ? opfPath.substring(0, opfPath.lastIndexOf('/') + 1) : "";
                Bitmap b = image(z, z.getEntry(dir + android.net.Uri.decode(href)));
                if (b != null) return b;
            }
            for (String n : images(z)) {
                if (n.toLowerCase(Locale.ROOT).contains("cover")) return image(z, z.getEntry(n));
            }
            return null;
        }
    }

    private static Bitmap cbz(File f) throws IOException {
        try (ZipFile z = new ZipFile(f)) {
            List<String> names = images(z);
            return names.isEmpty() ? null : image(z, z.getEntry(names.get(0)));
        }
    }

    private static List<String> images(ZipFile z) {
        List<String> out = new ArrayList<>();
        for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements();) {
            String n = e.nextElement().getName();
            if (n.toLowerCase(Locale.ROOT).matches(".*\\.(jpe?g|png|webp|gif)")) out.add(n);
        }
        Collections.sort(out);
        return out;
    }

    private static Bitmap image(ZipFile z, ZipEntry e) throws IOException {
        if (e == null) return null;
        byte[] data = bytes(z, e);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, o.outWidth / WIDTH)));
        o.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(data, 0, data.length, o);
    }

    private static String text(ZipFile z, String name) throws IOException {
        ZipEntry e = z.getEntry(name);
        return e == null ? "" : new String(bytes(z, e), "UTF-8");
    }

    private static byte[] bytes(ZipFile z, ZipEntry e) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        try (InputStream in = z.getInputStream(e)) {
            for (int n; (n = in.read(buf)) > 0;) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BYTES) throw new IOException("Entry too large");
            }
        }
        return out.toByteArray();
    }

    private static String find(String s, String regex) {
        Matcher m = Pattern.compile(regex).matcher(s);
        return m.find() ? m.group(1) : null;
    }

    private Covers() {}
}
