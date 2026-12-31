package org.booxaosp.home;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.booxaosp.ui.Type;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Chooses the drawing of the lock screen from small copies of them. */
public class DrawingsActivity extends Activity {
    private static final int WIDE_DP = 190; // of a small copy, which has the shape of the screen
    private static final int SMALLER = 4;

    private final List<Choice> mChoices = new ArrayList<>();
    private Bitmap[] mSmall;
    private Bitmap mSky;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Drawings.Drawing[] all = Drawings.Drawing.values();
        mSmall = new Bitmap[all.length];
        IntStream.range(0, all.length).parallel().forEach(i -> mSmall[i] = Drawings.read(this, all[i], SMALLER));
        mSky = Art.sky(this, false);
        build();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        build();
    }

    private void build() {
        mChoices.clear();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(HomeActivity.SIDE_DP), dp(48), dp(HomeActivity.SIDE_DP), dp(32));
        TextView title = Type.display(new TextView(this), 56, 600);
        title.setText(R.string.lock_title);
        page.addView(title);
        TextView about = Type.body(new TextView(this), 22, 400);
        about.setText(R.string.lock_about);
        about.setPadding(0, dp(16), 0, dp(16));
        page.addView(about);
        add(Drawings.SKY, R.string.lock_sky, R.string.lock_sky_about, mSky);
        for (Drawings.Drawing d : Drawings.Drawing.values()) add(d.key, d.title, d.about, mSmall[d.ordinal()]);
        add(Drawings.TURN, R.string.lock_turn, R.string.lock_turn_about, mSmall[0], mSmall[1], mSmall[2], mSmall[3]);
        int across = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 6 : 5;
        LinearLayout row = null;
        for (int i = 0; i < mChoices.size(); i++) {
            if (i % across == 0) page.addView(row = new LinearLayout(this));
            row.addView(mChoices.get(i).box, new LinearLayout.LayoutParams(0, -2, 1));
        }
        for (int i = mChoices.size(); i % across != 0; i++) row.addView(new View(this), new LinearLayout.LayoutParams(0, 0, 1));
        ScrollView all = new ScrollView(this);
        all.setFitsSystemWindows(true);
        all.addView(page);
        setContentView(all);
    }

    private void add(String key, int title, int about, Bitmap... pictures) {
        mChoices.add(new Choice(key, title, about, pictures));
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** A small copy with its name. The chosen one has a thick frame. */
    private final class Choice {
        final LinearLayout box = new LinearLayout(DrawingsActivity.this);
        private final Small mCopy;
        private final String mKey;

        Choice(String key, int title, int about, Bitmap... pictures) {
            mKey = key;
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(Gravity.CENTER_HORIZONTAL);
            box.setPadding(0, dp(8), 0, dp(8));
            mCopy = new Small(pictures, Drawings.SKY.equals(key));
            box.addView(mCopy, new LinearLayout.LayoutParams(dp(WIDE_DP), dp(WIDE_DP * 4 / 3)));
            TextView name = Type.body(new TextView(DrawingsActivity.this), 21, 600);
            name.setText(title);
            name.setGravity(Gravity.CENTER);
            name.setPadding(0, dp(12), 0, dp(4));
            box.addView(name, new LinearLayout.LayoutParams(dp(WIDE_DP), -2));
            TextView what = Type.body(new TextView(DrawingsActivity.this), 15, 400);
            what.setText(about);
            what.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            what.setMinLines(2);
            box.addView(what, new LinearLayout.LayoutParams(dp(WIDE_DP), -2));
            box.setSelected(key.equals(Drawings.chosen(DrawingsActivity.this)));
            box.setOnClickListener(v -> {
                Drawings.choose(DrawingsActivity.this, mKey);
                for (Choice c : mChoices) {
                    c.box.setSelected(c == this);
                    c.mCopy.invalidate();
                }
            });
        }
    }

    private final class Small extends View {
        private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Bitmap[] mPictures; // one, or four in turn
        private final boolean mTop; // only the top of the page: the sky

        Small(Bitmap[] pictures, boolean top) {
            super(DrawingsActivity.this);
            mPictures = pictures;
            mTop = top;
            mPaint.setStyle(Paint.Style.STROKE);
        }

        @Override
        protected void onDraw(Canvas c) {
            int n = mPictures.length == 1 ? 1 : 2;
            int w = getWidth() / n;
            int h = getHeight() / n;
            for (int i = 0; i < n * n; i++) {
                Bitmap b = mPictures[i];
                if (b == null) continue;
                Rect at = new Rect(0, 0, w, mTop ? w * b.getHeight() / b.getWidth() : h);
                at.offset(i % n * w, i / n * h);
                c.drawBitmap(b, null, at, mPaint);
            }
            boolean chosen = isSelected(); // the box passes it on
            int thick = dp(chosen ? 8 : 1);
            if (chosen) { // white between the frame and the drawing, or a dark one would hide it
                mPaint.setColor(Color.WHITE);
                mPaint.setStrokeWidth(2 * dp(14));
                c.drawRect(0, 0, getWidth(), getHeight(), mPaint);
            }
            mPaint.setColor(Color.BLACK);
            mPaint.setStrokeWidth(thick);
            c.drawRect(thick / 2f, thick / 2f, getWidth() - thick / 2f, getHeight() - thick / 2f, mPaint);
        }
    }
}
