package org.booxaosp.voice;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import java.util.function.IntConsumer;

/** The voice as a row of bars, with the moments that were marked. */
final class Wave extends View {
    private static final int STEP_DP = 7;
    private final Paint mPaint = new Paint();
    private final float mDensity;
    private Take mTake;
    private boolean mLive;
    private int mAt = -1; // milliseconds: what is being heard
    private IntConsumer mSeek;

    Wave(Context c) {
        super(c);
        mDensity = getResources().getDisplayMetrics().density;
    }

    /** While recording, a bar a second from left to right and over again: nothing else changes, nothing blinks. */
    void show(Take t, boolean live) {
        mTake = t;
        mLive = live;
        invalidate();
    }

    void at(int ms) {
        if (ms == mAt) return;
        mAt = ms;
        invalidate();
    }

    void onSeek(IntConsumer seek) {
        mSeek = seek;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (mSeek == null || mLive || mTake == null) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            mSeek.accept((int) (Math.max(0, Math.min(1, e.getX() / getWidth())) * mTake.length));
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        if (mTake == null) return;
        float step = STEP_DP * mDensity;
        int bars = (int) (getWidth() / step);
        CharSequence levels;
        int[] marks;
        synchronized (mTake) {
            levels = mTake.levels.toString();
            marks = mTake.marks.stream().mapToInt(i -> i).toArray();
        }
        int n = levels.length();
        float mid = getHeight() / 2f;
        if (mLive) {
            int turn = n == 0 ? 0 : (n - 1) / bars;
            for (int i = 0; i < bars; i++) {
                int s = turn * bars + i;
                if (s >= n) {
                    if (s < n + 6) continue; // a gap before what remains of the last turn
                    s -= bars;
                    if (s < 0) break;
                }
                bar(c, i, step, mid, levels.charAt(s) - '0', true);
                for (int m : marks) if (m / 1000 == s) flag(c, i * step);
            }
            return;
        }
        float played = mAt < 0 || mTake.length == 0 ? -1 : mAt / (float) mTake.length * bars;
        for (int i = 0; i < bars; i++) {
            int from = i * n / bars;
            int to = Math.max(from + 1, (i + 1) * n / bars);
            int max = 0;
            for (int s = from; s < to && s < n; s++) max = Math.max(max, levels.charAt(s) - '0');
            bar(c, i, step, mid, max, played < 0 || i <= played);
        }
        for (int m : marks) flag(c, m / (float) Math.max(1, mTake.length) * getWidth());
    }

    private void bar(Canvas c, int i, float step, float mid, int level, boolean black) {
        float half = Math.max(1.2f * mDensity, level / 9f * (mid - 2 * mDensity));
        mPaint.setColor(black ? Color.BLACK : 0xffaaaaaa);
        c.drawRect(Math.round(i * step), mid - half, Math.round(i * step + 3 * mDensity), mid + half, mPaint);
    }

    private void flag(Canvas c, float x) {
        mPaint.setColor(Color.BLACK);
        c.drawRect(x, 0, x + 2 * mDensity, getHeight(), mPaint);
        c.drawRect(x, 0, x + 14 * mDensity, 12 * mDensity, mPaint);
    }
}
