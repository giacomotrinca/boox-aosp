package org.booxaosp.home;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/** The applications left open. The system calls are hidden ones, allowed because of the platform signature. */
final class OpenApps {
    private static final int LOW = 2; // TaskSnapshotManager.RESOLUTION_LOW
    private static final int HOME_MS = 300;

    /** The last used comes first. */
    static List<ActivityManager.RecentTaskInfo> all(Context c) {
        List<ActivityManager.RecentTaskInfo> out = new ArrayList<>();
        for (ActivityManager.RecentTaskInfo t : c.getSystemService(ActivityManager.class)
                .getRecentTasks(40, ActivityManager.RECENT_IGNORE_UNAVAILABLE)) {
            ComponentName n = component(t);
            if (n == null || t.baseIntent.hasCategory(Intent.CATEGORY_HOME)) continue;
            // Of ours only the chooser of the drawings is a page one goes back to
            if (n.getPackageName().equals(c.getPackageName()) && !n.getClassName().equals(DrawingsActivity.class.getName())) continue;
            out.add(t);
        }
        return out;
    }

    static ComponentName component(ActivityManager.RecentTaskInfo t) {
        return t.baseActivity != null ? t.baseActivity : t.baseIntent.getComponent();
    }

    static void close(int task) {
        try {
            Class.forName("android.app.IActivityTaskManager").getMethod("removeTask", int.class).invoke(system(), task);
        } catch (ReflectiveOperationException e) {
            Log.w("OpenApps", "cannot close " + task, e);
        }
    }

    /** As the system starts it: with the name of the package or of the class it would be a second home. */
    static void home(Context c) {
        c.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** The home first: closing them one after the other would show each time the one below. */
    static void closeAll(Context c) {
        Context app = c.getApplicationContext();
        home(app);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            for (ActivityManager.RecentTaskInfo t : all(app)) close(t.taskId);
        }, HOME_MS);
    }

    /** What the application showed. now: it is still on screen, the copy kept by the system would be an old one. */
    static Bitmap picture(int task, boolean now) {
        try {
            Object from = Class.forName("android.app.IActivityTaskManager").getMethod("getTaskSnapshotManager").invoke(system());
            Class<?> type = Class.forName("android.window.ITaskSnapshotManager");
            Object shot = null;
            if (now) {
                shot = type.getMethod("takeTaskSnapshot", int.class, boolean.class, boolean.class, boolean.class)
                        .invoke(from, task, false, true, false);
            }
            if (shot == null) {
                shot = type.getMethod("getTaskSnapshot", int.class, long.class, int.class).invoke(from, task, -1L, LOW);
            }
            return shot == null ? null : (Bitmap) shot.getClass().getMethod("wrapToBitmap").invoke(shot);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w("OpenApps", "no picture of " + task, e);
            return null;
        }
    }

    private static Object system() throws ReflectiveOperationException {
        return Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
    }

    private OpenApps() {}
}
