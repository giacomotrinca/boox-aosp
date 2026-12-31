package org.booxaosp.home;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Bundle;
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
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Home screen for e-ink: black and white, no animations, no scrolling, one redraw per gesture. */
public class HomeActivity extends Activity {
    static final String MANGA = "app.mihon.boox";
    /** Ways to see the books, in the order of the button that changes them. */
    private static final int COVERS = 0;
    private static final int LIST = 1;
    private static final int[] VIEW_NAMES = {R.string.view_covers, R.string.view_list};
    private static final int[] ORDER_NAMES = {R.string.by_read, R.string.by_title, R.string.by_arrival};
    private static final int HEAD_DP = 104; // name of the page and what one can do with it
    static final int SIDE_DP = 64; // the same margin on every page
    private static final int UNDER_DP = 96; // the line and the name under a cover
    private static final int STATUS_DP = 44; // the status bar, over the page
    private static final int COVER_DP = (1245 - 2 * SIDE_DP - 2 * 40) / 3; // three side by side in portrait
    static final int SKY_DP = 660; // height in portrait
    private static final int DOCK_DP = 125; // room for the bar of the apps, which Android draws over this screen
    static final int SKY_WIDE_DP = 830; // width in landscape

    private SharedPreferences mPrefs;
    private FrameLayout mRoot;
    /** One thread. What is asked when the screen is already gone is dropped, not an error. */
    private final ExecutorService mCovers = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
            new ThreadPoolExecutor.DiscardPolicy());
    private int mScreen; // changes with every screen: covers that arrive late are dropped
    private Sky mSky;
    private List<App> mApps = new ArrayList<>();
    private int mPage = -1; // -1 = home, otherwise a page of apps or books
    private boolean mLibrary; // the pages show the books that came from Telegram; all the others are in our app
    private List<File> mAllBooks = new ArrayList<>();
    private List<File> mBooks = new ArrayList<>(); // those with the words looked for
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
            mApps = App.all(HomeActivity.this);
            mPage = Math.min(mPage, pages() - 1); // the last page may have been of that app alone
            show();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        mPrefs = getSharedPreferences("home", MODE_PRIVATE);
        mRoot = new FrameLayout(this);
        mRoot.setBackgroundColor(Color.WHITE);
        setContentView(mRoot);
        getWindow().setStatusBarColor(Color.TRANSPARENT); // the sky reaches the edges
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarContrastEnforced(false);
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
        mApps = App.all(this);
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
        Radio.wake(this); // if the tablet was restarted while asleep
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
    }

    /** Books may arrive while one is looking at the library. */
    private final Runnable mArrivals = new Runnable() {
        @Override
        public void run() {
            if (!mLibrary || mPage < 0) return; // show() starts it again
            mRoot.postDelayed(this, 5000);
            if (!hasWindowFocus()) return; // not under an open menu
            int order = order();
            String query = mQuery;
            mCovers.execute(() -> {
                List<File> now = find(Books.all(HomeActivity.this, true, order), query);
                runOnUiThread(() -> {
                    if (!mLibrary || mPage < 0 || !hasWindowFocus() || order != order() || !query.equals(mQuery)) return;
                    if (!now.equals(mBooks)) again();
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

    // ---- Screens ----

    private void show() {
        mScreen++;
        mSky = null;
        mRoot.removeAllViews();
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, -1);
        if (mPage >= 0 || !wide()) p.bottomMargin = dp(DOCK_DP);
        mRoot.addView(mPage < 0 ? homeScreen() : pagesScreen(), p);
        updateStatus();
        statusBar();
        mRoot.removeCallbacks(mArrivals);
        if (mLibrary && mPage >= 0) mRoot.postDelayed(mArrivals, 5000);
    }

    private void statusBar() {
        // On the decor view: the theme sets its light flag there, and flags of different views add up
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | (mPage < 0 && wide() ? View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION : 0) // there the sky reaches the bottom too
                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    }

    private View homeScreen() {
        boolean wide = wide();
        LinearLayout v = wide ? new LinearLayout(this) : column();

        mSky = new Sky(this, wide);
        v.addView(mSky, wide ? new LinearLayout.LayoutParams(dp(SKY_WIDE_DP), -1)
                : new LinearLayout.LayoutParams(-1, dp(SKY_DP)));
        LinearLayout page = column();
        page.setPadding(dp(SIDE_DP), dp(wide ? 72 : 0), dp(SIDE_DP), 0);
        v.addView(page, wide ? new LinearLayout.LayoutParams(0, -1, 1)
                : new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout head = row();
        TextView title = Type.body(text(getString(R.string.go_on)), 32, 600);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        if (!Chat.books(this).isEmpty()) head.addView(way(R.string.telegram, this::telegram));
        head.addView(way(R.string.library, () -> start(Last.library())));
        page.addView(head, new LinearLayout.LayoutParams(-1, dp(64)));

        LinearLayout cards = wide ? column() : new LinearLayout(this);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, 0, 1);
        at.topMargin = dp(12);
        page.addView(cards, at);
        resume(cards);
        LinearLayout.LayoutParams light = new LinearLayout.LayoutParams(-1, -2);
        light.setMargins(0, dp(24), 0, dp(wide ? DOCK_DP + 32 : 8));
        page.addView(new LightPanel(this), light);
        return v;
    }

    /** A word with the notch beside it: from here one goes to all the rest. */
    private View way(int name, Runnable to) {
        TextView t = Type.body(text(getString(name)), 26, 400);
        t.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.Drawable notch = getDrawable(R.drawable.notch);
        notch.setBounds(0, 0, dp(14), dp(24));
        t.setCompoundDrawables(null, null, notch, null);
        t.setCompoundDrawablePadding(dp(12));
        t.setPadding(dp(32), 0, 0, 0);
        t.setMinHeight(dp(64));
        t.setOnClickListener(x -> to.run());
        return t;
    }

    /** The last three things done, whatever they were: one touch and one is there again. */
    private void resume(LinearLayout cards) {
        boolean wide = wide();
        int screen = mScreen;
        mCovers.execute(() -> {
            if (screen != mScreen) return;
            List<Last> last = Last.all(this, 3);
            runOnUiThread(() -> {
                if (screen != mScreen) return;
                if (last.isEmpty()) {
                    TextView none = Type.body(text(getString(R.string.nothing_yet)), 24, 400);
                    none.setMaxWidth(dp(720));
                    cards.addView(none);
                }
                for (int i = 0; i < 3 && !last.isEmpty(); i++) {
                    LinearLayout.LayoutParams p = wide ? new LinearLayout.LayoutParams(-1, 0, 1) : new LinearLayout.LayoutParams(0, -1, 1);
                    if (i > 0 && wide) p.topMargin = dp(24);
                    if (i > 0 && !wide) p.leftMargin = dp(40);
                    cards.addView(i < last.size() ? card(last.get(i), wide) : new View(this), p);
                }
            });
        });
    }

    private View card(Last last, boolean wide) {
        ImageView picture = new ImageView(this);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ColorMatrix gray = new ColorMatrix();
        gray.setSaturation(0);
        picture.setColorFilter(new ColorMatrixColorFilter(gray));
        GradientDrawable edge = new GradientDrawable();
        edge.setStroke(dp(1) + 1, Color.BLACK);
        picture.setForeground(edge);
        picture.setImageBitmap(last.picture);
        TextView what = Type.body(text(last.series == null ? last.name : last.series), 23, 600);
        TextView chapter = Type.body(text(last.name), 20, 400);
        chapter.setVisibility(last.series == null ? View.GONE : View.VISIBLE);
        TextView where = Type.body(text(last.detail), 20, 400);
        for (TextView t : new TextView[] {what, chapter, where}) {
            t.setSingleLine();
            t.setEllipsize(TextUtils.TruncateAt.END);
        }
        chapter.setPadding(0, dp(6), 0, 0);
        where.setPadding(0, dp(6), 0, 0);
        Read read = new Read(this, last.read);
        LinearLayout v = wide ? row() : column();
        if (wide) {
            v.addView(picture, new LinearLayout.LayoutParams(dp(180), dp(240)));
            LinearLayout side = column();
            side.setPadding(dp(32), 0, 0, 0);
            side.addView(what);
            side.addView(chapter);
            side.addView(where);
            if (last.read >= 0) side.addView(read, new LinearLayout.LayoutParams(dp(320), dp(32)));
            v.addView(side, new LinearLayout.LayoutParams(0, -2, 1));
        } else {
            v.addView(picture, new LinearLayout.LayoutParams(-1, dp(COVER_DP * 4 / 3)));
            v.addView(read, new LinearLayout.LayoutParams(-1, dp(32)));
            v.addView(what);
            v.addView(chapter);
            v.addView(where);
        }
        v.setOnClickListener(x -> start(last.open));
        return v;
    }

    private View pagesScreen() {
        LinearLayout v = column();
        int count = mLibrary ? mBooks.size() : mApps.size();
        View page;
        if (count == 0) {
            TextView none = Type.body(text(getString(R.string.none_found)), 26, 500);
            none.setPadding(dp(SIDE_DP), dp(48), dp(SIDE_DP), 0);
            page = none;
        } else {
            page = !mLibrary ? grid(count) : view() == LIST ? list() : covers();
        }
        LinearLayout.LayoutParams head = new LinearLayout.LayoutParams(-1, dp(HEAD_DP));
        head.topMargin = dp(STATUS_DP);
        v.addView(head(), head);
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
        String name = getString(mLibrary ? R.string.telegram : R.string.apps);
        TextView title = Type.display(text(mQuery.isEmpty() || !mLibrary ? name : "“" + mQuery + "”"), 60, 800);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(0, 0, dp(20), 0);
        title.setMaxWidth(dp(520));
        if (mLibrary) title.setOnClickListener(x -> { if (!mQuery.isEmpty()) find(""); });
        bar.addView(title, new LinearLayout.LayoutParams(-2, -1));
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
        mBooks = find(mAllBooks, query);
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
                loadBooks();
                mPage = 0;
                show();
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
        int free = (wide ? 1245 : 1660) - STATUS_DP - HEAD_DP - DOCK_DP - 28;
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
            line.addView(new Read(this, Books.read(this, b)), new LinearLayout.LayoutParams(dp(180), dp(32)));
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
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(32));
            cover.addView(new Read(this, Books.read(this, b)), p);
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
        mAllBooks = Books.all(this, true, order());
        mBooks = find(mAllBooks, mQuery);
    }

    private static List<File> find(List<File> books, String query) {
        List<File> out = new ArrayList<>(books);
        if (!query.isEmpty()) out.removeIf(f -> !bare(Books.title(f)).contains(bare(query)));
        return out;
    }

    /** Without capitals and accents. */
    private static String bare(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private void read(File b) {
        own(b, mine -> start(Books.open(mine)));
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

    private void telegram() {
        mQuery = "";
        loadBooks();
        mLibrary = true;
        mPage = 0;
        show();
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
        a.icon(icon, dp(120));
        t.addView(icon, new LinearLayout.LayoutParams(dp(120), dp(120)));
        TextView name = Type.body(text(a.label), 22, 600);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER);
        name.setPadding(dp(8), dp(14), dp(8), 0);
        t.addView(name, new LinearLayout.LayoutParams(-1, -2));
        t.setOnClickListener(x -> start(a.intent()));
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
        if (mSky != null) mSky.time(new Date(now()));
    }

    // ---- Helpers ----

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
