package org.booxaosp.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.widget.TextView;

import org.booxaosp.ui.Type;

/** The spine of a book: lying in a pile, or standing on a shelf. The black part is what has been read. */
final class Spine extends View {
    private final String mTitle;
    private final String mNote;
    private final float mRead;
    private final float mLong; // of the room there is, 0..1
    private final boolean mStands;
    private final TextPaint mBig;
    private final TextPaint mSmall;
    private final Paint mInk = new Paint();
    private final float mDensity;

    Spine(Context c, String title, String note, float read, float length, boolean stands) {
        super(c);
        mTitle = title;
        mNote = note;
        mRead = read;
        mLong = length;
        mStands = stands;
        mDensity = getResources().getDisplayMetrics().density;
        mBig = Type.display(new TextView(c), 40, 700).getPaint();
        mSmall = Type.body(new TextView(c), 19, 500).getPaint();
        setContentDescription(title);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        if (mStands) { // the same drawing, turned: it reads from the bottom up
            c.translate(0, h);
            c.rotate(-90);
            float t = w;
            w = h;
            h = t;
        }
        w = Math.round(w * mLong);
        float edge = Math.max(2, Math.round(2 * mDensity));
        float read = mRead >= 0.995f ? w : Math.round(w * mRead);
        mInk.setColor(Color.WHITE);
        c.drawRect(0, 0, w, h, mInk);
        mInk.setColor(Color.BLACK);
        c.drawRect(0, 0, read, h, mInk);
        c.drawRect(0, 0, w, edge, mInk);
        c.drawRect(0, h - edge, w, h, mInk);
        c.drawRect(0, 0, edge, h, mInk);
        c.drawRect(w - edge, 0, w, h, mInk);
        // White on the black part and black on the white one, even within a letter
        for (int part = 0; part < 2; part++) {
            c.save();
            c.clipRect(part == 0 ? 0 : read, 0, part == 0 ? read : w, h);
            int ink = part == 0 ? Color.WHITE : Color.BLACK;
            float side = 20 * mDensity;
            mSmall.setColor(ink);
            float note = mNote.isEmpty() ? 0 : mSmall.measureText(mNote);
            c.drawText(mNote, w - side - note, h / 2 - (mSmall.ascent() + mSmall.descent()) / 2, mSmall);
            mBig.setColor(ink);
            mBig.setTextSize(Math.min(h * 0.62f, 52 * mDensity));
            float cap = mBig.getTextSize() * 0.70f;
            CharSequence title = TextUtils.ellipsize(mTitle, mBig, w - 2 * side - note - (note > 0 ? side : 0), TextUtils.TruncateAt.END);
            c.drawText(title, 0, title.length(), side, (h + cap) / 2, mBig);
            c.restore();
        }
        if (isSelected()) {
            float in = 7 * mDensity;
            mInk.setStyle(Paint.Style.STROKE);
            mInk.setStrokeWidth(6 * mDensity);
            mInk.setColor(Color.WHITE);
            c.drawRect(in, in, w - in, h - in, mInk);
            mInk.setStrokeWidth(3 * mDensity);
            mInk.setColor(Color.BLACK);
            mInk.setPathEffect(new DashPathEffect(new float[] {11 * mDensity, 7 * mDensity}, 0));
            c.drawRect(in, in, w - in, h - in, mInk);
            mInk.setPathEffect(null);
            mInk.setStyle(Paint.Style.FILL);
        }
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }
}
