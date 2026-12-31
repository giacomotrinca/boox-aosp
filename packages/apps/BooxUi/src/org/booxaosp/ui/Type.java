package org.booxaosp.ui;

import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** One family, Atkinson Hyperlegible Next, unless Settings asks for another font. */
public final class Type {
    private static Typeface sFont;
    private static boolean sChosen;
    private static float sWidth;

    /** The font chosen in Settings, or ours: see replaceInterfaceFont in the Typeface of our system. */
    private static void find(TextView t) {
        if (sFont != null) return;
        Typeface f = Typeface.create("ink-chosen", Typeface.NORMAL);
        sChosen = f != Typeface.DEFAULT;
        if (!sChosen) f = t.getResources().getFont(R.font.atkinson);
        Paint p = new Paint();
        p.setTypeface(f);
        p.setTextSize(100);
        sWidth = p.measureText("Ultima nota in libreria") / 100;
        sFont = f;
    }

    /** Titles. The sizes were chosen for a narrow font: a wider one takes the same room only if it is smaller. */
    public static <T extends TextView> T display(T t, int sp, int weight) {
        find(t);
        return set(t, sp * Math.max(.6f, 6.4f / sWidth), Math.min(weight, 600));
    }

    public static <T extends TextView> T body(T t, int sp, int weight) {
        find(t);
        return set(t, sp * Math.min(1, Math.max(.8f, 10.4f / sWidth)), Math.min(weight, 600));
    }

    private static <T extends TextView> T set(T t, float sp, int weight) {
        t.setFontVariationSettings(null);
        t.setTypeface(sChosen ? Typeface.create(sFont, weight, false) : sFont);
        t.setFontVariationSettings("'wght' " + weight); // nothing, if it is not a variable font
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
