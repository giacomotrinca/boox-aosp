package org.booxaosp.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * The Gasometer of Ostiense, Rome, in two colours. The sun crosses the lattice from the local
 * sunrise to sunset; at night the print is inverted and the moon goes by, in its actual phase.
 */
final class SkyView extends View {
    private boolean mPines = true;
    static final int GROUND_DP = 84;
    private static final double LAT = 41.87;
    private static final double LON = 12.47;
    private static final double SYNODIC_DAYS = 29.530588853;
    private static final long NEW_MOON = 947182440000L; // 6 January 2000, 18:14 UTC

    private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mD;
    private long mNow;
    private boolean mNight;
    private float mTravel; // 0 = rising, 1 = setting

    SkyView(Context c, long now) {
        super(c);
        mD = getResources().getDisplayMetrics().density;
        mLine.setStyle(Paint.Style.STROKE);
        setTime(now);
    }

    boolean night() {
        return mNight;
    }

    /** @return true if the picture changed: it is redrawn only every twentieth of the way. */
    boolean setTime(long now) {
        double[] sun = sunHours(now);
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        double h = c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60.0;
        boolean night = h < sun[0] || h >= sun[1];
        double length = night ? 24 - (sun[1] - sun[0]) : sun[1] - sun[0];
        double t = night ? (h + 24 - sun[1]) % 24 / length : (h - sun[0]) / length;
        float travel = Math.round(t * 20) / 20f;
        boolean changed = night != mNight || travel != mTravel || mNow == 0;
        mNow = now;
        mNight = night;
        mTravel = travel;
        if (changed) invalidate();
        return changed;
    }

    /** Sunrise and sunset in local hours. */
    private static double[] sunHours(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        double g = 2 * Math.PI / 365 * (c.get(Calendar.DAY_OF_YEAR) - 1);
        double eq = 229.18 * (0.000075 + 0.001868 * Math.cos(g) - 0.032077 * Math.sin(g)
                - 0.014615 * Math.cos(2 * g) - 0.040849 * Math.sin(2 * g));
        double dec = 0.006918 - 0.399912 * Math.cos(g) + 0.070257 * Math.sin(g)
                - 0.006758 * Math.cos(2 * g) + 0.000907 * Math.sin(2 * g);
        double lat = Math.toRadians(LAT);
        double half = Math.toDegrees(Math.acos(Math.cos(Math.toRadians(90.833))
                / (Math.cos(lat) * Math.cos(dec)) - Math.tan(lat) * Math.tan(dec))) / 15;
        double noon = 12 - LON / 15 - eq / 60 + TimeZone.getDefault().getOffset(now) / 3600000.0;
        return new double[] {noon - half, noon + half};
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int ink = mNight ? Color.WHITE : Color.BLACK;
        int paper = mNight ? Color.BLACK : Color.WHITE;
        float w = getWidth();
        float ground = getHeight() - GROUND_DP * mD;
        canvas.drawColor(paper);

        // Air: engraved lines, dense at the horizon and then ever sparser
        mLine.setColor(ink);
        mLine.setStrokeWidth(mD);
        float gap = 4 * mD;
        for (float y = ground; y > ground * 0.60f; y -= gap, gap *= 1.13f) canvas.drawLine(0, y, w, y, mLine);

        boolean tall = getHeight() > w; // a column in landscape: the time stands above
        float cx = w * (tall ? 0.67f : 0.70f);
        float size = ground - (tall ? 400 : 92) * mD;
        float scale = size / 87;
        float r = 74 * mD;
        float sx = cx + (mTravel - 0.5f) * 236 * mD;
        float sy = ground - r * 0.55f - (float) Math.sin(Math.PI * mTravel) * (size - 160 * mD);
        Path body = mNight ? moon(sx, sy, r) : new Path();
        if (!mNight) body.addCircle(sx, sy, r, Path.Direction.CW);

        Path clear = new Path(); // a thread of paper separates the disc from the lines
        clear.addCircle(sx, sy, r + 9 * mD, Path.Direction.CW);
        fill(canvas, clear, paper);
        fill(canvas, body, ink);
        gasometer(canvas, cx, ground, 31.5f, 89, scale, ink);
        if (!tall) gasometer(canvas, w * 0.965f, ground, 21, 40, scale, ink);
        canvas.save();
        canvas.clipPath(body);
        gasometer(canvas, cx, ground, 31.5f, 89, scale, paper);
        if (!tall) gasometer(canvas, w * 0.965f, ground, 21, 40, scale, paper);
        canvas.restore();

        if (mPines) {
            pine(canvas, w * (tall ? 0.11f : 0.085f), ground, (tall ? 214 : 190) * mD, ink);
            pine(canvas, w * (tall ? 0.275f : 0.215f), ground, 150 * mD, ink);
            if (!tall) pine(canvas, w * 0.40f, ground, 214 * mD, ink);
        }
        mFill.setColor(ink);
        canvas.drawRect(0, ground, w, getHeight(), mFill);
    }

    private void fill(Canvas canvas, Path p, int color) {
        mFill.setColor(color);
        canvas.drawPath(p, mFill);
    }

    private Path moon(float x, float y, float r) {
        double phase = (mNow - NEW_MOON) / 86400000.0 / SYNODIC_DAYS;
        phase -= Math.floor(phase); // 0 new, 0.5 full
        boolean waxing = phase < 0.5;
        float k = (float) Math.cos(2 * Math.PI * phase); // terminator: 1 new, -1 full
        // Never quite invisible: a new moon keeps a thin crescent
        k = Math.min(k, 0.94f);
        Path p = new Path();
        int steps = 60;
        for (int i = 0; i <= steps; i++) {
            double a = -Math.PI / 2 + Math.PI * i / steps;
            float px = (float) Math.cos(a) * r * (waxing ? 1 : -1);
            if (i == 0) p.moveTo(x + px, y + (float) Math.sin(a) * r);
            else p.lineTo(x + px, y + (float) Math.sin(a) * r);
        }
        for (int i = steps; i >= 0; i--) {
            double a = -Math.PI / 2 + Math.PI * i / steps;
            p.lineTo(x + (float) Math.cos(a) * r * k * (waxing ? 1 : -1), y + (float) Math.sin(a) * r);
        }
        p.close();
        return p;
    }

    /** Cylindrical lattice in true perspective, seen from the ground. Sizes in metres. */
    private void gasometer(Canvas c, float cx, float ground, float radius, float height, float scale, int color) {
        final int columns = 24;
        final int tiers = Math.max(3, Math.round(height / 11));
        final float distance = 230;
        final float focal = scale * (distance - 31.5f);
        final float width = 0.030f; // half the angular width of an upright
        mLine.setColor(color);
        for (int pass = 0; pass < 2; pass++) { // first the far side, then the near one
            boolean near = pass == 1;
            float heavy = (near ? 2.6f : 1f) * mD;
            float light = (near ? 1.2f : 0.6f) * mD;
            for (int i = 0; i < columns; i++) {
                double a = 2 * Math.PI * (i + 0.5) / columns;
                double b = 2 * Math.PI * (i + 1.5) / columns;
                if ((Math.sin((a + b) / 2) < 0) != near) continue;
                for (int t = 0; t < tiers; t++) {
                    float lo = height * t / tiers;
                    float hi = height * (t + 1) / tiers;
                    float mid = (lo + hi) / 2;
                    segment(c, cx, ground, focal, distance, radius, a, hi, b, hi, heavy);
                    segment(c, cx, ground, focal, distance, radius, a, lo, b, hi, light);
                    segment(c, cx, ground, focal, distance, radius, a, hi, b, lo, light);
                    segment(c, cx, ground, focal, distance, radius, a - width, lo, a - width, hi, heavy);
                    segment(c, cx, ground, focal, distance, radius, a + width, lo, a + width, hi, heavy);
                    if (near) {
                        segment(c, cx, ground, focal, distance, radius, a - width, lo, a + width, mid, light);
                        segment(c, cx, ground, focal, distance, radius, a + width, mid, a - width, hi, light);
                    }
                }
            }
        }
    }

    private void segment(Canvas c, float cx, float ground, float focal, float distance, float radius,
            double a, float ha, double b, float hb, float stroke) {
        mLine.setStrokeWidth(stroke);
        float za = distance + radius * (float) Math.sin(a);
        float zb = distance + radius * (float) Math.sin(b);
        c.drawLine(cx + focal * radius * (float) Math.cos(a) / za, ground - focal * (ha - 2) / za,
                cx + focal * radius * (float) Math.cos(b) / zb, ground - focal * (hb - 2) / zb, mLine);
    }

    void setPines(boolean pines) {
        mPines = pines;
    }

    /** Umbrella pine: a trunk that opens up, a flat crown. */
    private void pine(Canvas c, float x, float ground, float h, int color) {
        mFill.setColor(color);
        float top = ground - h;
        float half = h * 0.46f;
        Path p = new Path();
        p.moveTo(x - h * 0.022f, ground);
        p.quadTo(x + h * 0.02f, ground - h * 0.35f, x - h * 0.012f, ground - h * 0.60f);
        p.lineTo(x - half * 0.62f, top + h * 0.20f);
        p.lineTo(x - half * 0.50f, top + h * 0.19f);
        p.lineTo(x + h * 0.004f, ground - h * 0.66f);
        p.lineTo(x + half * 0.46f, top + h * 0.18f);
        p.lineTo(x + half * 0.60f, top + h * 0.20f);
        p.lineTo(x + h * 0.030f, ground - h * 0.57f);
        p.quadTo(x + h * 0.05f, ground - h * 0.30f, x + h * 0.030f, ground);
        p.close();
        c.drawPath(p, mFill);
        float[][] crown = {{-0.62f, 0.15f, 0.40f, 0.075f}, {-0.22f, 0.085f, 0.46f, 0.095f},
                {0.26f, 0.075f, 0.44f, 0.085f}, {0.66f, 0.145f, 0.36f, 0.070f}, {0, 0.16f, 0.72f, 0.055f}};
        for (float[] o : crown) {
            c.drawOval(new RectF(x + (o[0] - o[2]) * half, top + (o[1] - o[3]) * h,
                    x + (o[0] + o[2]) * half, top + (o[1] + o[3]) * h), mFill);
        }
    }
}
