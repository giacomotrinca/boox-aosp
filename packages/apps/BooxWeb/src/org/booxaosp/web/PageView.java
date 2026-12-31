package org.booxaosp.web;

import android.content.Context;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.webkit.WebView;

/** A web page that is turned: a tap at its left or right edge moves it by a screen, with one redraw. */
final class PageView extends WebView {
    private static final int EDGE_DP = 170;
    private static final int KEPT_DP = 56; // still seen after turning, not to lose the line
    private final int mSlop;
    private final Runnable mMoved;
    private float mX;
    private float mY;
    private boolean mEdge;

    PageView(Context c, Runnable moved) {
        super(c);
        mSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        mMoved = moved;
        setOverScrollMode(OVER_SCROLL_NEVER);
        setVerticalScrollBarEnabled(false);
        setHorizontalScrollBarEnabled(false);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        int edge = Math.min(Math.round(getWidth() * .14f), dp(EDGE_DP));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mX = e.getX();
                mY = e.getY();
                mEdge = mX < edge || mX > getWidth() - edge;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                mEdge = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(e.getX() - mX, e.getY() - mY) > mSlop) mEdge = false;
                break;
            case MotionEvent.ACTION_UP:
                if (!mEdge || e.getEventTime() - e.getDownTime() > ViewConfiguration.getLongPressTimeout()) break;
                int what = getHitTestResult().getType(); // links and fields at the edge are still themselves
                if (what != HitTestResult.UNKNOWN_TYPE && what != HitTestResult.IMAGE_TYPE) break;
                MotionEvent cancel = MotionEvent.obtain(e);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                turn(mX < edge ? -1 : 1);
                return true;
        }
        return super.dispatchTouchEvent(e);
    }

    void turn(int way) {
        int most = computeVerticalScrollRange() - getHeight();
        if (most > dp(8)) {
            scrollTo(getScrollX(), Math.max(0, Math.min(most, getScrollY() + way * step())));
            return;
        }
        // The page does not move: something inside it does
        evaluateJavascript("(function(d){for(var e=document.elementFromPoint(innerWidth/2,innerHeight/2);e;e=e.parentElement){"
                + "var o=getComputedStyle(e).overflowY;if((o=='auto'||o=='scroll')&&e.scrollHeight>e.clientHeight+8){"
                + "e.scrollBy({top:d*(e.clientHeight-56),behavior:'instant'});return}}})(" + way + ")", null);
    }

    private int step() {
        return Math.max(1, getHeight() - dp(KEPT_DP));
    }

    int page() {
        return 1 + (int) Math.ceil((getScrollY() - dp(8)) / (double) step());
    }

    int pages() {
        return 1 + (int) Math.ceil(Math.max(0, computeVerticalScrollRange() - getHeight() - dp(8)) / (double) step());
    }

    @Override
    protected void onScrollChanged(int l, int t, int oldl, int oldt) {
        super.onScrollChanged(l, t, oldl, oldt);
        if (mMoved != null) mMoved.run();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
