package org.booxaosp.ui;

import android.content.Context;
import android.graphics.Color;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.function.Consumer;
import java.util.function.Function;

/** The rounded bar near what one has chosen: commands, a new name, a question. */
public final class Bar {
    public static final int HIGH_DP = 80;
    public static final int CELL_DP = 78;
    public static final int FIELD_DP = 680;
    public final PopupWindow win;
    public final LinearLayout box;
    private final Context mContext;

    public Bar(Context c, int widthDp) {
        mContext = c;
        box = new LinearLayout(c);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(Menu.frame(c));
        box.setPadding(dp(18), 0, dp(18), 0);
        box.setClipToOutline(true);
        win = new PopupWindow(box, dp(widthDp), dp(HIGH_DP), true);
        win.setAnimationStyle(0);
    }

    public Bar icon(int icon, int name, Runnable go) {
        ImageView v = new ImageView(mContext);
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setImageResource(icon);
        v.setContentDescription(mContext.getString(name));
        v.setOnClickListener(x -> go.run());
        box.addView(v, new LinearLayout.LayoutParams(dp(CELL_DP), -1));
        return this;
    }

    public Bar word(String s, boolean black, Runnable go) {
        TextView t = Type.display(new TextView(mContext), 35, 700);
        t.setText(s);
        t.setSingleLine();
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(21), 0, dp(21), 0);
        if (black) { // always the last: the black reaches the edge
            t.setTextColor(Color.WHITE);
            t.setBackgroundColor(Color.BLACK);
            t.setPadding(dp(26), 0, dp(36), 0);
            box.setPadding(dp(18), 0, 0, 0);
        }
        if (go != null) t.setOnClickListener(x -> go.run());
        box.addView(t, new LinearLayout.LayoutParams(-2, -1));
        return this;
    }

    /** Pushes what follows to the right. */
    public Bar space() {
        box.addView(new View(mContext), new LinearLayout.LayoutParams(0, 1, 1));
        return this;
    }

    public void show(View root, int middle, int y) {
        int w = win.getWidth();
        win.showAtLocation(root, Gravity.LEFT | Gravity.TOP,
                Math.max(dp(8), Math.min(middle - w / 2, root.getWidth() - w - dp(8))), y);
    }

    private EditText field(View root, String old, String hint, int middle, int y) {
        EditText e = Type.display(new EditText(mContext), 39, 700);
        e.setText(old);
        e.setHint(hint);
        e.setHintTextColor(0xff777777);
        e.setBackground(null);
        e.setPadding(dp(8), 0, dp(8), 0);
        e.setSingleLine();
        // No underlining of words to check: it would blink
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        box.addView(e, new LinearLayout.LayoutParams(0, -1, 1));
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        win.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED);
        show(root, middle, Math.min(y, root.getHeight() * 40 / 100)); // above the keyboard
        e.requestFocus();
        e.postDelayed(() -> mContext.getSystemService(InputMethodManager.class).showSoftInput(e, 0), 150);
        return e;
    }

    /** A name to correct. save returns what is wrong with it, or null. */
    public static Bar rename(View root, String old, int middle, int y, Function<String, String> save) {
        Bar b = new Bar(root.getContext(), FIELD_DP);
        EditText e = b.field(root, old, "", middle, y);
        e.setSelection(old.length());
        b.word("", false, null);
        TextView wrong = (TextView) b.box.getChildAt(1);
        wrong.setVisibility(View.GONE);
        Runnable done = () -> {
            String name = e.getText().toString().trim();
            String no = name.equals(old) ? null : save.apply(name);
            if (no == null) b.win.dismiss();
            wrong.setText(no);
            wrong.setVisibility(View.VISIBLE);
        };
        e.setOnEditorActionListener((v, id, k) -> {
            done.run();
            return true;
        });
        b.icon(R.drawable.ic_ok, R.string.done, done);
        return b;
    }

    /** A field that tells every change while one writes. */
    public static Bar search(View root, String old, String hint, int middle, int y, Consumer<String> now) {
        Bar b = new Bar(root.getContext(), FIELD_DP);
        EditText e = b.field(root, old, hint, middle, y);
        e.setSelection(old.length());
        e.setOnEditorActionListener((v, id, k) -> {
            b.win.dismiss();
            return true;
        });
        e.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int n, int m) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int n, int m) {}

            @Override
            public void afterTextChanged(Editable s) {
                now.accept(s.toString().trim());
            }
        });
        b.icon(R.drawable.ic_ok, R.string.done, b.win::dismiss);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * mContext.getResources().getDisplayMetrics().density);
    }
}
