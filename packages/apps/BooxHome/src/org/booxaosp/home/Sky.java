package org.booxaosp.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.text.TextUtils;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.booxaosp.ui.Type;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * The sky of spins with the time and the date in the corner that it leaves white. The same on the lock screen and on the
 * home page, to the dot: unlocking, the panel draws only what is added below.
 */
final class Sky extends FrameLayout {
    private final TextView mClock;
    private final TextView mDate;
    private final Bitmap mPicture;
    private View mPaper; // white, under the words, where the drawing takes the whole page

    Sky(Context c, boolean wide) {
        this(c, Art.sky(c, wide), new Matrix());
    }

    /** A drawing of the whole page instead of the sky, for a screen turned this way (Surface.ROTATION_*). */
    static Sky page(Context c, Bitmap drawing, int rotation) {
        Matrix m = new Matrix(); // it stays as it is on the panel, whichever way the tablet is held
        m.setRotate(-90 * rotation);
        RectF r = new RectF(0, 0, drawing.getWidth(), drawing.getHeight());
        m.mapRect(r);
        m.postTranslate(-r.left, -r.top);
        Sky s = new Sky(c, drawing, m);
        GradientDrawable paper = new GradientDrawable();
        paper.setColor(Color.WHITE);
        paper.setStroke(Math.round(1.5f * c.getResources().getDisplayMetrics().density), Color.BLACK);
        s.mPaper = new View(c);
        s.mPaper.setBackground(paper);
        s.addView(s.mPaper, 1, new LayoutParams(0, 0));
        s.mDate.addOnLayoutChangeListener((v, l, t, right, b, ol, ot, or, ob) -> s.paper());
        s.mClock.addOnLayoutChangeListener((v, l, t, right, b, ol, ot, or, ob) -> s.paper());
        return s;
    }

    private void paper() {
        LayoutParams p = (LayoutParams) mPaper.getLayoutParams();
        int left = dp(HomeActivity.SIDE_DP - 32);
        int width = Math.max(mClock.getRight(), mDate.getRight()) + dp(32) - left;
        int top = dp(88);
        int height = mDate.getBottom() + dp(28) - top;
        if (p.width == width && p.height == height) return;
        p.leftMargin = left;
        p.topMargin = top;
        p.width = width;
        p.height = height;
        post(mPaper::requestLayout);
    }

    private Sky(Context c, Bitmap picture, Matrix turned) {
        super(c);
        ImageView sky = new ImageView(c);
        sky.setScaleType(ImageView.ScaleType.MATRIX); // dot for dot, from the top left corner
        sky.setImageMatrix(turned);
        sky.setImageBitmap(mPicture = picture);
        addView(sky, new LayoutParams(-1, -1));
        mClock = Type.display(new TextView(c), 300, 600);
        mClock.setFontFeatureSettings("tnum");
        LayoutParams at = new LayoutParams(-2, -2);
        at.leftMargin = dp(56);
        at.topMargin = dp(72);
        addView(mClock, at);
        mDate = Type.body(new TextView(c), 26, 400);
        LayoutParams under = new LayoutParams(-2, -2);
        under.leftMargin = dp(HomeActivity.SIDE_DP);
        under.topMargin = dp(312);
        addView(mDate, under);
    }

    /** False if meanwhile there is a newer picture. */
    boolean current(boolean wide) {
        if (mPaper != null || Drawings.shown() != null) return mPicture == Drawings.shown();
        return mPicture == Art.sky(getContext(), wide);
    }

    /** Asleep, no time: it would stand still, and wrong, on the unpowered panel. */
    void showTime(boolean shown) {
        mClock.setVisibility(shown ? View.VISIBLE : View.INVISIBLE);
        mDate.setVisibility(shown ? View.VISIBLE : View.INVISIBLE);
        if (mPaper != null) mPaper.setVisibility(shown ? View.VISIBLE : View.INVISIBLE);
    }

    void time(Date now) {
        set(mClock, new SimpleDateFormat("H:mm", Locale.getDefault()).format(now));
        BatteryManager b = getContext().getSystemService(BatteryManager.class);
        String charge = b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) + "%";
        set(mDate, Type.date(now) + "  \u00b7  " + (b.isCharging() ? getContext().getString(R.string.charging, charge) : charge));
    }

    /** What already says so is not drawn again. */
    private static void set(TextView v, String s) {
        if (!TextUtils.equals(v.getText(), s)) v.setText(s);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
