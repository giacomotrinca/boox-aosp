package org.booxaosp.home;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.StrictMode;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Home screen for e-ink: black and white, no animations, no scrolling, one redraw per gesture. */
public class HomeActivity extends Activity {
    private static final String NOTES = "com.onyx.android.note";
    private static final String READER = "com.onyx.kreader";
    private static final int[] SLOT_NAMES = {
            R.string.write, R.string.read, R.string.manga, R.string.news, R.string.web};
    private static final String[] SLOT_APPS = {
            NOTES, READER, "app.mihon", "com.capyreader.app", "info.plateaukao.einkbro"};
    /** Ways to see the books, in the order of the button that changes them. */
    private static final int COVERS = 0;
    private static final int COMPACT = 1;
    private static final int LIST = 2;
    private static final int[] VIEW_NAMES = {R.string.view_covers, R.string.view_compact, R.string.view_list};
    private static final int SKY_DP = 742; // height in portrait
    private static final int SKY_WIDE_DP = 830; // width in landscape

    private static final class App {
        String label;
        String pkg;
        String cls;
    }

    private SharedPreferences mPrefs;
    private FrameLayout mRoot;
    private final ExecutorService mCovers = Executors.newSingleThreadExecutor();
    private int mScreen; // changes with every screen: covers that arrive late are dropped
    private SkyView mSky;
    private TextView mClock;
    private TextView mDate;
    private TextView mStatus;
    private List<App> mApps = new ArrayList<>();
    private int mPage = -1; // -1 = home, otherwise a page of apps or books
    private boolean mLibrary; // the pages show books
    private List<File> mBooks = new ArrayList<>();
    private GestureDetector mGestures;
    private boolean mOnBar;

    private final BroadcastReceiver mTick = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            updateStatus();
        }
    };
    private final BroadcastReceiver mPackages = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            loadApps();
            show();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        // NeoReader wants the real path of the book (file://).
        StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());
        mPrefs = getSharedPreferences("home", MODE_PRIVATE);
        mRoot = new FrameLayout(this);
        mRoot.setBackgroundColor(Color.WHITE);
        setContentView(mRoot);
        getWindow().setStatusBarColor(Color.TRANSPARENT); // the sky reaches the edge
        mGestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || b == null || mOnBar) return false;
                float dx = b.getX() - a.getX();
                float dy = b.getY() - a.getY();
                if (Math.max(Math.abs(dx), Math.abs(dy)) < dp(60)) return false;
                boolean forward = Math.abs(dx) > Math.abs(dy) ? dx < 0 : dy < 0;
                go(forward ? 1 : -1);
                return true;
            }
        });
        loadApps();
        IntentFilter f = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(mPackages, f);
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(mPackages);
        mCovers.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        registerReceiver(mTick, f);
        show(); // reads the recent books again
        syncBooks(0);
        syncBooks(1500); // the reader writes its page while it closes
    }

    private void syncBooks(long delay) {
        mRoot.postDelayed(() -> {
            if (mCovers.isShutdown()) return;
            mCovers.execute(() -> {
                if (Books.sync(this)) runOnUiThread(() -> { if (mPage == -1) show(); });
            });
        }, delay);
    }

    @Override
    protected void onStop() {
        unregisterReceiver(mTick);
        super.onStop();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        mPage = Math.min(mPage, pages() - 1); // rotating changes how many items fit in a page
        show();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        mPage = -1;
        show();
    }

    @Override
    public void onBackPressed() {
        if (mPage != -1) {
            mPage = -1;
            show();
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) mOnBar = hitsBar(mRoot, e);
        if (mGestures.onTouchEvent(e)) {
            // The gesture turned the page: lifting the finger must not open an app too.
            MotionEvent cancel = MotionEvent.obtain(e);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    private static boolean hitsBar(View v, MotionEvent e) {
        if (v instanceof StepBar) {
            android.graphics.Rect r = new android.graphics.Rect();
            return v.getGlobalVisibleRect(r) && r.contains((int) e.getRawX(), (int) e.getRawY());
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (hitsBar(g.getChildAt(i), e)) return true;
        }
        return false;
    }

    private boolean wide() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    private int columns() {
        if (!mLibrary) return wide() ? 4 : 3;
        switch (view()) {
            case COMPACT: return wide() ? 8 : 6;
            case LIST: return 1;
            default: return wide() ? 6 : 4;
        }
    }

    private int rows() {
        if (!mLibrary) return wide() ? 9 : 13;
        switch (view()) {
            case COMPACT: return wide() ? 3 : 5;
            case LIST: return wide() ? 11 : 17;
            default: return wide() ? 2 : 3;
        }
    }

    private int view() {
        return Math.floorMod(mPrefs.getInt("view", COVERS), VIEW_NAMES.length);
    }

    /** Changes the view and stays on the page of the book that was first. */
    private void setView(int view) {
        int first = mPage * columns() * rows();
        mPrefs.edit().putInt("view", view).apply();
        mPage = Math.min(first / (columns() * rows()), pages() - 1);
        show();
    }

    private int pages() {
        int perPage = columns() * rows();
        return Math.max(1, ((mLibrary ? mBooks : mApps).size() + perPage - 1) / perPage);
    }

    private void go(int delta) {
        int next = Math.max(-1, Math.min(pages() - 1, mPage + delta));
        if (next == mPage) return;
        if (mPage == -1) mLibrary = false; // from the home screen one browses the apps
        mPage = next;
        show();
    }

    private void loadApps() {
        PackageManager pm = getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<App> apps = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
            App a = new App();
            a.label = r.loadLabel(pm).toString();
            a.pkg = r.activityInfo.packageName;
            a.cls = r.activityInfo.name;
            apps.add(a);
        }
        Collator c = Collator.getInstance();
        apps.sort((x, y) -> c.compare(x.label, y.label));
        mApps = apps;
    }

    // ---- Screens ----

    private void show() {
        mScreen++;
        mRoot.removeAllViews();
        mSky = null;
        mClock = mDate = mStatus = null;
        mRoot.addView(mPage < 0 ? homeScreen() : pagesScreen(), new FrameLayout.LayoutParams(-1, -1));
        updateStatus();
        statusBar();
    }

    /** Light status bar icons when the night sky is behind them. */
    private void statusBar() {
        // In landscape the icons are over the white half
        boolean dark = mSky != null && mSky.night() && !wide();
        // On the decor view: the theme sets its light flag there, and flags of different views add up
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR | (dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR));
    }

    private View homeScreen() {
        boolean wide = wide();
        LinearLayout v = wide ? new LinearLayout(this) : column();

        FrameLayout top = new FrameLayout(this);
        mSky = new SkyView(this, now());
        top.addView(mSky, new FrameLayout.LayoutParams(-1, -1));
        mClock = Type.display(new TextView(this), 300, 800);
        mClock.setFontFeatureSettings("tnum");
        mClock.setLetterSpacing(-0.02f);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-2, -2);
        cp.leftMargin = dp(52);
        cp.topMargin = dp(48);
        top.addView(mClock, cp);
        LinearLayout ground = row();
        ground.setPadding(dp(64), 0, dp(64), 0);
        mDate = Type.display(new TextView(this), 44, 600);
        ground.addView(mDate, new LinearLayout.LayoutParams(0, -2, 1));
        mStatus = Type.display(new TextView(this), 44, 600);
        ground.addView(mStatus);
        top.addView(ground, new FrameLayout.LayoutParams(-1, dp(SkyView.GROUND_DP), Gravity.BOTTOM));
        v.addView(top, wide ? new LinearLayout.LayoutParams(dp(SKY_WIDE_DP), -1)
                : new LinearLayout.LayoutParams(-1, dp(SKY_DP)));
        LinearLayout page = column();
        v.addView(page, wide ? new LinearLayout.LayoutParams(0, -1, 1)
                : new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout body = new LinearLayout(this);
        body.setPadding(dp(64), dp(wide ? 72 : 48), dp(64), dp(20));
        body.setClipChildren(false);
        body.setClipToPadding(false);
        LinearLayout words = column();
        words.setClipChildren(false);
        for (int i = 0; i < SLOT_APPS.length; i++) words.addView(word(i), new LinearLayout.LayoutParams(-1, 0, 1));
        body.addView(words, new LinearLayout.LayoutParams(0, -1, 1));
        List<File> recent = Books.recent(this, 1);
        List<File> all = recent.isEmpty() ? Books.all(this) : recent;
        if (!all.isEmpty()) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(wide ? 340 : 450), -1);
            p.leftMargin = dp(40);
            body.addView(book(all.get(0), wide ? 340 : 450, wide ? 460 : 600, 34, Gravity.END), p);
        }
        page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        Dock dock = new Dock(this, wide);
        dock.add(R.drawable.ic_apps, R.string.apps, x -> go(1));
        dock.add(R.drawable.ic_rotate, R.string.rotate, x -> Light.rotate(this));
        dock.add(R.drawable.ic_wifi, R.string.wifi, x -> start(new Intent(Settings.ACTION_WIFI_SETTINGS)));
        dock.add(R.drawable.ic_settings, R.string.settings, x -> start(new Intent(Settings.ACTION_SETTINGS)));
        dock.add(R.drawable.ic_clean, R.string.clean, x -> startActivity(new Intent(this, CleanActivity.class)));
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, dp(Dock.HIGH_DP));
        dp.setMargins(dp(wide ? 32 : 48), dp(12), dp(wide ? 32 : 48), dp(36));
        page.addView(dock, dp);
        return v;
    }

    private View pagesScreen() {
        LinearLayout v = column();
        v.setPadding(dp(64), dp(56), dp(64), dp(28));
        LinearLayout head = row();
        head.addView(Type.display(text(getString(mLibrary ? R.string.books : R.string.apps)), 150, 800),
                new LinearLayout.LayoutParams(0, -2, 1));
        if (pages() > 1) head.addView(Type.display(text(getString(R.string.page_of, mPage + 1, pages())), 44, 600));
        v.addView(head);

        LinearLayout grid = column();
        grid.setPadding(0, dp(28), 0, dp(12));
        int columns = columns();
        int rows = rows();
        int count = mLibrary ? mBooks.size() : mApps.size();
        int first = mPage * columns * rows;
        if (count == 0) {
            grid.addView(Type.body(text(getString(R.string.no_books)), 28, 400));
        }
        for (int y = 0; y < rows && count > 0; y++) {
            LinearLayout line = new LinearLayout(this);
            for (int x = 0; x < columns; x++) {
                // Apps read down the columns, like an index; books along the rows, like a shelf
                int k = first + (mLibrary ? y * columns + x : x * rows + y);
                View cell = k >= count ? new View(this)
                        : mLibrary ? shelf(mBooks.get(k)) : appName(mApps.get(k));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
                p.rightMargin = x < columns - 1 ? dp(32) : 0;
                line.addView(cell, p);
            }
            grid.addView(line, new LinearLayout.LayoutParams(-1, 0, 1));
        }
        v.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout bar = row();
        bar.addView(button(getString(R.string.home), x -> onBackPressed()));
        if (mPage > 0) bar.addView(button(getString(R.string.previous_page), x -> go(-1)));
        if (mPage < pages() - 1) bar.addView(button(getString(R.string.next_page), x -> go(1)));
        if (mLibrary && count > 0) {
            bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            for (int i = 0; i < VIEW_NAMES.length; i++) {
                int view = i;
                TextView b = button(getString(VIEW_NAMES[i]), x -> { if (view != view()) setView(view); });
                if (view == view()) {
                    Type.body(b, 22, 800);
                    b.setPaintFlags(b.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
                }
                if (i == VIEW_NAMES.length - 1) b.setPadding(0, 0, 0, 0);
                bar.addView(b);
            }
        }
        v.addView(bar);
        return v;
    }

    private View shelf(File b) {
        switch (view()) {
            case COMPACT: return book(b, 150, 190, 20, Gravity.START);
            case LIST: return bookLine(b);
            default: return book(b, wide() ? 220 : 240, wide() ? 300 : 320, 26, Gravity.START);
        }
    }

    private View bookLine(File b) {
        LinearLayout v = row();
        TextView t = Type.display(text(Books.title(b)), 38, 600);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        v.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView at = Type.body(text(Books.page(this, b)), 22, 500);
        at.setPadding(dp(32), 0, 0, 0);
        v.addView(at);
        TextView type = Type.body(text(Books.type(b)), 22, 500);
        type.setGravity(Gravity.END);
        v.addView(type, new LinearLayout.LayoutParams(dp(110), -2));
        actions(v, b);
        return v;
    }

    /** Cover and title. Until there is a cover (or if there is none) the title makes a typographic one. */
    private View book(File b, int width, int height, int titleSp, int side) {
        LinearLayout v = column();
        FrameLayout box = new FrameLayout(this);
        TextView plain = Type.display(text(Books.title(b)), width / 6, 800);
        plain.setTextColor(Color.WHITE);
        plain.setBackgroundColor(Color.BLACK);
        plain.setPadding(dp(width / 14), dp(width / 14), dp(width / 14), dp(width / 14));
        plain.setEllipsize(TextUtils.TruncateAt.END);
        plain.setMaxLines(6);
        box.addView(plain, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(width), dp(height));
        v.addView(box, bp);
        TextView t = Type.display(text(Books.title(b)), titleSp, 600);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(0, dp(12), 0, 0);
        t.setGravity(side);
        v.addView(t, new LinearLayout.LayoutParams(dp(width), -2));
        String page = Books.page(this, b);
        if (!page.isEmpty()) {
            TextView at = Type.body(text(page), 20, 500);
            at.setGravity(side);
            v.addView(at, new LinearLayout.LayoutParams(dp(width), -2));
        }
        actions(v, b);

        int screen = mScreen;
        mCovers.execute(() -> {
            if (screen != mScreen) return;
            Bitmap cover = Covers.get(this, b);
            if (cover == null) return;
            runOnUiThread(() -> {
                if (screen != mScreen) return;
                float k = Math.min(dp(width) / (float) cover.getWidth(), dp(height) / (float) cover.getHeight());
                ImageView i = new ImageView(this);
                i.setImageBitmap(cover);
                i.setScaleType(ImageView.ScaleType.FIT_XY);
                ColorMatrix grey = new ColorMatrix();
                grey.setSaturation(0);
                i.setColorFilter(new ColorMatrixColorFilter(grey));
                GradientDrawable edge = new GradientDrawable();
                edge.setStroke(dp(2), Color.BLACK);
                i.setForeground(edge);
                box.removeAllViews();
                // Resting at the bottom, as on a shelf
                box.addView(i, new FrameLayout.LayoutParams(Math.round(cover.getWidth() * k),
                        Math.round(cover.getHeight() * k), Gravity.BOTTOM | side));
            });
        });
        return v;
    }

    /** Touch to read, hold to share or delete. */
    private void actions(View v, File b) {
        v.setOnClickListener(x -> read(b));
        v.setOnLongClickListener(x -> {
            new AlertDialog.Builder(this).setTitle(b.getName())
                    .setItems(new String[] {getString(R.string.share), getString(R.string.delete)}, (d, which) -> {
                        if (which == 0) share(b);
                        else confirmDelete(b);
                    }).show();
            return true;
        });
    }

    private void read(File b) {
        Books.markOpened(this, b);
        start(new Intent(Intent.ACTION_VIEW, Uri.fromFile(b))
                .setClassName(READER, READER + ".ui.ReaderHomeActivity"));
    }

    /** Other apps cannot open a path: they get the address of the file in the media store. */
    private void share(File b) {
        String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(Books.type(b).toLowerCase(Locale.ROOT));
        String mime = type == null ? "application/octet-stream" : type;
        MediaScannerConnection.scanFile(this, new String[] {b.getPath()}, null, (path, uri) -> runOnUiThread(() -> {
            if (uri == null) {
                Toast.makeText(this, R.string.cannot_share, Toast.LENGTH_SHORT).show();
                return;
            }
            start(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType(mime)
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), b.getName()));
        }));
    }

    private void confirmDelete(File b) {
        new AlertDialog.Builder(this).setTitle(getString(R.string.delete_question, b.getName()))
                .setMessage(R.string.delete_detail)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, which) -> {
                    if (!Books.delete(this, b)) {
                        Toast.makeText(this, R.string.cannot_delete, Toast.LENGTH_SHORT).show();
                    }
                    if (mLibrary) mBooks = Books.all(this);
                    mPage = Math.min(mPage, pages() - 1); // it may have been alone in the last page
                    show();
                }).show();
    }

    private void library() {
        mBooks = Books.all(this);
        mLibrary = true;
        mPage = 0;
        show();
    }

    private View word(int slot) {
        String pkg = mPrefs.getString("slot" + slot, SLOT_APPS[slot]);
        TextView t = Type.display(text(mPrefs.getString("name" + slot, getString(SLOT_NAMES[slot]))), 140, 800);
        t.setLetterSpacing(-0.01f);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER_VERTICAL);
        // Lines tighter than the type: the word sticks out of its line without being clipped
        FrameLayout line = new FrameLayout(this);
        line.setClipChildren(false);
        line.addView(t, new FrameLayout.LayoutParams(-1, dp(200), Gravity.CENTER_VERTICAL));
        line.setOnClickListener(x -> open(pkg));
        line.setOnLongClickListener(x -> {
            chooseFor(slot);
            return true;
        });
        return line;
    }

    private View appName(App a) {
        TextView t = Type.display(text(a.label), 44, 600);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setOnClickListener(x -> start(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER).setClassName(a.pkg, a.cls)));
        t.setOnLongClickListener(x -> {
            int root = Root.choice(a.pkg);
            String[] items = {getString(R.string.app_info), getString(R.string.uninstall),
                    getString(root == 1 ? R.string.root_allowed : R.string.root_denied)};
            if (root < 0) items = java.util.Arrays.copyOf(items, 2);
            new AlertDialog.Builder(this).setTitle(a.label)
                    .setItems(items, (d, which) -> {
                        if (which == 2) {
                            Root.forget(a.pkg);
                            return;
                        }
                        Uri u = Uri.fromParts("package", a.pkg, null);
                        start(which == 0 ? new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, u)
                                : new Intent(Intent.ACTION_DELETE, u)); // Android asks for confirmation
                    }).show();
            return true;
        });
        return t;
    }

    private void chooseFor(int slot) {
        CharSequence[] names = new CharSequence[mApps.size() + 1];
        names[0] = getString(R.string.restore, getString(SLOT_NAMES[slot]));
        for (int i = 0; i < mApps.size(); i++) names[i + 1] = mApps.get(i).label;
        new AlertDialog.Builder(this).setTitle(R.string.choose_app).setItems(names, (d, w) -> {
            SharedPreferences.Editor e = mPrefs.edit();
            if (w == 0) {
                e.remove("slot" + slot).remove("name" + slot);
            } else {
                App a = mApps.get(w - 1);
                e.putString("slot" + slot, a.pkg).putString("name" + slot, a.label);
            }
            e.apply();
            show();
        }).show();
    }

    // ---- Status ----

    private void updateStatus() {
        if (mClock == null) return;
        Date now = new Date(now());
        if (mSky.setTime(now.getTime())) statusBar();
        int paper = mSky.night() ? Color.BLACK : Color.WHITE;
        mClock.setTextColor(mSky.night() ? Color.WHITE : Color.BLACK);
        mDate.setTextColor(paper);
        mStatus.setTextColor(paper);
        setIfChanged(mClock, new SimpleDateFormat("H:mm", Locale.getDefault()).format(now));
        setIfChanged(mDate, Type.date(now));
        BatteryManager b = getSystemService(BatteryManager.class);
        String charge = b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) + "%";
        setIfChanged(mStatus, b.isCharging() ? getString(R.string.charging, charge) : charge);
    }

    private static void setIfChanged(TextView v, String s) {
        if (!TextUtils.equals(v.getText(), s)) v.setText(s);
    }

    // ---- Helpers ----

    private void open(String pkg) {
        if (pkg.equals(READER)) {
            library(); // NeoReader has no screen of its own
            return;
        }
        if (pkg.equals(NOTES)) {
            // The library of notebooks is not exported: this takes START_ANY_ACTIVITY
            start(new Intent(Intent.ACTION_MAIN)
                    .setClassName(NOTES, "com.onyx.android.sdk.note.ui.library.ui.LibraryActivity"));
            return;
        }
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) Toast.makeText(this, R.string.not_installed, Toast.LENGTH_SHORT).show();
        else start(i);
    }

    private void start(Intent i) {
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Toast.makeText(this, R.string.cannot_open, Toast.LENGTH_SHORT).show();
        }
    }

    /** Time shown; to try the picture at another hour: am start ... --ei hour 22 */
    private long now() {
        long now = System.currentTimeMillis();
        int hour = getIntent().getIntExtra("hour", -1);
        if (hour < 0) return now;
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(java.util.Calendar.HOUR_OF_DAY, hour);
        return c.getTimeInMillis();
    }

    private TextView button(String s, View.OnClickListener l) {
        TextView b = Type.body(text(s), 22, 500);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setMinHeight(dp(56));
        b.setPadding(0, 0, dp(wide() ? 28 : 44), 0);
        b.setOnClickListener(l);
        return b;
    }

    private TextView text(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        return t;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
