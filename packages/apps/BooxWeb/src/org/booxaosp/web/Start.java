package org.booxaosp.web;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.booxaosp.ui.Menu;
import org.booxaosp.ui.Type;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Where to go: a field, the bookmarks and the last pages. While one writes, only those that match. */
final class Start extends LinearLayout {
    private static final int SIDE_DP = 64;
    private static final int ROW_DP = 76;
    private final Store mStore;
    private final Consumer<String> mGo;
    private final EditText mField;
    private final LinearLayout mLists;

    Start(Activity c, Store store, Consumer<String> go) {
        super(c);
        mStore = store;
        mGo = go;
        setOrientation(VERTICAL);
        setBackgroundColor(Color.WHITE);
        setClickable(true); // not to the page below
        setPadding(dp(SIDE_DP), dp(56), dp(SIDE_DP), 0);
        mField = Type.display(new EditText(c), 34, 400);
        mField.setHint(R.string.hint);
        mField.setHintTextColor(0xff747474);
        GradientDrawable frame = new GradientDrawable();
        frame.setColor(Color.WHITE);
        frame.setStroke(dp(3), Color.BLACK);
        mField.setBackground(frame);
        mField.setPadding(dp(24), 0, dp(24), 0);
        mField.setSingleLine();
        mField.setSelectAllOnFocus(true);
        mField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        mField.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        mField.setOnEditorActionListener((v, id, k) -> {
            String s = mField.getText().toString().trim();
            if (!s.isEmpty()) go(s);
            return true;
        });
        mField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int n, int m) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int n, int m) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (getVisibility() == VISIBLE && mField.hasFocus()) list(s.toString().trim());
            }
        });
        addView(mField, new LayoutParams(-1, dp(84)));
        mLists = new LinearLayout(c);
        mLists.setPadding(0, dp(32), 0, 0);
        addView(mLists, new LayoutParams(-1, 0, 1));
    }

    /** With the address of the page to correct it, or empty. */
    void show(String address) {
        setVisibility(VISIBLE);
        mField.clearFocus();
        mField.setText(address);
        list("");
        if (!address.isEmpty()) write();
    }

    private void write() {
        mField.requestFocus();
        mField.selectAll();
        mField.postDelayed(() -> getContext().getSystemService(InputMethodManager.class).showSoftInput(mField, 0), 150);
    }

    void hide() {
        getContext().getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
        mField.clearFocus();
        setVisibility(GONE);
    }

    private void go(String s) {
        hide();
        mGo.accept(s);
    }

    private void list(String words) {
        mLists.removeAllViews();
        List<Store.Place> marks = match(mStore.read(Store.BOOKMARKS), words);
        List<Store.Place> last = match(mStore.read(Store.LAST), words);
        column(R.string.bookmarks, marks, Store.BOOKMARKS, words.isEmpty() ? R.string.no_bookmarks : R.string.nothing);
        mLists.addView(new View(getContext()), new LayoutParams(dp(48), 1));
        column(R.string.last, last, Store.LAST, R.string.nothing);
    }

    private static List<Store.Place> match(List<Store.Place> all, String words) {
        String w = words.toLowerCase(Locale.ROOT);
        List<Store.Place> found = new ArrayList<>();
        for (Store.Place p : all) {
            if (w.isEmpty() || p.title.toLowerCase(Locale.ROOT).contains(w) || p.url.toLowerCase(Locale.ROOT).contains(w)) found.add(p);
            if (found.size() == 14) break; // more do not fit
        }
        return found;
    }

    private void column(int title, List<Store.Place> places, String list, int none) {
        LinearLayout col = new LinearLayout(getContext());
        col.setOrientation(VERTICAL);
        TextView head = Type.display(new TextView(getContext()), 30, 600);
        head.setText(title);
        head.setPadding(0, 0, 0, dp(12));
        col.addView(head);
        if (places.isEmpty()) {
            TextView t = Type.body(new TextView(getContext()), 20, 400);
            t.setText(none);
            col.addView(t);
        }
        for (Store.Place p : places) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(VERTICAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(line(p.title, 23));
            row.addView(line(host(p.url), 17));
            row.setOnClickListener(v -> go(p.url));
            row.setOnLongClickListener(v -> {
                int[] at = new int[2];
                row.getLocationOnScreen(at);
                new Menu(this).add(getResources().getString(org.booxaosp.ui.R.string.delete), false, () -> {
                    mStore.remove(list, p.url);
                    list("");
                }).show(at[0], at[1] + row.getHeight());
                return true;
            });
            col.addView(row, new LayoutParams(-1, dp(ROW_DP)));
        }
        mLists.addView(col, new LayoutParams(0, -1, 1));
    }

    private TextView line(String s, int sp) {
        TextView t = Type.body(new TextView(getContext()), sp, 400);
        t.setText(s);
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(0, dp(2), 0, dp(2));
        return t;
    }

    static String host(String url) {
        String h = Uri.parse(url).getHost();
        return h == null ? url : h.startsWith("www.") ? h.substring(4) : h;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
