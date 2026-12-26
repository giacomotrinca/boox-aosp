package org.booxaosp.home;

import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.IntConsumer;

/** One discreet line: level on the left, warmth on the right. */
final class LightPanel extends LinearLayout {
    LightPanel(Context c) {
        super(c);
        setGravity(Gravity.CENTER_VERTICAL);
        add(c.getString(R.string.light), Light.level(c), 0, v -> Light.setLevel(c, v));
        add(c.getString(R.string.warmth), Light.warmth(c), 48, v -> Light.setWarmth(c, v));
    }

    private void add(String name, int value, int left, IntConsumer listener) {
        TextView t = Type.body(new TextView(getContext()), 22, 500);
        t.setText(name);
        t.setPadding(dp(left), 0, dp(16), 0);
        addView(t);
        addView(new StepBar(getContext(), value, listener), new LayoutParams(0, dp(48), 1));
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
