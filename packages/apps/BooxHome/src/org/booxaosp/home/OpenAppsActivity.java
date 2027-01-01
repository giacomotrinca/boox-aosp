package org.booxaosp.home;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.booxaosp.ui.Type;

import java.util.List;
import java.util.stream.IntStream;

/**
 * The open applications, six to a page: a touch goes back to one, the cross closes it. Who closes one leaves its place
 * empty, so that only that part of the panel is drawn again and the other crosses do not move from under the finger.
 * Opened by the gesture from the bottom edge (Launcher3).
 */
public class OpenAppsActivity extends Activity {
    private static final int ACROSS = 3;
    private static final int DOWN = 2;
    private static final int GAP_DP = 32;
    private static final int NAME_DP = 68;
    private static final int TITLE_DP = 150;
    private static final int PAGES_DP = 88;
    private static final int ICON_DP = 44;

    private List<ActivityManager.RecentTaskInfo> mTasks;
    private Bitmap[] mPictures;
    private int mLeft; // not closed yet
    private int mPage;
    private FrameLayout mAll;
    private GestureDetector mGestures;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        mAll = new FrameLayout(this);
        mAll.setFitsSystemWindows(true);
        mAll.setBackgroundColor(Color.WHITE);
        setContentView(mAll);
        mGestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || Math.abs(b.getX() - a.getX()) < dp(60)) return false;
                turn(b.getX() < a.getX() ? 1 : -1);
                return true;
            }
        });
        read(true);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        finish(); // the same gesture closes the page
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!isChangingConfigurations()) finish(); // the next time the list will be another one
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        read(false); // also the places left empty are filled
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (mGestures.onTouchEvent(e)) e.setAction(MotionEvent.ACTION_CANCEL);
        return super.dispatchTouchEvent(e);
    }

    private void read(boolean opening) {
        mTasks = OpenApps.all(this);
        mLeft = mTasks.size();
        mPictures = new Bitmap[mLeft];
        // Together and before the page is shown: it is drawn once
        IntStream.range(0, mLeft).parallel().forEach(i -> mPictures[i] =
                OpenApps.picture(mTasks.get(i).taskId, opening && i == 0 && mTasks.get(i).isVisible()));
        mPage = 0;
        show();
    }

    private int pages() {
        return Math.max(1, (mTasks.size() + ACROSS * DOWN - 1) / (ACROSS * DOWN));
    }

    private void turn(int by) {
        int to = Math.max(0, Math.min(pages() - 1, mPage + by));
        if (to == mPage) return;
        mPage = to;
        show();
    }

    private void show() {
        mAll.removeAllViews();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(HomeActivity.SIDE_DP), 0, dp(HomeActivity.SIDE_DP), 0);
        page.addView(title(), new LinearLayout.LayoutParams(-1, dp(TITLE_DP)));
        if (mLeft == 0) {
            TextView none = Type.body(new TextView(this), 28, 400);
            none.setText(R.string.no_open_apps);
            page.addView(none);
            page.setOnClickListener(x -> finish());
            mAll.addView(page);
            return;
        }
        // The shape of the screen, as large as six of them can be
        int w = getResources().getDisplayMetrics().widthPixels;
        int h = getResources().getDisplayMetrics().heightPixels;
        int wide = (w - 2 * dp(HomeActivity.SIDE_DP) - (ACROSS - 1) * dp(GAP_DP)) / ACROSS;
        int high = (h - dp(TITLE_DP + PAGES_DP) - getResources().getDimensionPixelSize(
                getResources().getIdentifier("status_bar_height", "dimen", "android"))) / DOWN - dp(NAME_DP + GAP_DP);
        high = Math.min(high, wide * h / w);
        for (int y = 0; y < DOWN; y++) {
            LinearLayout row = new LinearLayout(this);
            for (int x = 0; x < ACROSS; x++) {
                int i = (mPage * DOWN + y) * ACROSS + x;
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(wide, dp(NAME_DP) + high);
                if (x > 0) p.leftMargin = dp(GAP_DP);
                row.addView(i < mTasks.size() && mTasks.get(i) != null ? card(i) : new View(this), p);
            }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.bottomMargin = dp(GAP_DP);
            page.addView(row, p);
        }
        mAll.addView(page);
        if (pages() > 1) mAll.addView(turner(), new FrameLayout.LayoutParams(-2, dp(PAGES_DP), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
    }

    private View title() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Type.display(new TextView(this), 56, 600);
        t.setText(R.string.open_apps);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (mLeft == 0) return row;
        TextView all = Type.display(new TextView(this), 35, 600);
        all.setText(R.string.close_all);
        all.setGravity(Gravity.CENTER);
        all.setPadding(dp(28), 0, dp(28), 0);
        all.setBackground(frame(3));
        all.setOnClickListener(x -> OpenApps.closeAll(this));
        row.addView(all, new LinearLayout.LayoutParams(-2, dp(72)));
        return row;
    }

    private View turner() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        TextView n = Type.body(new TextView(this), 24, 600);
        n.setText((mPage + 1) + " / " + pages());
        n.setGravity(Gravity.CENTER);
        row.addView(arrow(org.booxaosp.ui.R.drawable.ic_back, -1));
        row.addView(n, new LinearLayout.LayoutParams(dp(110), -1));
        row.addView(arrow(org.booxaosp.ui.R.drawable.ic_forward, 1));
        return row;
    }

    private View arrow(int icon, int by) {
        ImageView v = new ImageView(this);
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setImageResource(icon);
        v.setContentDescription(getString(by < 0 ? R.string.page_before : R.string.page_after));
        v.setVisibility(mPage + by < 0 || mPage + by >= pages() ? View.INVISIBLE : View.VISIBLE);
        v.setOnClickListener(x -> turn(by));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(96), -1));
        return v;
    }

    private View card(int i) {
        ActivityManager.RecentTaskInfo task = mTasks.get(i);
        App app = app(task);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        app.icon(icon, dp(ICON_DP));
        head.addView(icon, new LinearLayout.LayoutParams(dp(ICON_DP), dp(ICON_DP)));
        TextView name = Type.body(new TextView(this), 24, 600);
        name.setText(app.label);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(dp(10), 0, 0, 0);
        head.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView close = new ImageView(this);
        close.setScaleType(ImageView.ScaleType.CENTER);
        close.setImageResource(R.drawable.ic_close);
        close.setContentDescription(getString(R.string.close, app.label));
        close.setOnClickListener(x -> close(i, card));
        head.addView(close, new LinearLayout.LayoutParams(dp(NAME_DP), -1));
        card.addView(head, new LinearLayout.LayoutParams(-1, dp(NAME_DP)));

        View picture = new Picture(mPictures[i]);
        picture.setContentDescription(app.label);
        card.addView(picture, new LinearLayout.LayoutParams(-1, 0, 1));
        card.setOnClickListener(x -> {
            getSystemService(ActivityManager.class).moveTaskToFront(task.taskId, 0);
            finish();
        });
        return card;
    }

    private void close(int i, View card) {
        if (mTasks.get(i) == null) return; // touched twice
        OpenApps.close(mTasks.get(i).taskId);
        mTasks.set(i, null);
        card.setVisibility(View.INVISIBLE);
        if (--mLeft > 0) return;
        OpenApps.home(this);
        finish();
    }

    private App app(ActivityManager.RecentTaskInfo task) {
        PackageManager pm = getPackageManager();
        App a = new App();
        a.pkg = OpenApps.component(task).getPackageName();
        a.cls = OpenApps.component(task).getClassName();
        a.label = a.pkg;
        // The name and the drawing it has among the applications, not those of the page it was left on
        Intent start = pm.getLaunchIntentForPackage(a.pkg);
        if (start != null && start.getComponent() != null) a.cls = start.getComponent().getClassName();
        ResolveInfo r = pm.resolveActivity(new Intent().setClassName(a.pkg, a.cls), 0);
        if (r != null) a.label = r.loadLabel(pm).toString();
        return a;
    }

    private GradientDrawable frame(float line) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.WHITE);
        d.setStroke(Math.round(line * getResources().getDisplayMetrics().density), Color.BLACK);
        return d;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** As wide as its frame, from the top: what was seen with the tablet turned the other way is cut, not squeezed. */
    private final class Picture extends View {
        private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Bitmap mPicture;

        Picture(Bitmap picture) {
            super(OpenAppsActivity.this);
            mPicture = picture;
            ColorMatrix grey = new ColorMatrix();
            grey.setSaturation(0);
            mPaint.setColorFilter(new ColorMatrixColorFilter(grey));
            setForeground(frame(1.5f));
            ((GradientDrawable) getForeground()).setColor(Color.TRANSPARENT);
        }

        @Override
        protected void onDraw(Canvas c) {
            if (mPicture == null) return;
            int w = mPicture.getWidth();
            int h = Math.min(mPicture.getHeight(), w * getHeight() / getWidth());
            c.drawBitmap(mPicture, new Rect(0, 0, w, h), new Rect(0, 0, getWidth(), h * getWidth() / w), mPaint);
        }
    }
}
