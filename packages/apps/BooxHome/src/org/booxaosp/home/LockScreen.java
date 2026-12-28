package org.booxaosp.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextPaint;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.booxaosp.ui.Type;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * The lock screen: a full page poster above every other window. Asleep, it stays on the unpowered
 * panel, a new picture of the Ising model each time; awake, it adds the time and waits for a swipe.
 * The tablet has no motion sensor: the direction of the swipe tells how it is being held.
 * With a PIN, Android's own lock screen is still underneath and asks for it.
 */
final class LockScreen {
    private static final int TYPE_SCREENSHOT = 2036; // above shade, keyguard and navigation bar
    private static final long PANEL_MS = 500; // time for the panel to finish drawing
    /** The corner that the picture leaves to the time: more than it needs, since the black may come in a little. */
    static final int CLOCK_RIGHT_DP = 1064;
    static final int CLOCK_BOTTOM_DP = 620;
    private static LockScreen sInstance;

    private final Context mContext;
    private final WindowManager mWindows;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private Page mPage;
    private boolean mAsleep;
    private Bitmap mArt;
    private Bitmap mClock; // mArt with room for the time
    private boolean mClockWide;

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
            boolean wide = mContext.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
            Bitmap art = Art.walls(mContext);
            Bitmap clock = Art.clock(mContext, wide);
            mMain.post(() -> {
                mAsleep = true;
                mArt = art;
                mClock = clock;
                mClockWide = wide;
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
        mArt = null;
        mClock = null;
    }

    private final class Page extends FrameLayout {
        private float mX;
        private float mY;
        private boolean mSwiping;
        private Time mTime;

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
            if (mTime != null) mTime.invalidate();
        }

        private void build() {
            removeAllViews();
            mTime = null;
            setBackgroundColor(Color.WHITE);
            boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
            if (!mAsleep && (mClock == null || mClockWide != wide)) {
                mClock = Art.clock(mContext, wide);
                mClockWide = wide;
            }
            Bitmap picture = mAsleep ? mArt : mClock;
            if (picture != null) {
                ImageView art = new ImageView(getContext());
                Matrix turn = new Matrix();
                turn.setRotate(90);
                art.setScaleType(ImageView.ScaleType.FIT_XY);
                art.setImageBitmap(!wide ? picture : Bitmap.createBitmap(picture, 0, 0, picture.getWidth(), picture.getHeight(), turn, false));
                addView(art, new LayoutParams(-1, -1));
            }
            // Asleep, no time: it would stand still, and wrong, on the unpowered panel.
            if (!mAsleep) addView(mTime = new Time(getContext()), new LayoutParams(-1, -1));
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

    /** The time and the date, straight on the picture. Sizes in dp: it is part of the picture, not text to be read. */
    private static final class Time extends View {
        private final TextPaint mBig;
        private final TextPaint mSmall;

        Time(Context c) {
            super(c);
            mBig = paint(c, 483, 800);
            mBig.setFontFeatureSettings("tnum");
            mSmall = paint(c, 47, 600);
        }

        private TextPaint paint(Context c, int dp, int weight) {
            TextPaint p = Type.display(new TextView(c), dp, weight).getPaint();
            p.setTextSize(dp(dp));
            p.setColor(Color.BLACK);
            return p;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            Date now = new Date();
            String time = new SimpleDateFormat("H:mm", Locale.getDefault()).format(now);
            String day = Type.date(now) + "  \u00b7  " + getContext().getSystemService(BatteryManager.class)
                    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) + "%";
            write(canvas, time, dp(410), mBig);
            write(canvas, day, dp(481), mSmall);
            setContentDescription(time + ", " + day);
        }

        /** The ink starts at the margin, not the empty side of the first letter: big and small line up. */
        private void write(Canvas canvas, String text, float y, TextPaint p) {
            Rect ink = new Rect();
            p.getTextBounds(text, 0, 1, ink);
            canvas.drawText(text, dp(64) - ink.left, y, p);
        }

        private float dp(int v) {
            return v * getResources().getDisplayMetrics().density;
        }
    }
}
