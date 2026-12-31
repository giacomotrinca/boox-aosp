package org.booxaosp.home;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.PorterDuff;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.booxaosp.ui.Notch;
import org.booxaosp.ui.Type;

import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Starts an application by name, as wofi does: a small window with a field and a list, the first line already chosen,
 * and Enter opens it. The applications started more often from here come first. Opened by the dock (Launcher3).
 */
public class SearchActivity extends Activity {
    private static final int WIDE_DP = 720;
    private static final int FIELD_DP = 100;
    private static final int ROW_DP = 86;
    private static final int ICON_DP = 72;
    private static final int SIDE_DP = 20;
    private static final int TOP_DP = 84; // under the status bar
    private static final int TOP_WIDE_DP = 40; // in landscape
    private static final int REST_DP = 168; // the field, the frame and the status bar
    private static final int KEYBOARD_DP = 540; // room for it
    private static final int MAX_ROWS = 10;

    /** A line of the list. It is touched only when what it shows changes: on this panel every change is seen. */
    private final class Row {
        final LinearLayout box = new LinearLayout(SearchActivity.this);
        final ImageView icon = new ImageView(SearchActivity.this);
        final TextView name = Type.body(new TextView(SearchActivity.this), 34, 600);
        App app;
        boolean ink;
        boolean chosen;

        Row() {
            box.setGravity(Gravity.CENTER_VERTICAL);
            box.setPadding(dp(SIDE_DP), 0, dp(SIDE_DP), 0);
            box.addView(icon, new LinearLayout.LayoutParams(dp(ICON_DP), dp(ICON_DP)));
            name.setSingleLine();
            name.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.leftMargin = dp(20);
            box.addView(name, p);
            box.setOnClickListener(x -> open(app));
        }

        void set(App a, boolean on) {
            if (a == app && on == chosen) return;
            if (a != app) {
                name.setText(a == null ? "" : a.label);
                if (a == null) icon.setImageDrawable(null);
                else ink = a.icon(icon, dp(ICON_DP));
            }
            app = a;
            chosen = on;
            box.setClickable(a != null);
            box.setBackground(on ? new Notch(SearchActivity.this) : null);
            if (ink) icon.setColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN);
        }
    }

    private final List<App> mFound = new ArrayList<>();
    private List<App> mApps;
    private SharedPreferences mUsed;
    private EditText mField;
    private TextView mPages;
    private Row[] mRows;
    private int mChosen;
    private GestureDetector mGestures;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        mUsed = getSharedPreferences("search", MODE_PRIVATE);
        mApps = App.all(this);
        Collator by = Collator.getInstance();
        mApps.sort((x, y) -> by.compare(x.label, y.label));
        mApps.sort((x, y) -> mUsed.getInt(y.pkg, 0) - mUsed.getInt(x.pkg, 0)); // stable: by name among equals

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundResource(R.drawable.window);
        page.setPadding(dp(11), dp(11), dp(11), dp(11));
        page.addView(head(), new LinearLayout.LayoutParams(-1, dp(FIELD_DP)));
        View line = new View(this);
        line.setBackgroundColor(Color.BLACK);
        page.addView(line, new LinearLayout.LayoutParams(-1, dp(2)));
        int high = getResources().getDisplayMetrics().heightPixels;
        int top = dp(high > dp(1300) ? TOP_DP : TOP_WIDE_DP);
        mRows = new Row[Math.max(3, Math.min(MAX_ROWS, (high - top - dp(REST_DP + KEYBOARD_DP)) / dp(ROW_DP)))];
        for (int i = 0; i < mRows.length; i++) {
            mRows[i] = new Row();
            page.addView(mRows[i].box, new LinearLayout.LayoutParams(-1, dp(ROW_DP)));
        }
        setContentView(page);

        WindowManager.LayoutParams w = getWindow().getAttributes();
        w.width = dp(WIDE_DP);
        w.height = WindowManager.LayoutParams.WRAP_CONTENT;
        w.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        w.y = top;
        w.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        getWindow().setAttributes(w);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        getWindow().setElevation(0);
        setFinishOnTouchOutside(true);
        // A page at a time: nothing slides on this panel
        mGestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || Math.abs(b.getY() - a.getY()) < dp(40)) return false;
                turn(b.getY() < a.getY() ? 1 : -1);
                return true;
            }
        });
        find("");
        mField.requestFocus();
    }

    private View head() {
        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(dp(SIDE_DP), 0, 0, 0);
        ImageView glass = new ImageView(this);
        glass.setImageResource(R.drawable.ic_search);
        glass.setPadding(dp(16), dp(16), dp(16), dp(16));
        h.addView(glass, new LinearLayout.LayoutParams(dp(ICON_DP), dp(ICON_DP)));
        mField = Type.display(new EditText(this), 46, 700);
        mField.setContentDescription(getString(R.string.search)); // the drawing already says it
        mField.setBackground(null);
        mField.setPadding(0, 0, 0, 0);
        mField.setSingleLine();
        mField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        mField.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        mField.setOnEditorActionListener((v, id, k) -> {
            if (k == null || k.getAction() == KeyEvent.ACTION_DOWN) open(mFound.isEmpty() ? null : mFound.get(mChosen));
            return true;
        });
        mField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int n, int m) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int n, int m) {}

            @Override
            public void afterTextChanged(Editable e) {
                find(e.toString());
            }
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
        p.leftMargin = dp(20);
        h.addView(mField, p);
        mPages = Type.display(new TextView(this), 32, 600);
        mPages.setGravity(Gravity.CENTER);
        mPages.setPadding(dp(SIDE_DP), 0, dp(SIDE_DP), 0);
        mPages.setOnClickListener(x -> turn(mChosen / mRows.length + 1 < pages() ? 1 : -mChosen / mRows.length));
        h.addView(mPages, new LinearLayout.LayoutParams(-2, -1));
        return h;
    }

    /** Lower case and without accents. */
    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
    }

    /** First the names with a word that begins like that, then those that have it anywhere. */
    private void find(String query) {
        String q = plain(query);
        mFound.clear();
        List<App> inside = new ArrayList<>();
        for (App a : mApps) {
            String name = plain(a.label);
            if ((" " + name).contains(" " + q)) mFound.add(a);
            else if (name.contains(q)) inside.add(a);
        }
        mFound.addAll(inside);
        choose(0);
    }

    private int pages() {
        return Math.max(1, (mFound.size() + mRows.length - 1) / mRows.length);
    }

    private void turn(int by) {
        int page = mChosen / mRows.length + by;
        if (page >= 0 && page < pages()) choose(page * mRows.length);
    }

    private void choose(int index) {
        mChosen = Math.max(0, Math.min(index, mFound.size() - 1));
        int first = mChosen / mRows.length * mRows.length;
        for (int i = 0; i < mRows.length; i++) {
            int k = first + i;
            mRows[i].set(k < mFound.size() ? mFound.get(k) : null, k == mChosen && k < mFound.size());
        }
        String n = pages() == 1 ? "" : getString(R.string.page_of, mChosen / mRows.length + 1, pages());
        if (!n.contentEquals(mPages.getText())) mPages.setText(n);
    }

    private void open(App a) {
        if (a == null) return;
        Intent i = a.intent();
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
            mUsed.edit().putInt(a.pkg, mUsed.getInt(a.pkg, 0) + 1).apply();
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.cannot_open, Toast.LENGTH_SHORT).show();
        }
        finish();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (mGestures.onTouchEvent(e)) {
            e.setAction(MotionEvent.ACTION_CANCEL); // it turned the page: the line under the finger is not opened
        }
        return super.dispatchTouchEvent(e);
    }

    /** With a real keyboard. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_ESCAPE) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (k == KeyEvent.KEYCODE_ESCAPE) finish();
                else choose(mChosen + (k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1));
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        finish(); // the same button closes it
    }

    /** Something else is in front: it does not wait behind. */
    @Override
    protected void onStop() {
        super.onStop();
        if (!isChangingConfigurations()) finish();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
