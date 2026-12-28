package org.booxaosp.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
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
    private static LockScreen sInstance;

    private final Context mContext;
    private final WindowManager mWindows;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private Page mPage;
    private boolean mAsleep;
    private Bitmap mArt;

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
            Bitmap art = Art.walls(mContext);
            mMain.post(() -> {
                mAsleep = true;
                mArt = art;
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
            setBackgroundColor(Color.WHITE);
            if (mArt != null) {
                ImageView art = new ImageView(getContext());
                boolean tall = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
                Matrix turn = new Matrix();
                turn.setRotate(90);
                art.setScaleType(ImageView.ScaleType.FIT_XY);
                art.setImageBitmap(tall ? mArt : Bitmap.createBitmap(mArt, 0, 0, mArt.getWidth(), mArt.getHeight(), turn, false));
                addView(art, new LayoutParams(-1, -1));
            }
            // Asleep, no time: it would stand still, and wrong, on the unpowered panel. Awake, the picture stays:
            // only this plate is drawn over it.
            if (!mAsleep) addView(plate(), plateAt());
        }

        private View plate() {
            Date now = new Date();
            LinearLayout v = new LinearLayout(getContext());
            v.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable paper = new GradientDrawable();
            paper.setColor(Color.WHITE);
            paper.setStroke(dp(3), Color.BLACK);
            paper.setCornerRadius(dp(44));
            v.setBackground(paper);
            v.setPadding(dp(44), dp(10), dp(44), dp(34));
            TextView clock = Type.display(new TextView(getContext()), 300, 800);
            clock.setLetterSpacing(-0.02f);
            clock.setTextColor(Color.BLACK);
            clock.setText(new SimpleDateFormat("H:mm", Locale.getDefault()).format(now));
            clock.setFontFeatureSettings("tnum");
            clock.setSingleLine();
            v.addView(clock, new LinearLayout.LayoutParams(-2, -2)); // as wide as it needs: the plate follows it
            TextView day = Type.display(new TextView(getContext()), 44, 600);
            day.setTextColor(Color.BLACK);
            day.setText(Type.date(now) + "  \u00b7  " + getContext().getSystemService(BatteryManager.class)
                    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) + "%");
            LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(-2, -2);
            under.topMargin = -dp(44); // the digits have no tails: the room under them is not needed
            v.addView(day, under);
            return v;
        }

        private LayoutParams plateAt() {
            LayoutParams p = new LayoutParams(-2, -2);
            p.leftMargin = dp(52);
            p.topMargin = dp(72);
            return p;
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
