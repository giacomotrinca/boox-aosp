package org.booxaosp.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

/** A list of entries in a rounded frame, the same as in Notes and in the reader. */
public final class Menu {
    public static final int WIDE_DP = 450;
    public final PopupWindow win;
    private final LinearLayout mBox;
    private final View mRoot;
    private final Context mContext;

    public Menu(View root) {
        mRoot = root;
        mContext = root.getContext();
        mBox = new LinearLayout(mContext);
        mBox.setOrientation(LinearLayout.VERTICAL);
        mBox.setPadding(0, dp(14), 0, dp(14));
        ScrollView all = new ScrollView(mContext);
        all.setVerticalScrollBarEnabled(false);
        all.setBackground(frame(mContext));
        all.setPadding(dp(2), dp(2), dp(2), dp(2));
        all.setClipToOutline(true);
        all.addView(mBox);
        win = new PopupWindow(all, dp(WIDE_DP), -2, true);
        win.setAnimationStyle(0);
    }

    /** The edge of all that opens above a page. */
    public static GradientDrawable frame(Context c) {
        float d = c.getResources().getDisplayMetrics().density;
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.WHITE);
        g.setStroke(Math.round(2.3f * d), Color.BLACK);
        g.setCornerRadius(28 * d);
        return g;
    }

    public Menu head(String s) {
        TextView t = Type.body(new TextView(mContext), 21, 500);
        t.setText(s);
        t.setPadding(dp(30), dp(10), dp(30), dp(6));
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        mBox.addView(t);
        return this;
    }

    public Menu line() {
        View v = new View(mContext);
        v.setBackgroundColor(Color.BLACK);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(1) + 1);
        p.setMargins(dp(30), dp(10), dp(30), dp(10));
        mBox.addView(v, p);
        return this;
    }

    public Menu add(String name, boolean on, Runnable go) {
        TextView t = Type.display(new TextView(mContext), 35, 700);
        t.setText(name);
        t.setPadding(dp(30), dp(15), dp(30), dp(15));
        if (on) {
            t.setTextColor(Color.WHITE);
            t.setBackgroundColor(Color.BLACK);
        }
        t.setOnClickListener(v -> {
            win.dismiss();
            mRoot.post(go);
        });
        mBox.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return this;
    }

    /** Its right side at x, as the button it comes from. */
    public void showLeftOf(int x, int y) {
        show(x - win.getWidth(), y);
    }

    /** As near as possible to this point, without leaving the screen. */
    public void show(int x, int y) {
        mBox.measure(View.MeasureSpec.makeMeasureSpec(win.getWidth() - 2 * dp(2), View.MeasureSpec.EXACTLY), 0);
        int room = mRoot.getHeight() - dp(60);
        int h = Math.min(room, mBox.getMeasuredHeight() + 2 * dp(2));
        win.setHeight(h);
        win.showAtLocation(mRoot, Gravity.LEFT | Gravity.TOP,
                Math.max(dp(8), Math.min(x, mRoot.getWidth() - win.getWidth() - dp(8))),
                Math.max(dp(48), Math.min(y, mRoot.getHeight() - h - dp(8))));
    }

    private int dp(int v) {
        return Math.round(v * mContext.getResources().getDisplayMetrics().density);
    }
}
