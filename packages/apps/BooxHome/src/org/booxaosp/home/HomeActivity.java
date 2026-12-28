package org.booxaosp.home;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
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
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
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
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import org.booxaosp.ui.Bar;
import org.booxaosp.ui.Menu;
import org.booxaosp.ui.Type;

import java.io.File;
import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;

/** Home screen for e-ink: black and white, no animations, no scrolling, one redraw per gesture. */
public class HomeActivity extends Activity {
    private static final String NOTES = "com.onyx.android.note";
    private static final String READER = "com.onyx.kreader";
    static final String MANGA = "app.mihon.boox";
    /** Ways to see the books, in the order of the button that changes them. */
    private static final int COVERS = 0;
    private static final int LIST = 1;
    private static final int[] VIEW_NAMES = {R.string.view_covers, R.string.view_list};
    private static final int[] ORDER_NAMES = {R.string.by_read, R.string.by_title, R.string.by_arrival};
    private static final int HEAD_DP = 104; // name of the page and what one can do with it
    private static final int RESUME_DP = 132; // the last book read, above the others
    private static final int SIDE_DP = 64; // the same margin on every page
    private static final int UNDER_DP = 96; // the line and the name under a cover
    private static final int STATUS_DP = 44; // the status bar, over the page
    static final int SKY_DP = 742; // height in portrait
    private static final int DOCK_DP = 125; // room for the bar of the apps, which Android draws over this screen
    static final int SKY_WIDE_DP = 830; // width in landscape

    private static final class App {
        String label;
        String pkg;
        String cls;
    }

    private SharedPreferences mPrefs;
    private FrameLayout mRoot;
    private final ExecutorService mCovers = Executors.newSingleThreadExecutor();
    private int mScreen; // changes with every screen: covers that arrive late are dropped
    private TextView mClock;
    private TextView mDate;
    private List<App> mApps = new ArrayList<>();
    private int mPage = -1; // -1 = home, otherwise a page of apps or books
    private boolean mLibrary; // the pages show books
    private boolean mShelfNext; // a book was opened from its card: who closes it finds the shelf
    private boolean mChat; // only those that came from Telegram
    private boolean mChats; // there are some
    private List<File> mBooks = new ArrayList<>();
    private String mQuery = ""; // the books shown have it in the title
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
        Chat.watch(this);
        if (Art.missing(this)) Art.next(this, 0);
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
        if (mLibrary && mPage >= 0) loadBooks();
        show(); // reads the recent books again
        syncBooks(0);
        syncBooks(1500); // the reader writes its page while it closes
        mRoot.postDelayed(mArrivals, 5000);
    }

    /** Books may arrive while one is looking at the library. */
    private final Runnable mArrivals = new Runnable() {
        @Override
        public void run() {
            mRoot.postDelayed(this, 5000);
            if (!mLibrary || mPage < 0 || !hasWindowFocus()) return; // not under an open menu
            boolean chat = mChat;
            int order = order();
            String query = mQuery;
            mCovers.execute(() -> {
                List<File> now = find(Books.all(HomeActivity.this, chat, order), query);
                boolean chats = !Chat.books(HomeActivity.this).isEmpty();
                runOnUiThread(() -> {
                    if (!mLibrary || mPage < 0 || !hasWindowFocus() || chat != mChat || order != order() || !query.equals(mQuery)) return;
                    if (!now.equals(mBooks) || chats != mChats) again();
                });
            });
        }
    };

    private void syncBooks(long delay) {
        mRoot.postDelayed(() -> {
            if (mCovers.isShutdown()) return;
            mCovers.execute(() -> {
                if (Books.sync(this)) runOnUiThread(() -> {
                    if (mPage != -1 && !mLibrary) return;
                    if (mLibrary) loadBooks();
                    show();
                });
            });
        }, delay);
    }

    @Override
    protected void onStop() {
        unregisterReceiver(mTick);
        mRoot.removeCallbacks(mArrivals);
        if (mShelfNext && mPage < 0) { // out of sight: onStart draws it
            mQuery = "";
            mChat = false;
            mLibrary = true;
            mPage = 0;
        }
        mShelfNext = false;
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
        if (mLibrary && !mQuery.isEmpty() && mPage >= 0) {
            find("");
        } else if (mPage != -1) {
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
        if (!mLibrary) return wide() ? 7 : 5;
        return view() == LIST ? 1 : wide() ? 7 : 5;
    }

    private int rows() {
        if (!mLibrary) return wide() ? 4 : 6;
        return view() == LIST ? (wide() ? 10 : 15) : wide() ? 3 : 4;
    }

    private int perPage() {
        return columns() * rows();
    }

    private int first(int page) {
        return Math.max(0, page) * perPage();
    }

    /** The book to go on with, or null. */
    private File last() {
        if (!mLibrary || !mQuery.isEmpty()) return null;
        File last = null;
        for (File b : mBooks) if (Books.opened(this, b) > (last == null ? 0 : Books.opened(this, last))) last = b;
        return last;
    }

    private int order() {
        return Math.floorMod(mPrefs.getInt("order", 0), ORDER_NAMES.length);
    }

    private int view() {
        return Math.floorMod(mPrefs.getInt("books_view", COVERS), VIEW_NAMES.length);
    }

    /** Changes the view and stays on the page of the book that was first. */
    private void setView(int view) {
        int first = first(mPage);
        mPrefs.edit().putInt("books_view", view).apply();
        mPage = 0;
        while (mPage < pages() - 1 && first(mPage + 1) <= first) mPage++;
        show();
    }

    private int pages() {
        return Math.max(1, ((mLibrary ? mBooks : mApps).size() + perPage() - 1) / perPage());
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
            if (r.activityInfo.packageName.equals("com.android.privatespace")) continue; // not an app: "Add"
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
        mClock = mDate = null;
        mRoot.removeAllViews();
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, -1);
        if (mPage >= 0 || !wide()) p.bottomMargin = dp(DOCK_DP);
        mRoot.addView(mPage < 0 ? homeScreen() : pagesScreen(), p);
        updateStatus();
        statusBar();
    }

    private void statusBar() {
        // On the decor view: the theme sets its light flag there, and flags of different views add up
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    }

    private View homeScreen() {
        boolean wide = wide();
        LinearLayout v = wide ? new LinearLayout(this) : column();

        FrameLayout top = new FrameLayout(this);
        ImageView sky = new ImageView(this);
        sky.setScaleType(ImageView.ScaleType.MATRIX); // dot for dot, from the top left corner
        sky.setImageBitmap(Art.sky(this, wide));
        top.addView(sky, new FrameLayout.LayoutParams(-1, -1));
        mClock = Type.display(new TextView(this), 300, 800);
        mClock.setFontFeatureSettings("tnum");
        mClock.setLetterSpacing(-0.02f);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-2, -2);
        cp.leftMargin = dp(52);
        cp.topMargin = dp(48);
        top.addView(mClock, cp);
        mDate = Type.display(new TextView(this), 44, 600);
        FrameLayout.LayoutParams dp = new FrameLayout.LayoutParams(-2, -2);
        dp.leftMargin = dp(64);
        dp.topMargin = dp(352);
        top.addView(mDate, dp);
        v.addView(top, wide ? new LinearLayout.LayoutParams(dp(SKY_WIDE_DP), -1)
                : new LinearLayout.LayoutParams(-1, dp(SKY_DP)));
        LinearLayout page = column();
        v.addView(page, wide ? new LinearLayout.LayoutParams(0, -1, 1)
                : new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout cards = wide ? column() : new LinearLayout(this);
        cards.setPadding(dp(SIDE_DP), dp(wide ? 72 : 40), dp(SIDE_DP), 0);
        card(cards, R.string.write, R.drawable.ic_note, () -> open(NOTES), Last::note);
        card(cards, R.string.read, R.drawable.ic_book, this::library, Last::book);
        card(cards, R.string.manga, R.drawable.ic_comics, () -> open(MANGA), Last::manga);
        page.addView(cards, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout.LayoutParams light = new LinearLayout.LayoutParams(-1, -2);
        light.setMargins(dp(64), dp(20), dp(64), wide ? dp(DOCK_DP) : dp(4));
        page.addView(new LightPanel(this, true), light);
        return v;
    }

    /**
     * The name of an application, which opens it, and the last thing done there, to go on from: under it, or at its
     * side in landscape.
     */
    private void card(LinearLayout cards, int name, int icon, Runnable app, Function<Context, Last> find) {
        boolean wide = wide();
        TextView title = Type.display(text(getString(name) + " \u203a"), 60, 800); // the arrow: here is all the rest
        title.setOnClickListener(x -> app.run());
        ImageView picture = new ImageView(this);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ColorMatrix grey = new ColorMatrix();
        grey.setSaturation(0);
        picture.setColorFilter(new ColorMatrixColorFilter(grey));
        GradientDrawable edge = new GradientDrawable();
        edge.setStroke(dp(2) + 1, Color.BLACK);
        picture.setForeground(edge);
        picture.setBackground(edge);
        picture.setClipToOutline(true);
        picture.setOnClickListener(x -> app.run());
        TextView what = Type.body(text(""), 24, 600);
        TextView where = Type.body(text(""), 20, 500);
        for (TextView t : new TextView[] {what, where}) {
            t.setSingleLine();
            t.setEllipsize(TextUtils.TruncateAt.END);
        }
        what.setPadding(0, dp(12), 0, 0);
        LinearLayout v;
        LinearLayout.LayoutParams at;
        if (wide) {
            v = row();
            v.addView(picture, new LinearLayout.LayoutParams(dp(196), -1));
            LinearLayout side = column();
            side.setPadding(dp(32), 0, 0, 0);
            side.addView(title, new LinearLayout.LayoutParams(-1, -2));
            side.addView(what);
            side.addView(where);
            v.addView(side, new LinearLayout.LayoutParams(0, -2, 1));
            at = new LinearLayout.LayoutParams(-1, 0, 1);
            if (cards.getChildCount() > 0) at.topMargin = dp(28);
        } else {
            v = column();
            v.addView(title, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1);
            p.topMargin = dp(10);
            v.addView(picture, p);
            v.addView(what);
            v.addView(where);
            at = new LinearLayout.LayoutParams(0, -1, 1);
            if (cards.getChildCount() > 0) at.leftMargin = dp(34);
        }
        cards.addView(v, at);
        int screen = mScreen;
        mCovers.execute(() -> {
            if (screen != mScreen) return;
            Last last = find.apply(this);
            runOnUiThread(() -> {
                if (screen != mScreen) return;
                if (last == null || last.picture == null) {
                    int side = dp(wide ? 52 : 120);
                    picture.setPadding(side, side, side, side);
                    picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    picture.setImageResource(icon);
                    picture.setColorFilter(Color.BLACK);
                    if (last == null) return;
                } else {
                    picture.setImageBitmap(last.picture);
                }
                what.setText(last.name);
                where.setText(last.detail);
                if (last.book != null) picture.setOnClickListener(x -> own(last.book, mine -> {
                    mShelfNext = true;
                    start(Books.open(this, mine));
                }));
                else if (last.open != null) picture.setOnClickListener(x -> start(last.open));
            });
        });
    }

    private View pagesScreen() {
        LinearLayout v = column();
        int count = mLibrary ? mBooks.size() : mApps.size();
        View page;
        if (count == 0) {
            TextView none = Type.body(text(getString(mQuery.isEmpty() ? R.string.no_books : R.string.none_found)), 26, 500);
            none.setPadding(dp(SIDE_DP), dp(48), dp(SIDE_DP), 0);
            page = none;
        } else {
            page = !mLibrary ? grid(count) : view() == LIST ? list() : covers();
        }
        LinearLayout.LayoutParams head = new LinearLayout.LayoutParams(-1, dp(HEAD_DP));
        head.topMargin = dp(STATUS_DP);
        v.addView(head(), head);
        File last = last();
        if (last != null) v.addView(resume(last));
        v.addView(page, new LinearLayout.LayoutParams(-1, 0, 1));
        return v;
    }

    /** Names in columns, read from the top down like an index. */
    private View grid(int count) {
        LinearLayout grid = column();
        grid.setPadding(dp(SIDE_DP), dp(28), dp(SIDE_DP), 0);
        int columns = columns();
        int rows = rows();
        int first = first(mPage);
        for (int y = 0; y < rows; y++) {
            LinearLayout line = new LinearLayout(this);
            for (int x = 0; x < columns; x++) {
                int k = first + y * columns + x;
                line.addView(k >= count ? new View(this) : app(mApps.get(k)), new LinearLayout.LayoutParams(0, -1, 1));
            }
            grid.addView(line, new LinearLayout.LayoutParams(-1, 0, 1));
        }
        return grid;
    }

    /** What is shown and its commands, along the bottom edge: the same row as in Notes. */
    private View head() {
        LinearLayout bar = row();
        String name = getString(mLibrary ? R.string.books : R.string.apps);
        TextView title = Type.display(text(mQuery.isEmpty() || !mLibrary ? name : "“" + mQuery + "”"), 60, 800);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(0, 0, dp(20), 0);
        title.setMaxWidth(dp(520));
        if (mLibrary && mChats && mQuery.isEmpty()) {
            bar.addView(section(R.string.books, false));
            bar.addView(section(R.string.telegram, true));
        } else {
            if (mLibrary) title.setOnClickListener(x -> { if (!mQuery.isEmpty()) find(""); });
            bar.addView(title, new LinearLayout.LayoutParams(-2, -1));
        }
        if (mLibrary) bar.addView(icon(R.drawable.ic_search, R.string.search, x -> search()));
        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        if (pages() > 1) {
            View back = icon(R.drawable.ic_back, R.string.previous_page, x -> { if (mPage > 0) go(-1); });
            back.setAlpha(mPage > 0 ? 1 : .3f);
            bar.addView(back);
            bar.addView(Type.display(text(getString(R.string.page_of, mPage + 1, pages())), 34, 600));
            View next = icon(R.drawable.ic_forward, R.string.next_page, x -> go(1));
            next.setAlpha(mPage < pages() - 1 ? 1 : .3f);
            bar.addView(next);
        }
        if (mLibrary) bar.addView(icon(R.drawable.ic_more, R.string.more, x -> more()));
        bar.setPadding(dp(SIDE_DP), 0, dp(SIDE_DP - 24), 0); // the icons have their own room around
        return bar;
    }

    /** The books, or those that came from Telegram: the one shown is a black block, as the sections of Manga. */
    private View section(int name, boolean chat) {
        TextView t = Type.display(text(getString(name)), 40, 800);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(28), 0, dp(28), 0);
        if (chat == mChat) {
            t.setTextColor(Color.WHITE);
            GradientDrawable ink = new GradientDrawable();
            ink.setColor(Color.BLACK);
            t.setBackground(ink);
        }
        t.setOnClickListener(x -> {
            if (chat == mChat) return;
            mChat = chat;
            find("");
        });
        t.setLayoutParams(new LinearLayout.LayoutParams(-2, dp(68)));
        return t;
    }

    private View icon(int icon, int name, View.OnClickListener l) {
        ImageView v = new ImageView(this);
        v.setImageResource(icon);
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setContentDescription(getString(name));
        v.setOnClickListener(l);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(84), -1));
        return v;
    }

    private void search() {
        Bar.search(mRoot, mQuery, getString(R.string.search_titles), mRoot.getWidth() / 2, mRoot.getHeight(), this::find);
    }

    private void find(String query) {
        mQuery = query;
        loadBooks();
        mPage = 0;
        show();
    }

    private void more() {
        Menu m = new Menu(mRoot).head(getString(R.string.view));
        for (int i = 0; i < VIEW_NAMES.length; i++) {
            int view = i;
            m.add(getString(VIEW_NAMES[i]), i == view(), () -> setView(view));
        }
        m.line().head(getString(R.string.order));
        for (int i = 0; i < ORDER_NAMES.length; i++) {
            int order = i;
            m.add(getString(ORDER_NAMES[i]), i == order(), () -> {
                mPrefs.edit().putInt("order", order).apply();
                find(mQuery);
            });
        }
        m.showLeftOf(mRoot.getWidth() - dp(SIDE_DP), dp(STATUS_DP + HEAD_DP));
    }

    /** The covers, all of them whole. */
    private View covers() {
        boolean wide = wide();
        int first = first(mPage);
        int columns = columns();
        int rows = rows();
        LinearLayout shelf = column();
        shelf.setPadding(dp(SIDE_DP), dp(28), dp(SIDE_DP), 0);
        int width = ((wide ? 1660 : 1245) - 2 * SIDE_DP - (columns - 1) * 36) / columns;
        int free = (wide ? 1245 : 1660) - STATUS_DP - HEAD_DP - DOCK_DP - 28 - (last() == null ? 0 : RESUME_DP + 2);
        int height = Math.min(width * 141 / 100, free / rows - UNDER_DP);
        for (int y = 0; y < rows; y++) {
            LinearLayout line = new LinearLayout(this);
            for (int x = 0; x < columns; x++) {
                int k = first + y * columns + x;
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(width), -1);
                p.rightMargin = x < columns - 1 ? dp(36) : 0;
                line.addView(k >= mBooks.size() ? new View(this) : book(mBooks.get(k), width, height, 26, Gravity.START), p);
            }
            shelf.addView(line, new LinearLayout.LayoutParams(-1, 0, 1));
        }
        return shelf;
    }

    /** The last book read, one touch away: the same strip as in Manga. */
    private View resume(File b) {
        LinearLayout v = row();
        FrameLayout box = new FrameLayout(this);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, dp(RESUME_DP - 24));
        bp.leftMargin = dp(SIDE_DP);
        v.addView(box, bp);
        LinearLayout side = column();
        side.setGravity(Gravity.CENTER_VERTICAL);
        side.setPadding(dp(20), 0, dp(20), 0);
        TextView title = Type.display(text(Books.title(b)), 36, 800);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        side.addView(title);
        String page = Books.page(this, b);
        if (!page.isEmpty()) side.addView(Type.body(text(page), 21, 400));
        v.addView(side, new LinearLayout.LayoutParams(0, -1, 1));
        TextView go = Type.display(text(getString(R.string.go_on) + " \u203A"), 34, 700);
        go.setTextColor(Color.WHITE);
        go.setBackgroundColor(Color.BLACK);
        go.setGravity(Gravity.CENTER);
        go.setPadding(dp(40), 0, dp(40), 0);
        v.addView(go, new LinearLayout.LayoutParams(-2, -1));
        actions(v, b);
        LinearLayout all = column();
        all.addView(v, new LinearLayout.LayoutParams(-1, dp(RESUME_DP)));
        View line = new View(this);
        line.setBackgroundColor(Color.BLACK);
        all.addView(line, new LinearLayout.LayoutParams(-1, dp(1) + 1));
        cover(box, b, 200, RESUME_DP - 24);
        return all;
    }

    /** Draws the cover in its place as soon as it is read. */
    private void cover(FrameLayout box, File b, int width, int height) {
        int screen = mScreen;
        mCovers.execute(() -> {
            if (screen != mScreen) return;
            Bitmap front = Covers.get(this, b);
            runOnUiThread(() -> {
                if (screen == mScreen) show(box, front, b, width, height);
            });
        });
    }

    /** A page or a cover, whole and with its edge; if there is none, the title makes a cover. Sizes in dp. */
    private void show(FrameLayout box, Bitmap b, File f, int width, int height) {
        box.removeAllViews();
        GradientDrawable edge = new GradientDrawable();
        edge.setStroke(dp(2), Color.BLACK);
        if (b == null) {
            int w = Math.min(width, height * 100 / 141);
            TextView plain = Type.display(text(Books.title(f)), w / 6, 800);
            plain.setPadding(dp(w / 12), dp(w / 12), dp(w / 12), dp(w / 12));
            plain.setEllipsize(TextUtils.TruncateAt.END);
            plain.setMaxLines(6);
            plain.setBackground(edge);
            box.addView(plain, new FrameLayout.LayoutParams(dp(w), dp(height), Gravity.BOTTOM));
            return;
        }
        float k = Math.min(dp(width) / (float) b.getWidth(), dp(height) / (float) b.getHeight());
        ImageView i = new ImageView(this);
        i.setImageBitmap(b);
        i.setScaleType(ImageView.ScaleType.FIT_XY);
        ColorMatrix grey = new ColorMatrix();
        grey.setSaturation(0);
        i.setColorFilter(new ColorMatrixColorFilter(grey));
        i.setForeground(edge);
        // Resting at the bottom, as on a shelf
        box.addView(i, new FrameLayout.LayoutParams(Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), Gravity.BOTTOM));
    }

    /** One book for each row: for those who have many. */
    private View list() {
        LinearLayout v = column();
        v.setPadding(dp(SIDE_DP), dp(12), dp(SIDE_DP), 0);
        int first = first(mPage);
        for (int i = 0; i < rows(); i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1);
            if (first + i >= mBooks.size()) {
                v.addView(new View(this), p);
                continue;
            }
            File b = mBooks.get(first + i);
            LinearLayout line = row();
            TextView title = Type.display(text(Books.title(b)), 38, 700);
            title.setMaxLines(1);
            title.setEllipsize(TextUtils.TruncateAt.END);
            line.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            TextView type = Type.body(text(Books.type(b)), 20, 500);
            type.setPadding(dp(24), 0, dp(24), 0);
            line.addView(type);
            line.addView(new Read(this, Books.read(this, b), 8), new LinearLayout.LayoutParams(dp(180), dp(8)));
            TextView at = Type.body(text(Books.page(this, b)), 20, 500);
            at.setGravity(Gravity.END);
            line.addView(at, new LinearLayout.LayoutParams(dp(130), -2));
            LinearLayout all = column();
            all.addView(line, new LinearLayout.LayoutParams(-1, 0, 1));
            View under = new View(this);
            under.setBackgroundColor(Color.BLACK);
            all.addView(under, new LinearLayout.LayoutParams(-1, dp(1)));
            actions(all, b);
            v.addView(all, p);
        }
        return v;
    }

    /** Cover, how far one is, and title. */
    private View book(File b, int width, int height, int titleSp, int side) {
        LinearLayout v = column();
        v.setGravity(side);
        LinearLayout cover = column(); // as wide as the cover, whatever that is
        FrameLayout box = new FrameLayout(this);
        cover.addView(box, new LinearLayout.LayoutParams(-2, dp(height)));
        v.addView(cover, new LinearLayout.LayoutParams(-2, -2));
        TextView t = Type.display(text(Books.title(b)), titleSp, 650);
        t.setMaxLines(mPage < 0 ? 1 : 2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(side);
        t.setPadding(0, dp(mPage < 0 ? 12 : 8), 0, 0);
        String page = Books.page(this, b);
        TextView at = Type.body(text(page), mPage < 0 ? 20 : 17, 500);
        at.setGravity(side);
        at.setPadding(0, dp(3), 0, 0);
        if (mPage >= 0 && Books.read(this, b) > 0) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(6));
            p.topMargin = dp(8);
            cover.addView(new Read(this, Books.read(this, b), 6), p);
        }
        v.addView(t, new LinearLayout.LayoutParams(mPage < 0 ? dp(width) : -1, -2));
        if (mPage < 0 && !page.isEmpty()) v.addView(at, new LinearLayout.LayoutParams(dp(width), -2)); // elsewhere the line tells it
        actions(v, b);
        cover(box, b, width, height);
        return v;
    }

    /** Touch to read; hold for the commands, as in Notes. */
    private void actions(View v, File b) {
        v.setOnClickListener(x -> read(b));
        v.setOnLongClickListener(x -> {
            select(v, b);
            return true;
        });
    }

    private void select(View on, File b) {
        int[] at = new int[2];
        int[] me = new int[2];
        on.getLocationInWindow(at);
        mRoot.getLocationInWindow(me);
        View ring = new View(this);
        GradientDrawable dash = new GradientDrawable();
        dash.setStroke(dp(3), Color.BLACK, dp(11), dp(7));
        ring.setBackground(dash);
        int out = on.getWidth() < mRoot.getWidth() ? dp(9) : -dp(9); // around it, or inside if there is no room
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(on.getWidth() + 2 * out, on.getHeight() + 2 * out);
        p.leftMargin = at[0] - me[0] - out;
        p.topMargin = at[1] - me[1] - out;
        mRoot.addView(ring, p);
        int middle = at[0] + on.getWidth() / 2;
        int above = at[1] - dp(Bar.HIGH_DP + 24);
        int y = above >= dp(STATUS_DP) ? above : Math.min(at[1] + on.getHeight() + dp(24), mRoot.getHeight() - dp(Bar.HIGH_DP + 12));
        if (on.getHeight() > mRoot.getHeight() / 2) y = mRoot.getHeight() / 2;
        int where = y;
        Bar bar = new Bar(this, 36 + 3 * Bar.CELL_DP);
        PopupWindow.OnDismissListener end = () -> mRoot.removeView(ring);
        bar.win.setOnDismissListener(end);
        bar.icon(R.drawable.ic_rename, R.string.rename, () -> {
            bar.win.setOnDismissListener(null);
            bar.win.dismiss();
            own(b, mine -> Bar.rename(mRoot, Books.title(mine), middle, where, name -> {
                String wrong = Books.rename(this, mine, name);
                if (wrong == null) again();
                return wrong;
            }).win.setOnDismissListener(end));
        });
        bar.icon(R.drawable.ic_share, R.string.share, () -> {
            bar.win.dismiss();
            own(b, this::share);
        });
        bar.icon(R.drawable.ic_delete, R.string.delete, () -> {
            bar.win.setOnDismissListener(null);
            bar.win.dismiss();
            Bar sure = new Bar(this, 760);
            sure.win.setOnDismissListener(end);
            sure.word(getString(R.string.delete_question, cut(Books.title(b))), false, null).space()
                    .word(getString(R.string.no), false, sure.win::dismiss)
                    .word(getString(R.string.delete), true, () -> {
                        sure.win.dismiss();
                        if (!Books.delete(this, b)) Toast.makeText(this, R.string.cannot_delete, Toast.LENGTH_SHORT).show();
                        again();
                    });
            sure.show(mRoot, middle, where);
        });
        bar.show(mRoot, middle, where);
    }

    private static String cut(String s) {
        return s.length() <= 28 ? s : s.substring(0, 27).trim() + "…";
    }

    /** After a change of the files. */
    private void again() {
        loadBooks();
        mPage = Math.min(mPage, pages() - 1); // it may have been alone in the last page
        show();
    }

    private void loadBooks() {
        mChats = !Chat.books(this).isEmpty();
        mChat &= mChats;
        mBooks = find(Books.all(this, mChat, order()), mQuery);
    }

    private static List<File> find(List<File> books, String query) {
        if (!query.isEmpty()) books.removeIf(f -> !bare(Books.title(f)).contains(bare(query)));
        return books;
    }

    /** Without capitals and accents. */
    private static String bare(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private void read(File b) {
        own(b, mine -> start(Books.open(this, mine)));
    }

    /** What the file of Telegram needs before it is touched: a copy of ours, that the reader can open and write on. */
    private void own(File b, java.util.function.Consumer<File> then) {
        if (!Chat.theirs(b)) {
            then.accept(b);
            return;
        }
        mCovers.execute(() -> {
            File mine = null;
            try {
                mine = Chat.copy(this, b);
            } catch (java.io.IOException e) {
                android.util.Log.w("BooxHome", "Not copied", e);
            }
            File done = mine;
            runOnUiThread(() -> {
                if (done != null) then.accept(done);
                else Toast.makeText(this, R.string.cannot_open_file, Toast.LENGTH_SHORT).show();
            });
        });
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

    private void library() {
        mQuery = "";
        mChat = false;
        loadBooks();
        mLibrary = true;
        mPage = 0;
        show();
    }

    /** The icon in one ink if the app has one like that, in greys otherwise. */
    private void ink(ImageView v, App a) {
        Drawable d;
        try {
            d = getPackageManager().getActivityIcon(new ComponentName(a.pkg, a.cls));
        } catch (PackageManager.NameNotFoundException e) {
            return; // uninstalled just now
        }
        if (!(d instanceof AdaptiveIconDrawable)) {
            v.setPadding(dp(20), dp(20), dp(20), dp(20));
        } else {
            AdaptiveIconDrawable icon = (AdaptiveIconDrawable) d;
            Drawable mono = icon.getMonochrome();
            if (mono != null) {
                mono = mono.mutate();
                mono.setTint(Color.BLACK);
            }
            // Its layers are half as large again as what is meant to be seen
            d = new InsetDrawable(mono != null ? mono : new LayerDrawable(new Drawable[] {icon.getBackground(), icon.getForeground()}),
                    -AdaptiveIconDrawable.getExtraInsetFraction());
            if (mono != null) {
                v.setImageDrawable(d);
                return;
            }
        }
        ColorMatrix grey = new ColorMatrix();
        grey.setSaturation(0);
        v.setColorFilter(new ColorMatrixColorFilter(grey));
        v.setImageDrawable(d);
    }

    private View app(App a) {
        LinearLayout t = column();
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView icon = new ImageView(this);
        GradientDrawable edge = new GradientDrawable();
        edge.setColor(Color.WHITE);
        icon.setBackground(edge);
        icon.setClipToOutline(true);
        GradientDrawable line = new GradientDrawable();
        line.setStroke(dp(2) + 1, Color.BLACK);
        icon.setForeground(line);
        ink(icon, a);
        t.addView(icon, new LinearLayout.LayoutParams(dp(120), dp(120)));
        TextView name = Type.body(text(a.label), 22, 600);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER);
        name.setPadding(dp(8), dp(14), dp(8), 0);
        t.addView(name, new LinearLayout.LayoutParams(-1, -2));
        t.setOnClickListener(x -> start(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(a.pkg, a.cls)));
        t.setOnLongClickListener(x -> {
            int root = Root.choice(a.pkg);
            Uri u = Uri.fromParts("package", a.pkg, null);
            Menu m = new Menu(mRoot).head(a.label)
                    .add(getString(R.string.app_info), false, () -> start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, u)))
                    // Android asks for confirmation
                    .add(getString(R.string.uninstall), false, () -> start(new Intent(Intent.ACTION_DELETE, u)));
            if (root >= 0) m.add(getString(root == 1 ? R.string.root_allowed : R.string.root_denied), false, () -> Root.forget(a.pkg));
            int[] at = new int[2];
            t.getLocationInWindow(at);
            m.show(at[0], at[1] + t.getHeight());
            return true;
        });
        return t;
    }

    // ---- Status ----

    private void updateStatus() {
        if (mClock == null) return;
        Date now = new Date(now());
        setIfChanged(mClock, new SimpleDateFormat("H:mm", Locale.getDefault()).format(now));
        BatteryManager b = getSystemService(BatteryManager.class);
        String charge = b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) + "%";
        setIfChanged(mDate, Type.date(now) + "  \u00b7  " + (b.isCharging() ? getString(R.string.charging, charge) : charge));
    }

    private static void setIfChanged(TextView v, String s) {
        if (!TextUtils.equals(v.getText(), s)) v.setText(s);
    }

    // ---- Helpers ----

    /** The library of notebooks is not exported: this takes START_ANY_ACTIVITY. */
    static Intent notes() {
        return new Intent(Intent.ACTION_MAIN)
                .setClassName(NOTES, "com.onyx.android.sdk.note.ui.library.ui.LibraryActivity");
    }

    private void open(String pkg) {
        if (pkg.equals(READER)) {
            library(); // NeoReader has no screen of its own
            return;
        }
        if (pkg.equals(NOTES)) {
            start(notes());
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
            mShelfNext = false;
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
