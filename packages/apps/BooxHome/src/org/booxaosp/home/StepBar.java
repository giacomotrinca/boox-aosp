package org.booxaosp.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

import org.booxaosp.ui.Type;

import java.util.function.IntConsumer;

/**
 * A ruler with 32 steps and a notch that moves along it, its icon at the left: the only black that moves is the notch,
 * so little is drawn again and nothing leaves a ghost. Tap or drag it.
 */
final class StepBar extends View {
    static final int HIGH_DP = 84;
    private static final int BASE_DP = 24; // the line of the ruler
    private static final int ICON_DP = 36;
    private static final int FROM_DP = 64; // where the ruler starts
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mText;
    private final String mName;
    private final Path mNotch = new Path();
    private final IntConsumer mListener;
    private final Drawable mIcon;
    private int mValue;

    StepBar(Context c, int icon, String name, int value, IntConsumer listener) {
        super(c);
        mValue = value;
        mListener = listener;
        mIcon = c.getDrawable(icon).mutate();
        mIcon.setTint(Color.BLACK);
        setContentDescription(name);
        mName = name;
        mText = new Paint(Type.body(new TextView(c), 20, 400).getPaint());
        mPaint.setColor(Color.BLACK);
        mPaint.setStrokeWidth(dp(1.5f));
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
        float base = dp(BASE_DP);
        int half = Math.round(dp(ICON_DP / 2f));
        mIcon.setBounds(0, Math.round(base) - half, 2 * half, Math.round(base) + half);
        mIcon.draw(canvas);
        float left = dp(FROM_DP);
        float right = getWidth() - dp(12);
        canvas.drawLine(left, base, right, base, mPaint);
        for (int i = 0; i <= Light.MAX; i += 2) {
            float x = left + (right - left) * i / Light.MAX;
            canvas.drawLine(x, base, x, base - dp(i % 8 == 0 ? 16 : 9), mPaint);
        }
        float x = left + (right - left) * mValue / Light.MAX;
        mNotch.reset();
        mNotch.moveTo(x, base + dp(1));
        mNotch.lineTo(x - dp(12), base + dp(23));
        mNotch.lineTo(x + dp(12), base + dp(23));
        mNotch.close();
        canvas.drawPath(mNotch, mPaint);
        float under = getHeight() - dp(8);
        canvas.drawText(mName, left, under, mText);
        String value = String.valueOf(mValue);
        canvas.drawText(value, right - mText.measureText(value), under, mText);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                // fall through
            case MotionEvent.ACTION_MOVE:
                float left = dp(FROM_DP);
                set(Math.round((e.getX() - left) * Light.MAX / (getWidth() - dp(12) - left)));
                return true;
            default:
                return true;
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
