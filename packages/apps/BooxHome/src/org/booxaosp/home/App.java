package org.booxaosp.home;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.PorterDuff;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.widget.ImageView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.List;

/** An application that can be started. */
final class App {
    String label;
    String pkg;
    String cls;

    /** All of them, by name. */
    static List<App> all(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<App> apps = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
            if (r.activityInfo.packageName.equals("com.android.privatespace")) continue; // not an app: "Add"
            App a = new App();
            a.label = r.loadLabel(pm).toString();
            a.pkg = r.activityInfo.packageName;
            a.cls = r.activityInfo.name;
            apps.add(a);
        }
        Collator by = Collator.getInstance();
        apps.sort((x, y) -> by.compare(x.label, y.label));
        return apps;
    }

    Intent intent() {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(pkg, cls);
    }

    /** Our drawing for the apps whose own icon is not made for this panel, 0 for the others. */
    private int drawing() {
        switch (pkg) {
            case Last.CARTA: return R.drawable.ic_book;
            case HomeActivity.MANGA: return R.drawable.ic_comics;
            case "com.android.calendar": return R.drawable.ic_calendar;
            case "com.android.deskclock": return R.drawable.ic_clock;
            case "com.android.gallery3d": return R.drawable.ic_gallery;
            case "org.booxaosp.home": return R.drawable.ic_lock_screen; // the chooser of the drawings
            default: return 0;
        }
    }

    /** Draws the icon in one ink if there is one like that, in greys otherwise. True if it is in one ink. */
    boolean icon(ImageView v, int size) {
        v.setPadding(0, 0, 0, 0);
        v.clearColorFilter();
        int ours = drawing();
        if (ours != 0) {
            int around = size / 5;
            v.setPadding(around, around, around, around);
            v.setImageResource(ours);
            v.setColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN); // some are drawn in white, for the dock
            return true;
        }
        Drawable d;
        try {
            d = v.getContext().getPackageManager().getActivityIcon(new ComponentName(pkg, cls));
        } catch (PackageManager.NameNotFoundException e) {
            v.setImageDrawable(null);
            return false; // uninstalled just now
        }
        if (!(d instanceof AdaptiveIconDrawable)) {
            v.setPadding(size / 6, size / 6, size / 6, size / 6);
        } else {
            AdaptiveIconDrawable icon = (AdaptiveIconDrawable) d;
            Drawable mono = icon.getMonochrome();
            if (mono != null) {
                mono = mono.mutate();
                mono.setTint(Color.BLACK);
            }
            // Its layers are half as large again as what is meant to be seen
            d = new InsetDrawable(mono != null ? mono : new LayerDrawable(new Drawable[] {icon.getBackground(), icon.getForeground()}),
                    -AdaptiveIconDrawable.getExtraInsetFraction());
            if (mono != null) {
                v.setImageDrawable(d);
                return true;
            }
        }
        ColorMatrix grey = new ColorMatrix();
        grey.setSaturation(0);
        v.setColorFilter(new ColorMatrixColorFilter(grey));
        v.setImageDrawable(d);
        return false;
    }
}
