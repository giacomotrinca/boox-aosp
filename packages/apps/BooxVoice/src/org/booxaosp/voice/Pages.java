package org.booxaosp.voice;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.text.Layout;
import android.text.SpannableString;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.BackgroundColorSpan;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

import org.booxaosp.ui.Type;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The words in pages, never scrolled: when one is full, the next one begins on a clean sheet. */
final class Pages extends View {
    private static final int MARGIN_DP = 118; // where the times are
    private static final int GAP_DP = 30;

    interface Reader {
        void turned();
        void touched(Take.Para p);
        void held(Take.Para p, int y);
    }

    /** Some lines of a paragraph, somewhere in a page. */
    private static final class Strip {
        int page, para, first, last, y, high;
    }

    private final TextPaint mText;
    private final TextPaint mTime;
    private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mDensity;
    private final Reader mReader;
    private final GestureDetector mGestures;
    private final List<Strip> mStrips = new ArrayList<>();
    private Map<String, StaticLayout> mLayouts = new HashMap<>();
    private List<Take.Para> mParas = new ArrayList<>();
    private String mQuery = "";
    private boolean mBusy;
    private boolean mFollow;
    private int mPage;
    private int mCount = 1;
    private int mAt = -1;
    private Take.Para mHeld;

    Pages(Context c, Reader reader) {
        super(c);
        mReader = reader;
        mDensity = getResources().getDisplayMetrics().density;
        TextView model = Type.body(new TextView(c), 27, 450);
        mText = new TextPaint(model.getPaint());
        mText.setColor(Color.BLACK);
        TextView time = Type.display(new TextView(c), 27, 600);
        time.setFontFeatureSettings("tnum");
        mTime = new TextPaint(time.getPaint());
        mGestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                Take.Para p = at(e.getY());
                if (p != null) mReader.touched(p);
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                Take.Para p = at(e.getY());
                if (p != null) mReader.held(p, (int) e.getY());
            }

            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                float dx = b.getX() - a.getX(), dy = b.getY() - a.getY();
                if (Math.max(Math.abs(dx), Math.abs(dy)) < 40 * mDensity) return false;
                go(mPage + ((Math.abs(dx) > Math.abs(dy) ? dx : dy) < 0 ? 1 : -1));
                return true;
            }
        });
    }

    /** @param busy something was said and is not here yet.
     *  @param follow one is speaking: the last page is the one to see. */
    void show(List<Take.Para> paras, boolean busy, boolean follow) {
        boolean end = mPage >= mCount - 1;
        mParas = paras;
        mBusy = busy;
        mFollow = follow;
        divide();
        // Who was reading back is left where they are
        if (follow && end) mPage = mCount - 1;
        mPage = Math.min(mPage, mCount - 1);
        invalidate();
    }

    void toEnd() {
        go(mCount - 1);
    }

    void go(int page) {
        page = Math.max(0, Math.min(page, mCount - 1));
        if (page == mPage) return;
        mPage = page;
        invalidate();
        mReader.turned();
    }

    int page() {
        return mPage;
    }

    int count() {
        return mCount;
    }

    /** Shows what is being heard, and turns the page to follow it. */
    void at(int ms) {
        int now = -1;
        for (int i = 0; ms >= 0 && i < mParas.size(); i++) if (mParas.get(i).from <= ms) now = i;
        if (now == mAt) return;
        mAt = now;
        invalidate();
        if (now >= 0) for (Strip s : mStrips) if (s.para == now) {
            go(s.page);
            break;
        }
    }

    void find(String query) {
        mQuery = query.toLowerCase(Locale.getDefault());
        mLayouts.clear();
        divide();
        if (!mQuery.isEmpty()) for (Strip s : mStrips) {
            StaticLayout l = layout(mParas.get(s.para).text);
            String part = l.getText().subSequence(l.getLineStart(s.first), l.getLineEnd(s.last)).toString();
            if (!part.toLowerCase(Locale.getDefault()).contains(mQuery)) continue;
            mPage = s.page;
            break;
        }
        invalidate();
    }

    void hold(Take.Para p) {
        mHeld = p;
        invalidate();
    }

    private Take.Para at(float y) {
        for (Strip s : mStrips) if (s.page == mPage && y >= s.y && y < s.y + s.high) return mParas.get(s.para);
        return null;
    }

    private StaticLayout layout(String text) {
        StaticLayout l = mLayouts.get(text);
        if (l != null) return l;
        CharSequence s = text;
        if (!mQuery.isEmpty()) {
            SpannableString marked = new SpannableString(text);
            String low = text.toLowerCase(Locale.getDefault());
            if (low.length() == text.length()) for (int i = low.indexOf(mQuery); i >= 0; i = low.indexOf(mQuery, i + mQuery.length())) {
                marked.setSpan(new BackgroundColorSpan(0xffc0c0c0), i, i + mQuery.length(), 0);
            }
            s = marked;
        }
        l = StaticLayout.Builder.obtain(s, 0, s.length(), mText, Math.max(1, getWidth() - dp(MARGIN_DP)))
                .setLineSpacing(0, 1.28f).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NORMAL).build();
        mLayouts.put(text, l);
        return l;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        if (w != ow) mLayouts.clear();
        boolean end = mPage >= mCount - 1;
        divide();
        mPage = mFollow && end ? mCount - 1 : Math.min(mPage, mCount - 1);
        post(mReader::turned);
    }

    private void divide() {
        mStrips.clear();
        if (getHeight() == 0) return;
        Map<String, StaticLayout> used = new HashMap<>();
        int y = 0, page = 0;
        for (int i = 0; i < mParas.size(); i++) {
            String text = mParas.get(i).text;
            StaticLayout l = layout(text);
            used.put(text, l);
            int first = 0;
            while (first < l.getLineCount()) {
                int last = first;
                if (y + l.getLineBottom(first) - l.getLineTop(first) > getHeight()) {
                    page++;
                    y = 0;
                }
                while (last + 1 < l.getLineCount() && y + l.getLineBottom(last + 1) - l.getLineTop(first) <= getHeight()) last++;
                Strip s = new Strip();
                s.page = page;
                s.para = i;
                s.first = first;
                s.last = last;
                s.y = y;
                s.high = l.getLineBottom(last) - l.getLineTop(first);
                mStrips.add(s);
                y += s.high;
                first = last + 1;
            }
            y += dp(GAP_DP);
        }
        mLayouts = used;
        mCount = page + 1;
    }

    @Override
    protected void onDraw(Canvas c) {
        int left = dp(MARGIN_DP);
        int end = 0;
        for (Strip s : mStrips) {
            if (s.page != mPage) continue;
            Take.Para p = mParas.get(s.para);
            StaticLayout l = layout(p.text);
            end = s.y + s.high + dp(GAP_DP);
            if (s.first == 0) {
                float base = s.y + l.getLineBaseline(0);
                String t = Take.clock(p.from);
                mTime.setColor(Color.BLACK);
                if (s.para == mAt) { // being heard
                    mLine.setStyle(Paint.Style.FILL);
                    mLine.setColor(Color.BLACK);
                    c.drawRect(0, base - dp(25), mTime.measureText(t) + dp(16), base + dp(8), mLine);
                    mTime.setColor(Color.WHITE);
                    c.drawText(t, dp(8), base, mTime);
                } else {
                    c.drawText(t, 0, base, mTime);
                }
            }
            if (p.marked) {
                mLine.setStyle(Paint.Style.FILL);
                mLine.setColor(Color.BLACK);
                c.drawRect(left - dp(18), s.y + dp(4), left - dp(13), s.y + s.high - dp(4), mLine);
            }
            c.save();
            c.clipRect(left, s.y, getWidth(), s.y + s.high);
            c.translate(left, s.y - l.getLineTop(s.first));
            l.draw(c);
            c.restore();
            if (p == mHeld) {
                mLine.setStyle(Paint.Style.STROKE);
                mLine.setStrokeWidth(dp(3));
                mLine.setPathEffect(new DashPathEffect(new float[] {dp(11), dp(7)}, 0));
                c.drawRect(left - dp(9), s.y + dp(1), getWidth() - dp(2), s.y + s.high - dp(1), mLine);
                mLine.setPathEffect(null);
            }
        }
        if (mBusy && mPage == mCount - 1 && end + dp(20) < getHeight()) c.drawText("…", left, end + dp(20), mText);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        return mGestures.onTouchEvent(e);
    }

    private int dp(int v) {
        return Math.round(v * mDensity);
    }
}
