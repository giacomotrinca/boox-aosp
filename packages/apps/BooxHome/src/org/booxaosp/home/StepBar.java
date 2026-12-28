package org.booxaosp.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;

import java.util.function.IntConsumer;

/**
 * A capsule that fills up, 32 levels, with its icon inside, or a thin one with its icon beside: tap or drag it; it
 * redraws only when the level changes.
 */
final class StepBar extends View {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final IntConsumer mListener;
    private final Drawable mIcon;
    private final boolean mThin;
    private int mValue;

    StepBar(Context c, int icon, String name, boolean thin, int value, IntConsumer listener) {
        super(c);
        mValue = value;
        mListener = listener;
        mThin = thin;
        mIcon = c.getDrawable(icon).mutate();
        mIcon.setTint(thin ? Color.BLACK : Color.WHITE);
        setContentDescription(name);
    }

    /** Someone else changed it, such as the shade. */
    void show(int value) {
        if (value == mValue) return;
        mValue = value;
        invalidate();
    }

    void set(int value) {
        value = Math.max(0, Math.min(Light.MAX, value));
        if (value == mValue) return;
        mValue = value;
        invalidate();
        mListener.accept(value);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float line = 2 * getResources().getDisplayMetrics().density;
        float h = getHeight();
        float r = h * (mThin ? .15f : .5f); // half the height of the capsule
        float left = mThin ? h * 1.1f : 0;
        float w = getWidth();
        mPaint.setColor(Color.BLACK);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(line);
        canvas.drawRoundRect(left + line / 2, h / 2 - r + line / 2, w - line / 2, h / 2 + r - line / 2, r, r, mPaint);
        mPaint.setStyle(Paint.Style.FILL);
        // At zero a disc is left, to hold the icon or the finger
        canvas.drawRoundRect(left, h / 2 - r, left + 2 * r + (w - left - 2 * r) * mValue / Light.MAX, h / 2 + r, r, r, mPaint);
        int gap = Math.round(h * (mThin ? .1f : .24f));
        mIcon.setBounds(gap, gap, Math.round(h) - gap, Math.round(h) - gap);
        mIcon.draw(canvas);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                // fall through
            case MotionEvent.ACTION_MOVE:
                float h = getHeight();
                float from = mThin ? h * 1.25f : h / 2;
                set(Math.round((e.getX() - from) * Light.MAX / (getWidth() - from - (mThin ? h * .15f : h / 2))));
                return true;
            default:
                return true;
        }
    }
}
