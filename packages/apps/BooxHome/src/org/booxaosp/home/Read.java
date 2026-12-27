package org.booxaosp.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/** How much of a book has been read: a thin line for all of it, a thick one for what is done. */
final class Read extends View {
    private final Paint mInk = new Paint();
    private final float mRead;
    private final float mHigh;

    Read(Context c, float read, int highDp) {
        super(c);
        mRead = read;
        mHigh = highDp * getResources().getDisplayMetrics().density;
        mInk.setColor(Color.BLACK);
    }

    @Override
    protected void onDraw(Canvas c) {
        float y = getHeight() / 2f;
        c.drawRect(0, y - 1, getWidth(), y + 1, mInk);
        if (mRead > 0) c.drawRect(0, y - mHigh / 2, Math.max(mHigh, getWidth() * mRead), y + mHigh / 2, mInk);
    }
}
