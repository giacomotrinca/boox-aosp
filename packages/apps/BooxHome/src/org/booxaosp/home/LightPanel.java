package org.booxaosp.home;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.LinearLayout;

/** Two bars side by side: level on the left, warmth on the right. */
final class LightPanel extends LinearLayout {
    private final StepBar mLevel;
    private final StepBar mWarmth;
    private final ContentObserver mObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override
        public void onChange(boolean self) {
            mLevel.show(Light.level(getContext()));
            mWarmth.show(Light.warmth(getContext()));
        }
    };

    LightPanel(Context c, boolean thin) {
        super(c);
        setGravity(Gravity.CENTER_VERTICAL);
        int high = Math.round(60 * getResources().getDisplayMetrics().density);
        mLevel = new StepBar(c, R.drawable.ic_sun, c.getString(R.string.light), thin, Light.level(c), v -> Light.setLevel(c, v));
        addView(mLevel, new LayoutParams(0, high, 1));
        LayoutParams p = new LayoutParams(0, high, 1);
        p.leftMargin = thin ? high * 2 / 3 : high / 4;
        mWarmth = new StepBar(c, R.drawable.ic_flame, c.getString(R.string.warmth), thin, Light.warmth(c), v -> Light.setWarmth(c, v));
        addView(mWarmth, p);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ContentResolver r = getContext().getContentResolver();
        r.registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, mObserver);
        r.registerContentObserver(Settings.Global.getUriFor(Light.WARMTH), false, mObserver);
        mObserver.onChange(true);
    }

    @Override
    protected void onDetachedFromWindow() {
        getContext().getContentResolver().unregisterContentObserver(mObserver);
        super.onDetachedFromWindow();
    }
}
