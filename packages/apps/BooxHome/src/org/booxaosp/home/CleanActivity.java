package org.booxaosp.home;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;

/** All black, then all white: every pixel of the panel moves and the ghosting goes away. */
public class CleanActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        View page = new View(this);
        page.setBackgroundColor(Color.BLACK);
        page.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        setContentView(page);
        page.postDelayed(() -> page.setBackgroundColor(Color.WHITE), 500);
        page.postDelayed(this::finish, 1000);
    }
}
