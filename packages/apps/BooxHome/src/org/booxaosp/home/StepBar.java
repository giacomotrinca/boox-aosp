package org.booxaosp.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import java.util.function.IntConsumer;

/** Thin line with a dot, 32 levels: tap or drag it; it redraws only when the level changes. */
final class StepBar extends View {
    private final Paint mPaint = new Paint();
    private final IntConsumer mListener;
    private int mValue;

    StepBar(Context c, int value, IntConsumer listener) {
        super(c);
        mValue = value;
        mListener = listener;
        mPaint.setColor(Color.BLACK);
        mPaint.setAntiAlias(true);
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
        float d = getResources().getDisplayMetrics().density;
        float r = 8 * d;
        float y = Math.round(getHeight() / 2f);
        float x = r + (getWidth() - 2 * r) * mValue / Light.MAX;
        canvas.drawRect(r, y - d / 2, getWidth() - r, y + d / 2, mPaint);
        canvas.drawRect(r, y - 1.5f * d, x, y + 1.5f * d, mPaint);
        canvas.drawCircle(x, y, r, mPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                // fall through
            case MotionEvent.ACTION_MOVE:
                float r = 8 * getResources().getDisplayMetrics().density;
                set(Math.round((e.getX() - r) * Light.MAX / (getWidth() - 2 * r)));
                return true;
            default:
                return true;
        }
    }
}
