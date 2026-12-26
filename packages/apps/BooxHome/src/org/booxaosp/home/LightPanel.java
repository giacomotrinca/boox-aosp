package org.booxaosp.home;

import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;

/** Two capsules side by side: level on the left, warmth on the right. */
final class LightPanel extends LinearLayout {
    LightPanel(Context c, boolean dark) {
        super(c);
        setGravity(Gravity.CENTER_VERTICAL);
        int high = Math.round(60 * getResources().getDisplayMetrics().density);
        addView(new StepBar(c, R.drawable.ic_sun, c.getString(R.string.light), dark, Light.level(c),
                v -> Light.setLevel(c, v)), new LayoutParams(0, high, 1));
        LayoutParams p = new LayoutParams(0, high, 1);
        p.leftMargin = high / 4;
        addView(new StepBar(c, R.drawable.ic_flame, c.getString(R.string.warmth), dark, Light.warmth(c),
                v -> Light.setWarmth(c, v)), p);
    }
}
