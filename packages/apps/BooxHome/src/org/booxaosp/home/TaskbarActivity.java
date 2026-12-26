package org.booxaosp.home;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.booxaosp.ui.Bar;

import java.util.ArrayList;
import java.util.List;

/**
 * Bar of the open apps, at the bottom: tap an icon to switch to the app, the x to close it. No
 * previews: only the lower strip of the screen is redrawn.
 */
public class TaskbarActivity extends Activity {
    private static final int MAX = 7;
    private LinearLayout mBar;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        mBar = new LinearLayout(this);
        mBar.setGravity(Gravity.CENTER_VERTICAL);
        mBar.setPadding(dp(20), dp(14), dp(20), dp(24));
        GradientDrawable top = new GradientDrawable();
        top.setColor(Color.WHITE);
        top.setStroke(dp(1), Color.BLACK);
        mBar.setBackground(top);
        setContentView(mBar);
        getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
        getWindow().setGravity(Gravity.BOTTOM);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        setFinishOnTouchOutside(true);
    }

    @Override
    protected void onStart() {
        super.onStart();
        fill();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        finish(); // the same gesture closes the bar
    }

    private List<ActivityManager.RecentTaskInfo> tasks() {
        List<ActivityManager.RecentTaskInfo> out = new ArrayList<>();
        ActivityManager am = getSystemService(ActivityManager.class);
        for (ActivityManager.RecentTaskInfo t
                : am.getRecentTasks(30, ActivityManager.RECENT_IGNORE_UNAVAILABLE)) {
            ComponentName c = component(t);
            if (c == null || c.getPackageName().equals(getPackageName())) continue;
            if (t.baseIntent.hasCategory(Intent.CATEGORY_HOME)) continue;
            out.add(t);
        }
        return out;
    }

    private static ComponentName component(ActivityManager.RecentTaskInfo t) {
        return t.baseActivity != null ? t.baseActivity : t.baseIntent.getComponent();
    }

    private void fill() {
        mBar.removeAllViews();
        List<ActivityManager.RecentTaskInfo> tasks = tasks();
        if (tasks.isEmpty()) {
            TextView t = text(getString(R.string.no_open_apps), 18);
            t.setPadding(0, dp(20), 0, dp(20));
            mBar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        for (int i = 0; i < Math.min(MAX, tasks.size()); i++) {
            mBar.addView(cell(tasks.get(i)), new LinearLayout.LayoutParams(0, -2, 1));
        }
        for (int i = tasks.size(); i > 0 && i < MAX; i++) {
            mBar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        }
        if (!tasks.isEmpty()) {
            TextView all = text(getString(R.string.close_all), 16);
            all.setGravity(Gravity.CENTER);
            all.setPadding(0, dp(24), 0, dp(24));
            all.setOnClickListener(x -> {
                for (ActivityManager.RecentTaskInfo t : tasks()) remove(t.taskId);
                startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                finish();
            });
            mBar.addView(all, new LinearLayout.LayoutParams(dp(110), -2));
        }
    }

    private View cell(ActivityManager.RecentTaskInfo task) {
        String pkg = component(task).getPackageName();
        PackageManager pm = getPackageManager();
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView icon = new ImageView(this);
        String name = pkg;
        try {
            icon.setImageDrawable(pm.getApplicationIcon(pkg));
            name = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException ignored) {
            // just uninstalled
        }
        ColorMatrix grey = new ColorMatrix();
        grey.setSaturation(0);
        icon.setColorFilter(new ColorMatrixColorFilter(grey));
        c.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView label = text(name, 14);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(1);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setPadding(dp(4), dp(6), dp(4), 0);
        c.addView(label);
        TextView close = text("×", 26);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription(getString(R.string.close, name));
        close.setOnClickListener(x -> {
            remove(task.taskId);
            fill();
        });
        c.addView(close, new LinearLayout.LayoutParams(-1, dp(48)));
        View.OnClickListener open = x -> {
            getSystemService(ActivityManager.class).moveTaskToFront(task.taskId, 0);
            finish();
        };
        icon.setOnClickListener(open);
        label.setOnClickListener(open);
        return c;
    }

    /** System API, allowed because the app has the platform signature. */
    private void remove(int taskId) {
        try {
            Object atm = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
            Class.forName("android.app.IActivityTaskManager").getMethod("removeTask", int.class)
                    .invoke(atm, taskId);
        } catch (ReflectiveOperationException e) {
            Log.w("BooxHome", "cannot close the task", e);
        }
    }

    private TextView text(String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.BLACK);
        return t;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
