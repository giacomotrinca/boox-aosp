package org.booxaosp.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;

import java.util.function.IntConsumer;

/** A capsule that fills up, 32 levels, its icon inside: tap or drag it; it redraws only when the level changes. */
final class StepBar extends View {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final IntConsumer mListener;
    private final Drawable mIcon;
    private final int mInk;
    private int mValue;

    /** @param dark white on black instead of black on white */
    StepBar(Context c, int icon, String name, boolean dark, int value, IntConsumer listener) {
        super(c);
        mValue = value;
        mListener = listener;
        mInk = dark ? Color.WHITE : Color.BLACK;
        mIcon = c.getDrawable(icon).mutate();
        mIcon.setTint(dark ? Color.BLACK : Color.WHITE);
        setContentDescription(name);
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
        float w = getWidth();
        float h = getHeight();
        mPaint.setColor(mInk);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(line);
        canvas.drawRoundRect(line / 2, line / 2, w - line / 2, h - line / 2, h / 2, h / 2, mPaint);
        mPaint.setStyle(Paint.Style.FILL);
        // At zero a disc is left, to hold the icon
        canvas.drawRoundRect(0, 0, h + (w - h) * mValue / Light.MAX, h, h / 2, h / 2, mPaint);
        int gap = Math.round(h * .24f);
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
                set(Math.round((e.getX() - h / 2) * Light.MAX / (getWidth() - h)));
                return true;
            default:
                return true;
        }
    }
}
