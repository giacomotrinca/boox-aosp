package org.booxaosp.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/**
 * What is chosen, as the background of its line: a black triangle at the left edge that points at it. A line filled with
 * black would leave its ghost on the panel when another one is chosen.
 */
public final class Notch extends Drawable {
    private final Paint mInk = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mDp;

    public Notch(Context c) {
        mDp = c.getResources().getDisplayMetrics().density;
        mInk.setColor(Color.BLACK);
    }

    @Override
    public void draw(Canvas c) {
        draw(c, getBounds().left, getBounds().exactCenterY());
    }

    /** The same, wherever it is needed. */
    public void draw(Canvas c, float left, float middle) {
        Path p = new Path();
        p.moveTo(left, middle - 12 * mDp);
        p.lineTo(left + 14 * mDp, middle);
        p.lineTo(left, middle + 12 * mDp);
        p.close();
        c.drawPath(p, mInk);
    }

    @Override
    public void setAlpha(int alpha) {}

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
