package org.booxaosp.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** How much of a book has been read: a small ruler with its notch, as in the library. Nothing, if less than 0. */
final class Read extends View {
    private final Paint mInk = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mRead;

    Read(Context c, float read) {
        super(c);
        mRead = read;
        mInk.setColor(Color.BLACK);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (mRead < 0) return;
        float dp = getResources().getDisplayMetrics().density;
        float line = 1.5f * dp;
        float y = 12 * dp;
        float w = getWidth();
        mInk.setStrokeWidth(line);
        c.drawLine(0, y, w, y, mInk);
        c.drawLine(line / 2, y, line / 2, y - 7 * dp, mInk);
        c.drawLine(w - line / 2, y, w - line / 2, y - 7 * dp, mInk);
        float x = 7 * dp + (w - 14 * dp) * Math.min(1, mRead);
        Path notch = new Path();
        notch.moveTo(x, y);
        notch.lineTo(x - 7 * dp, y + 11 * dp);
        notch.lineTo(x + 7 * dp, y + 11 * dp);
        notch.close();
        c.drawPath(notch, mInk);
    }
}
