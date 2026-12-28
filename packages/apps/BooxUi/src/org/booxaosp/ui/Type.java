package org.booxaosp.ui;

import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** One family, Sofia Sans: extra condensed for display, regular for text. Unless Settings asks for another font. */
public final class Type {
    private static Typeface sDisplay;
    private static Typeface sBody;
    private static Typeface sChosen;
    private static float sChosenWidth;

    /** The font chosen in Settings, or null: see replaceInterfaceFont in the Typeface of our system. */
    private static Typeface chosen() {
        if (sChosenWidth == 0) {
            Typeface f = Typeface.create("ink-chosen", Typeface.NORMAL);
            sChosen = f == Typeface.DEFAULT ? null : f;
            Paint p = new Paint();
            p.setTypeface(f);
            p.setTextSize(100);
            sChosenWidth = p.measureText("Ultima nota in libreria") / 100;
        }
        return sChosen;
    }

    public static <T extends TextView> T display(T t, int sp, int weight) {
        // Our titles are very narrow: a wider font takes the same room only if it is smaller
        if (chosen() != null) return setChosen(t, sp * Math.max(.6f, 6.4f / sChosenWidth), weight);
        if (sDisplay == null) sDisplay = t.getResources().getFont(R.font.sofia_xcond);
        return set(t, sDisplay, sp, weight);
    }

    public static <T extends TextView> T body(T t, int sp, int weight) {
        if (chosen() != null) return setChosen(t, sp * Math.max(.8f, 9.2f / sChosenWidth), weight);
        if (sBody == null) sBody = t.getResources().getFont(R.font.sofia);
        return set(t, sBody, sp, weight);
    }

    private static <T extends TextView> T set(T t, Typeface f, int sp, int weight) {
        t.setTypeface(f);
        t.setFontVariationSettings("'wght' " + weight);
        return plain(t, sp);
    }

    private static <T extends TextView> T setChosen(T t, float sp, int weight) {
        t.setFontVariationSettings(null);
        t.setTypeface(Typeface.create(chosen(), weight, false));
        return plain(t, sp);
    }

    private static <T extends TextView> T plain(T t, float sp) {
        t.setTextSize(sp);
        t.setTextColor(Color.BLACK);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Weekday, day and month, in the order of the language in use. */
    public static String date(Date d) {
        Locale l = Locale.getDefault();
        String s = new SimpleDateFormat(DateFormat.getBestDateTimePattern(l, "EEEEdMMMM"), l).format(d);
        return s.substring(0, 1).toUpperCase(l) + s.substring(1);
    }

    private Type() {}
}
