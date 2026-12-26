package org.booxaosp.home;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;

/** Light panel over any app, opened from quick settings. */
public class LightActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LightPanel p = new LightPanel(this, false);
        int pad = Math.round(28 * getResources().getDisplayMetrics().density);
        p.setPadding(pad, pad, pad, pad);
        setContentView(p);
        getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
        getWindow().setGravity(Gravity.TOP);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        setFinishOnTouchOutside(true);
    }

    /** The button in the status bar opens the panel and closes it. */
    @Override
    protected void onNewIntent(Intent intent) {
        finish();
    }
}
