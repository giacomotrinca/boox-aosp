package org.booxaosp.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import java.util.Date;

/**
 * The lock screen: the sky of the home page on a white page, or the drawing chosen instead, above every other window. Asleep, it stays on the unpowered
 * panel; awake, only the time is added, in the corner that the sky leaves white, and it waits for a swipe.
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
    /** Locked with the key, and not opened since: only then Wi-Fi and Bluetooth sleep too. */
    private boolean mByKey;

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
            Drawings.prepare(mContext); // read here, not while drawing
            if (Drawings.shown() == null) Art.sky(mContext, wide());
            mMain.post(() -> {
                mAsleep = true;
                show();
                mByKey |= Radio.byKey(mContext);
                if (mByKey) Radio.sleep(mContext);
                mPage.getViewTreeObserver().registerFrameCommitCallback(
                        () -> mMain.postDelayed(drawn, PANEL_MS));
                mPage.invalidate();
                // Who touches the key again while the screen is going off gets no SCREEN_ON
                mMain.postDelayed(() -> {
                    if (mAsleep && mPage != null && mContext.getSystemService(PowerManager.class).isInteractive()) wake();
                }, 4 * PANEL_MS);
            });
        }).start();
    }

    private boolean wide() {
        return mContext.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    private void wake() {
        mAsleep = false;
        show();
        Radio.wake(mContext);
        Art.next(mContext, 5000);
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
        mByKey = false;
    }

    private final class Page extends FrameLayout {
        private float mX;
        private float mY;
        private boolean mSwiping;
        private Sky mSky;
        private boolean mWide;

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
            mSky.time(new Date());
        }

        /** Waking up does not touch the picture: the panel draws only the corner of the time. */
        private void build() {
            boolean wide = wide();
            if (mSky == null || mWide != wide || mAsleep && !mSky.current(wide)) {
                removeAllViews();
                setBackgroundColor(Color.WHITE);
                mWide = wide;
                Bitmap page = Drawings.shown();
                mSky = page == null ? new Sky(getContext(), wide)
                        : Sky.page(getContext(), page, mWindows.getDefaultDisplay().getRotation());
                addView(mSky, page != null ? new LayoutParams(-1, -1) : wide ? new LayoutParams(dp(HomeActivity.SKY_WIDE_DP), -1) : new LayoutParams(-1, dp(HomeActivity.SKY_DP)));
            }
            refresh();
            mSky.showTime(!mAsleep);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                if (mAsleep) wake(); // a finger means that somebody is here
                mSwiping = true;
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
