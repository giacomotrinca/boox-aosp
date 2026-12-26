package org.booxaosp.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.PixelFormat;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.booxaosp.ui.Type;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The lock screen: a full page poster above every other window. Asleep, it stays on the unpowered
 * panel with the cover of the book being read; awake, it shows the time and waits for a swipe.
 * The tablet has no motion sensor: the direction of the swipe tells how it is being held.
 * With a PIN, Android's own lock screen is still underneath and asks for it.
 */
final class LockScreen {
    private static final int TYPE_SCREENSHOT = 2036; // above shade, keyguard and navigation bar
    private static final long PANEL_MS = 500; // time for the panel to finish drawing
    private static LockScreen sInstance;

    private final Context mContext;
    private final WindowManager mWindows;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private Page mPage;
    private boolean mAsleep;
    private Bitmap mCover;

    static LockScreen get(Context c) {
        if (sInstance == null) sInstance = new LockScreen(c.getApplicationContext());
        return sInstance;
    }

    private LockScreen(Context c) {
        mContext = new ContextThemeWrapper(c, R.style.Eink);
        mWindows = c.getSystemService(WindowManager.class);
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        c.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent i) {
                if (mPage == null || isInitialStickyBroadcast()) return;
                if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) wake();
                else if (!mAsleep) mPage.refresh();
            }
        }, f);
    }

    /** Draws the page to be left on the panel, then calls {@code drawn}: the screen goes off. */
    void sleep(Runnable drawn) {
        new Thread(() -> {
            // While reading the reader is running and answers at once; if not, the screen does not wait.
            Thread sync = new Thread(() -> Books.sync(mContext));
            sync.start();
            try {
                sync.join(300);
            } catch (InterruptedException e) {
                Log.w("LockScreen", e);
            }
            List<File> recent = Books.recent(mContext, 1);
            Bitmap cover = recent.isEmpty() ? null : Covers.get(mContext, recent.get(0));
            mMain.post(() -> {
                mAsleep = true;
                mCover = cover;
                show();
                mPage.getViewTreeObserver().registerFrameCommitCallback(
                        () -> mMain.postDelayed(drawn, PANEL_MS));
                mPage.invalidate();
            });
        }).start();
    }

    private void wake() {
        mAsleep = false;
        show();
    }

    private void show() {
        if (mPage != null) {
            mPage.build();
            return;
        }
        mPage = new Page(mContext);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, -1, TYPE_SCREENSHOT,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.OPAQUE);
        p.setFitInsetsTypes(0);
        p.setTitle("Lock");
        try { // hidden field: awake and untouched, it goes back to sleep after 15 seconds
            WindowManager.LayoutParams.class.getField("userActivityTimeout").setLong(p, 15000);
        } catch (ReflectiveOperationException e) {
            Log.w("LockScreen", e);
        }
        mWindows.addView(mPage, p);
    }

    /** Up = stays as it is; any other way = that is where "up" is for whoever holds it. */
    private void unlock(float dx, float dy) {
        int turn = Math.abs(dy) >= Math.abs(dx) ? (dy < 0 ? 0 : 2) : (dx > 0 ? 1 : 3);
        int now = mWindows.getDefaultDisplay().getRotation();
        Settings.System.putInt(mContext.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
        Settings.System.putInt(mContext.getContentResolver(), Settings.System.USER_ROTATION, (now + turn) % 4);
        mWindows.removeView(mPage);
        mPage = null;
        mCover = null;
    }

    private final class Page extends FrameLayout {
        private float mX;
        private float mY;
        private boolean mSwiping;

        Page(Context c) {
            super(c);
            build();
        }

        @Override
        protected void onConfigurationChanged(Configuration c) {
            super.onConfigurationChanged(c);
            build();
        }

        void refresh() {
            build();
        }

        private void build() {
            removeAllViews();
            Date now = new Date();
            SkyView sky = new SkyView(getContext(), now.getTime());
            sky.setPines(!mAsleep || mCover == null); // they would stick out from behind the cover
            int ink = sky.night() ? Color.WHITE : Color.BLACK;
            int paper = sky.night() ? Color.BLACK : Color.WHITE;
            addView(sky, new LayoutParams(-1, -1));
            if (mAsleep) { // no time: it would stand still, and wrong, on the unpowered panel
                if (mCover != null) addCover();
                return;
            }
            TextView clock = Type.display(new TextView(getContext()), 330, 800);
            clock.setLetterSpacing(-0.02f);
            clock.setTextColor(ink);
            clock.setText(new SimpleDateFormat("H:mm", Locale.getDefault()).format(now));
            LayoutParams tp = new LayoutParams(-2, -2);
            tp.leftMargin = dp(52);
            tp.topMargin = dp(44);
            addView(clock, tp);

            LinearLayout ground = new LinearLayout(getContext());
            ground.setGravity(Gravity.CENTER_VERTICAL);
            ground.setPadding(dp(64), 0, dp(64), 0);
            TextView left = Type.display(new TextView(getContext()), 44, 600);
            left.setText(Type.date(now));
            left.setTextColor(paper);
            ground.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
            TextView right = Type.display(new TextView(getContext()), 44, 600);
            right.setText(getContext().getSystemService(BatteryManager.class)
                    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) + "%");
            right.setTextColor(paper);
            ground.addView(right);
            addView(ground, new LayoutParams(-1, dp(SkyView.GROUND_DP), Gravity.BOTTOM));
        }

        /** The cover, standing on the ground in front of the Gasometer like a billboard. */
        private void addCover() {
            DisplayMetrics m = new DisplayMetrics();
            mWindows.getDefaultDisplay().getRealMetrics(m);
            boolean tall = m.heightPixels > m.widthPixels;
            float maxH = m.heightPixels * (tall ? 0.60f : 0.74f);
            float maxW = m.widthPixels * (tall ? 0.62f : 0.48f);
            float k = Math.min(maxW / mCover.getWidth(), maxH / mCover.getHeight());
            ImageView v = new ImageView(getContext());
            v.setImageBitmap(mCover);
            v.setScaleType(ImageView.ScaleType.FIT_XY);
            ColorMatrix grey = new ColorMatrix();
            grey.setSaturation(0);
            v.setColorFilter(new ColorMatrixColorFilter(grey));
            int edge = dp(6);
            v.setPadding(edge, edge, edge, edge);
            v.setBackgroundColor(Color.BLACK);
            LayoutParams p = new LayoutParams(Math.round(mCover.getWidth() * k),
                    Math.round(mCover.getHeight() * k), Gravity.BOTTOM | Gravity.START);
            p.leftMargin = dp(64);
            p.bottomMargin = dp(SkyView.GROUND_DP);
            addView(v, p);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                mSwiping = !mAsleep;
                mX = e.getX();
                mY = e.getY();
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP && mSwiping) {
                float dx = e.getX() - mX;
                float dy = e.getY() - mY;
                if (Math.max(Math.abs(dx), Math.abs(dy)) > dp(80)) unlock(dx, dy);
            }
            return true;
        }

        private int dp(int v) {
            return Math.round(v * getResources().getDisplayMetrics().density);
        }
    }
}
