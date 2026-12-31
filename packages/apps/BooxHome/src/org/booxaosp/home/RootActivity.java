package org.booxaosp.home;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.booxaosp.ui.Type;

/** "Give this app full control?". Without an answer the app gets no root, and may ask again. */
public class RootActivity extends Activity {
    private static final long TIME = 29_000; // booxsud stops waiting after 30 seconds
    private static final long READING = 1000; // a touch meant for what was there before is not an answer
    private int mRequest;
    private long mAsked;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setHideOverlayWindows(true); // nobody writes something else over the question
        mRequest = getIntent().getIntExtra("request", -1);
        String pkg = getIntent().getStringExtra("package");
        CharSequence name = pkg;
        try {
            PackageManager pm = getPackageManager();
            name = pm.getApplicationInfo(pkg, 0).loadLabel(pm);
        } catch (PackageManager.NameNotFoundException e) {
            finish();
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(32), dp(32), dp(32), dp(16));
        TextView question = Type.display(new TextView(this), 40, 700);
        question.setText(getString(R.string.root_question, name));
        box.addView(question);
        TextView detail = Type.body(new TextView(this), 20, 400);
        detail.setText(pkg + "\n\n" + getString(R.string.root_detail));
        detail.setPadding(0, dp(16), 0, dp(24));
        detail.setLineSpacing(dp(4), 1);
        box.addView(detail);
        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.END);
        button(buttons, R.string.root_deny, false);
        button(buttons, R.string.root_allow, true);
        box.addView(buttons);
        GradientDrawable paper = new GradientDrawable();
        paper.setColor(Color.WHITE);
        paper.setStroke(Math.round(1.5f * getResources().getDisplayMetrics().density), Color.BLACK);
        getWindow().setBackgroundDrawable(paper);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        setContentView(box);
        setFinishOnTouchOutside(false);
        mAsked = SystemClock.uptimeMillis();
        box.postDelayed(this::finish, TIME); // no answer: asked again next time
    }

    private void button(LinearLayout row, int text, boolean allow) {
        TextView t = Type.body(new TextView(this), 24, 700);
        t.setText(text);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(28), dp(16), dp(28), dp(16));
        t.setMinHeight(dp(64));
        t.setOnTouchListener((v, e) -> SystemClock.uptimeMillis() - mAsked < READING
                || (e.getFlags() & (MotionEvent.FLAG_WINDOW_IS_OBSCURED | MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED)) != 0);
        t.setOnClickListener((View v) -> answer(allow));
        row.addView(t);
    }

    private void answer(boolean allow) {
        Root.answer(mRequest, allow);
        finish();
    }

    @Override
    public void onBackPressed() {
        answer(false);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
