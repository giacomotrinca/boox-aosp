package org.booxaosp.home;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.booxaosp.ui.Type;

/** The black bar at the bottom of the home screen: light, warmth and a few commands. */
final class Dock extends LinearLayout {
    static final int HIGH_DP = 108;
    private final int mCell;

    Dock(Context c, boolean wide) {
        super(c);
        setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.BLACK);
        g.setCornerRadius(dp(HIGH_DP) / 2f);
        setBackground(g);
        setPadding(dp(24), 0, dp(wide ? 20 : 28), 0);
        mCell = dp(wide ? 78 : 104);
        LayoutParams p = new LayoutParams(0, -2, 1);
        p.rightMargin = dp(wide ? 8 : 20);
        addView(new LightPanel(c, true), p);
    }

    void add(int icon, int name, View.OnClickListener l) {
        LinearLayout v = new LinearLayout(getContext());
        v.setOrientation(VERTICAL);
        v.setGravity(Gravity.CENTER);
        ImageView i = new ImageView(getContext());
        i.setImageResource(icon);
        v.addView(i, new LayoutParams(dp(40), dp(40)));
        TextView t = Type.display(new TextView(getContext()), 21, 600);
        t.setText(name);
        t.setTextColor(Color.WHITE);
        t.setSingleLine();
        t.setPadding(0, dp(7), 0, 0);
        v.addView(t, new LayoutParams(-2, -2));
        v.setOnClickListener(l);
        addView(v, new LayoutParams(mCell, -1));
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
