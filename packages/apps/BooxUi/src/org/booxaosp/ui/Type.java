package org.booxaosp.ui;

import android.graphics.Color;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** One family, Sofia Sans: extra condensed for display, regular for text. */
public final class Type {
    private static Typeface sDisplay;
    private static Typeface sBody;

    public static <T extends TextView> T display(T t, int sp, int weight) {
        if (sDisplay == null) sDisplay = t.getResources().getFont(R.font.sofia_xcond);
        return set(t, sDisplay, sp, weight);
    }

    public static <T extends TextView> T body(T t, int sp, int weight) {
        if (sBody == null) sBody = t.getResources().getFont(R.font.sofia);
        return set(t, sBody, sp, weight);
    }

    private static <T extends TextView> T set(T t, Typeface f, int sp, int weight) {
        t.setTypeface(f);
        t.setFontVariationSettings("'wght' " + weight);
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
