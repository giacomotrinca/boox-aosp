package org.booxaosp.voice;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import org.booxaosp.ui.Bar;
import org.booxaosp.ui.Menu;
import org.booxaosp.ui.Type;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The recordings, and one of them: while it is made, and after. */
public class MainActivity extends Activity implements Pages.Reader {
    private static final int FOOT_DP = 97;
    private static final int STATUS_DP = 44; // the status bar, over the page
    private static final int SIDE_DP = 48;
    private static final int ROW_DP = 158;
    private static final String[] LANGUAGES = {"it", "en", "auto"};
    private static final int[] LANGUAGE_NAMES = {R.string.italian, R.string.english, R.string.either};

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mTick = this::tick;
    private FrameLayout mRoot;
    private SharedPreferences mPrefs;
    private GestureDetector mGestures; // of the list
    private List<Take> mTakes = new ArrayList<>();
    private String mQuery = "";
    private int mPage; // of the list
    private int mPageCount = 1;
    private TextView mListTime; // of what is being recorded
    private int mListed;

    private Take mTake; // open, or null: the list
    private Pages mPages;
    private Wave mWave;
    private TextView mTime;
    private TextView mState;
    private LinearLayout mTurn; // which page, and the arrows
    private int mShown = -1; // what the page was made of
    private boolean mLive;
    private MediaPlayer mPlayer;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        mPrefs = getSharedPreferences("voice", MODE_PRIVATE);
        mRoot = new FrameLayout(this);
        mRoot.setBackgroundColor(Color.WHITE);
        setContentView(mRoot);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        mGestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                float dx = b.getX() - a.getX(), dy = b.getY() - a.getY();
                if (Math.max(Math.abs(dx), Math.abs(dy)) < dp(40)) return false;
                turn((Math.abs(dx) > Math.abs(dy) ? dx : dy) < 0 ? 1 : -1);
                return true;
            }
        });
        load();
        Take live = Scribe.recording();
        if (live != null) mTake = live;
        else for (Take t : mTakes) if (!t.done) Scribe.finish(this, t); // the tablet went off
        show();
    }

    @Override
    protected void onStart() {
        super.onStart();
        Scribe.watch(this::changed);
        if (mTake == null) load();
        show();
    }

    @Override
    protected void onStop() {
        Scribe.watch(null);
        silence();
        super.onStop();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        show();
    }

    @Override
    public void onBackPressed() {
        if (mTake != null) close();
        else if (!mQuery.isEmpty()) find("");
        else moveTaskToBack(true);
    }

    private void load() {
        List<Take> all = new ArrayList<>();
        for (Take t : Take.all()) all.add(Scribe.shared(t));
        mTakes = all;
    }

    /** The service has something new. */
    private void changed() {
        if (mTake == null) {
            Take live = Scribe.recording();
            if (live == null || mListTime == null || mListed != listed()) show();
            else set(mListTime, Take.clock(live.length)); // every second: only this
            return;
        }
        if (mLive != (Scribe.recording() == mTake)) {
            if (Scribe.lost()) tell(R.string.mic_lost);
            show();
            return;
        }
        fill();
    }

    /** What the list shows, but for the time that passes. */
    private int listed() {
        int sum = mTakes.size();
        for (Take t : mTakes) {
            synchronized (t) {
                sum = sum * 31 + t.bits.size() + (t.done ? 7 : 0);
            }
        }
        return sum;
    }

    private void show() {
        mRoot.removeAllViews();
        mListTime = null;
        mPages = null;
        mRoot.addView(mTake == null ? list() : page(), new FrameLayout.LayoutParams(-1, -1));
        if (mTake != null) fill();
    }

    // ---- The list ----

    private View list() {
        LinearLayout v = column();
        List<Take> found = new ArrayList<>();
        String q = mQuery.toLowerCase(Locale.getDefault());
        for (Take t : mTakes) if (q.isEmpty() || t.plain().toLowerCase(Locale.getDefault()).contains(q)) found.add(t);
        FrameLayout page = new FrameLayout(this) {
            @Override
            public boolean onInterceptTouchEvent(MotionEvent e) {
                return mGestures.onTouchEvent(e);
            }

            @Override
            public boolean onTouchEvent(MotionEvent e) {
                mGestures.onTouchEvent(e);
                return true;
            }
        };
        page.setPadding(dp(SIDE_DP), dp(STATUS_DP + 12), dp(SIDE_DP), 0);
        if (found.isEmpty()) {
            TextView none = Type.display(new TextView(this), 40, 400);
            none.setText(mQuery.isEmpty() ? R.string.nothing : R.string.none_found);
            none.setLineSpacing(0, 1.25f);
            none.setMaxWidth(dp(860));
            none.setPadding(0, dp(40), 0, 0);
            page.addView(none, new FrameLayout.LayoutParams(-2, -2));
        } else {
            int room = getResources().getDisplayMetrics().heightPixels - dp(FOOT_DP + STATUS_DP + 12);
            int rows = Math.max(1, room / dp(ROW_DP));
            mPageCount = (found.size() + rows - 1) / rows;
            mPage = Math.max(0, Math.min(mPage, mPageCount - 1));
            LinearLayout all = column();
            for (int i = mPage * rows; i < Math.min(found.size(), (mPage + 1) * rows); i++) {
                if (i > mPage * rows) all.addView(edge(0xff000000), new LinearLayout.LayoutParams(-1, dp(1)));
                all.addView(item(found.get(i), q), new LinearLayout.LayoutParams(-1, dp(ROW_DP) - dp(1)));
            }
            page.addView(all);
        }
        if (found.isEmpty()) mPageCount = 1;
        v.addView(page, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout foot = row();
        TextView title = Type.display(new TextView(this), 40, 800);
        title.setText(mQuery.isEmpty() ? getString(R.string.app_name) : "“" + mQuery + "”");
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(dp(32), 0, dp(20), 0);
        title.setSingleLine();
        title.setMaxWidth(dp(400));
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setOnClickListener(x -> { if (!mQuery.isEmpty()) find(""); });
        foot.addView(title, new LinearLayout.LayoutParams(-2, -1));
        if (!mTakes.isEmpty()) foot.addView(icon(R.drawable.ic_search, R.string.search, () ->
                Bar.search(mRoot, mQuery, getString(R.string.search_words), mRoot.getWidth() / 2, mRoot.getHeight(), this::find)));
        foot.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        mTurn = row();
        foot.addView(mTurn, new LinearLayout.LayoutParams(-2, -1));
        arrows(mPage, mPageCount);
        Take live = Scribe.recording();
        if (live == null) {
            TextView language = word(getString(name(language())), 34, 600);
            language.setOnClickListener(x -> {
                Menu m = new Menu(mRoot).head(getString(R.string.language));
                for (int i = 0; i < LANGUAGES.length; i++) {
                    String l = LANGUAGES[i];
                    m.add(getString(LANGUAGE_NAMES[i]), l.equals(language()), () -> {
                        mPrefs.edit().putString("language", l).apply();
                        show();
                    });
                }
                m.show(mRoot.getWidth(), mRoot.getHeight() - dp(FOOT_DP) - dp(330));
            });
            foot.addView(language, new LinearLayout.LayoutParams(-2, -1));
            foot.addView(main(R.drawable.ic_mic, getString(R.string.record), this::record), new LinearLayout.LayoutParams(-2, -1));
        } else {
            LinearLayout go = main(R.drawable.ic_mic, Take.clock(live.length), () -> open(live));
            mListTime = (TextView) go.getChildAt(2);
            mListTime.setFontFeatureSettings("tnum");
            mListed = listed();
            foot.addView(go, new LinearLayout.LayoutParams(-2, -1));
        }
        v.addView(foot(foot));
        return v;
    }

    private View item(Take t, String q) {
        LinearLayout v = row();
        LinearLayout words = column();
        TextView title = Type.display(new TextView(this), 41, 750);
        title.setText(t.title);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(title);
        TextView start = Type.body(new TextView(this), 22, 420);
        start.setText(extract(t, q));
        start.setMaxLines(2);
        start.setEllipsize(TextUtils.TruncateAt.END);
        start.setLineSpacing(0, 1.18f);
        start.setPadding(0, dp(9), 0, 0);
        words.addView(start);
        v.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout side = column();
        Wave w = new Wave(this);
        w.show(t, false);
        side.addView(w, new LinearLayout.LayoutParams(-1, dp(52)));
        TextView time = Type.display(new TextView(this), 25, 600);
        float p = Scribe.progress(t);
        time.setText(Scribe.recording() == t ? getString(R.string.recording) : when(t) + "  ·  "
                + (p >= 0 ? getString(R.string.finishing, Math.round(p * 100)) : Take.clock(t.length)));
        time.setGravity(Gravity.END);
        time.setSingleLine();
        time.setPadding(0, dp(12), 0, 0);
        side.addView(time, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(300), -2);
        sp.leftMargin = dp(44);
        v.addView(side, sp);
        v.setOnClickListener(x -> open(t));
        v.setOnLongClickListener(x -> {
            int[] at = new int[2];
            v.getLocationInWindow(at);
            tools(t, at[1] + dp(ROW_DP) - dp(12));
            return true;
        });
        return v;
    }

    /** The first words, or those around what one is looking for. */
    private String extract(Take t, String q) {
        StringBuilder s = new StringBuilder();
        for (Take.Para p : t.paragraphs()) {
            if (s.length() > 0) s.append(" ");
            s.append(p.text);
            if (q.isEmpty() && s.length() > 260) break;
        }
        if (s.length() == 0) return Scribe.progress(t) >= 0 || Scribe.recording() == t ? "…" : getString(R.string.silence);
        int i = q.isEmpty() ? -1 : s.toString().toLowerCase(Locale.getDefault()).indexOf(q);
        if (i < 60) return s.toString();
        return "…" + s.substring(s.indexOf(" ", i - 50) + 1);
    }

    private String when(Take t) {
        Calendar day = Calendar.getInstance();
        Calendar now = Calendar.getInstance();
        day.setTimeInMillis(t.date);
        if (same(day, now)) return getString(R.string.today);
        now.add(Calendar.DATE, -1);
        if (same(day, now)) return getString(R.string.yesterday);
        Locale l = Locale.getDefault();
        return new java.text.SimpleDateFormat(DateFormat.getBestDateTimePattern(l, "dMMM"), l).format(day.getTime());
    }

    private static boolean same(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    private void find(String q) {
        mQuery = q;
        mPage = 0;
        show();
    }

    private void turn(int by) {
        int next = Math.max(0, Math.min(mPage + by, mPageCount - 1));
        if (next == mPage) return;
        mPage = next;
        show();
    }

    // ---- Recording ----

    private String language() {
        return mPrefs.getString("language", Locale.getDefault().getLanguage().equals("en") ? "en" : "it");
    }

    private static int name(String language) {
        for (int i = 0; i < LANGUAGES.length; i++) if (LANGUAGES[i].equals(language)) return LANGUAGE_NAMES[i];
        return R.string.either;
    }

    private void record() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 1);
            return;
        }
        silence();
        Date now = new Date();
        Take t = Take.fresh(Type.date(now) + ", " + DateFormat.getTimeFormat(this).format(now).replace(':', '.'), language());
        mTakes.add(0, t);
        mTake = t;
        Scribe.record(this, t);
        mQuery = "";
        show();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) record();
        else tell(R.string.no_mic);
    }

    // ---- One recording ----

    private void open(Take t) {
        mTake = Scribe.shared(t);
        show();
        if (!mQuery.isEmpty()) {
            String q = mQuery;
            Pages p = mPages;
            p.post(() -> {
                p.find(q);
                turned();
            });
        }
    }

    private void close() {
        silence();
        mTake = null;
        load();
        show();
    }

    private View page() {
        mLive = Scribe.recording() == mTake;
        mShown = -1;
        LinearLayout v = column();
        LinearLayout sheet = column();
        sheet.setPadding(dp(SIDE_DP), dp(STATUS_DP + 20), dp(SIDE_DP), dp(16));
        TextView title = Type.display(new TextView(this), 60, 800);
        title.setText(mTake.title);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setOnClickListener(x -> rename(mTake, dp(STATUS_DP + 90)));
        sheet.addView(title);
        mState = Type.body(new TextView(this), 22, 500);
        mState.setPadding(0, dp(10), 0, 0);
        sheet.addView(mState);
        mWave = new Wave(this);
        mWave.show(mTake, mLive);
        mWave.onSeek(this::play);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-1, dp(76));
        wp.setMargins(0, dp(22), 0, dp(32));
        sheet.addView(mWave, wp);
        mPages = new Pages(this, this);
        sheet.addView(mPages, new LinearLayout.LayoutParams(-1, 0, 1));
        v.addView(sheet, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout foot = row();
        foot.setPadding(dp(8), 0, 0, 0);
        foot.addView(icon(R.drawable.ic_back, R.string.back, this::onBackPressed));
        if (!mLive) foot.addView(icon(playing() ? R.drawable.ic_pause : R.drawable.ic_play, R.string.listen, this::playOrPause));
        mTime = word("", 40, 750);
        mTime.setFontFeatureSettings("tnum");
        mTime.setPadding(dp(8), 0, dp(20), 0);
        foot.addView(mTime, new LinearLayout.LayoutParams(-2, -1));
        foot.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        mTurn = row();
        foot.addView(mTurn, new LinearLayout.LayoutParams(-2, -1));
        if (mLive) {
            foot.addView(icon(R.drawable.ic_flag, R.string.mark, Scribe::mark));
            boolean paused = Scribe.paused();
            TextView pause = word(getString(paused ? R.string.resume : R.string.pause), 34, 650);
            pause.setOnClickListener(x -> {
                Scribe.pause(!Scribe.paused());
                show();
            });
            foot.addView(pause, new LinearLayout.LayoutParams(-2, -1));
            foot.addView(main(0, getString(R.string.stop), Scribe::stop), new LinearLayout.LayoutParams(-2, -1));
        } else {
            foot.addView(icon(R.drawable.ic_more, R.string.more, this::more));
            foot.setPadding(dp(8), 0, dp(12), 0);
        }
        v.addView(foot(foot));
        return v;
    }

    /** Puts on the page what is new; the rest is not touched, and the panel does not blink. */
    private void fill() {
        if (mPages == null) return;
        float p = Scribe.progress(mTake);
        boolean busy = mLive ? !Scribe.paused() || Scribe.behind() : p >= 0;
        List<Take.Para> paras = mTake.paragraphs();
        int sum = busy ? 1 : 0;
        for (Take.Para x : paras) sum = sum * 31 + x.text.hashCode() + (x.marked ? 7 : 0);
        if (sum != mShown) {
            mShown = sum;
            mPages.show(paras, busy, mLive);
            turned();
        }
        if (mLive) {
            set(mTime, Take.clock(mTake.length));
            mWave.invalidate();
        }
        else if (mPlayer == null) set(mTime, Take.clock(mTake.length));
        String state = getString(name(mTake.language));
        if (mLive) state += "  ·  " + getString(Scribe.paused() ? R.string.paused : Scribe.deaf() ? R.string.deaf : R.string.recording);
        else if (p >= 0) state += "  ·  " + getString(R.string.finishing, Math.round(p * 100));
        else {
            Date d = new Date(mTake.date);
            // Unless the title already says it
            if (!mTake.title.startsWith(Type.date(d))) state = Type.date(d) + ", " + DateFormat.getTimeFormat(this).format(d) + "  ·  " + state;
        }
        set(mState, state);
    }

    private static void set(TextView t, String s) {
        if (!TextUtils.equals(t.getText(), s)) t.setText(s);
    }

    @Override
    public void turned() {
        if (mPages != null) arrows(mPages.page(), mPages.count());
    }

    private void arrows(int page, int count) {
        mTurn.removeAllViews();
        if (count < 2) return;
        View back = icon(R.drawable.ic_back, R.string.previous_page, () -> { if (mPages != null) mPages.go(page - 1); else turn(-1); });
        back.setAlpha(page > 0 ? 1 : .3f);
        mTurn.addView(back);
        TextView t = Type.display(new TextView(this), 34, 600);
        t.setText(getString(R.string.page_of, page + 1, count));
        mTurn.addView(t);
        View next = icon(R.drawable.ic_forward, R.string.next_page, () -> { if (mPages != null) mPages.go(page + 1); else turn(1); });
        next.setAlpha(page < count - 1 ? 1 : .3f);
        mTurn.addView(next);
    }

    // ---- Listening again ----

    private boolean playing() {
        return mPlayer != null && mPlayer.isPlaying();
    }

    private void playOrPause() {
        if (playing()) {
            mPlayer.pause();
            foot();
        } else {
            play(mPlayer == null ? 0 : mPlayer.getCurrentPosition());
        }
    }

    private void play(int ms) {
        if (mLive || mTake == null) return;
        try {
            if (mPlayer == null) {
                mPlayer = new MediaPlayer();
                mPlayer.setDataSource(mTake.sound().getPath());
                mPlayer.prepare();
                mPlayer.setOnCompletionListener(x -> {
                    silence();
                    foot();
                });
            }
            mPlayer.seekTo(ms, MediaPlayer.SEEK_CLOSEST);
            mPlayer.start();
        } catch (IOException | IllegalStateException e) {
            Log.e("BooxVoice", "Not played", e);
            silence();
        }
        foot();
        mHandler.removeCallbacks(mTick);
        tick();
    }

    /** The play button and the time, without making the page again. */
    private void foot() {
        if (mTime == null || mTake == null || mLive) return;
        LinearLayout f = (LinearLayout) mTime.getParent();
        ((ImageView) f.getChildAt(1)).setImageResource(playing() ? R.drawable.ic_pause : R.drawable.ic_play);
        if (mPlayer == null) {
            set(mTime, Take.clock(mTake.length));
            mWave.at(-1);
            mPages.at(-1);
        }
    }

    private void tick() {
        if (!playing() || mPages == null) return;
        int ms = mPlayer.getCurrentPosition();
        set(mTime, Take.clock(ms) + " / " + Take.clock(mTake.length));
        mWave.at(ms);
        mPages.at(ms);
        mHandler.postDelayed(mTick, 1000 - ms % 1000);
    }

    private void silence() {
        mHandler.removeCallbacks(mTick);
        if (mPlayer != null) mPlayer.release();
        mPlayer = null;
        foot();
    }

    // ---- Commands ----

    @Override
    public void touched(Take.Para p) {
        play(p.from);
    }

    @Override
    public void held(Take.Para p, int y) {
        mPages.hold(p);
        int[] at = new int[2];
        mPages.getLocationInWindow(at);
        Bar b = new Bar(this, 430);
        b.word(getString(R.string.correct), false, () -> {
            b.win.dismiss();
            correct(p);
        }).space().word(getString(R.string.copy), false, () -> {
            b.win.dismiss();
            copy(p.text);
        });
        b.win.setOnDismissListener(() -> { if (mPages != null) mPages.hold(null); });
        b.show(mRoot, mRoot.getWidth() / 2, Math.max(dp(STATUS_DP), at[1] + y - dp(Bar.HIGH_DP + 50)));
    }

    private void correct(Take.Para p) {
        LinearLayout box = row();
        box.setBackground(Menu.frame(this));
        box.setClipToOutline(true);
        EditText e = Type.body(new EditText(this), 27, 450);
        e.setText(p.text);
        e.setBackground(null);
        e.setGravity(Gravity.TOP);
        e.setLineSpacing(0, 1.2f);
        e.setPadding(dp(30), dp(24), dp(10), dp(24));
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        box.addView(e, new LinearLayout.LayoutParams(0, -1, 1));
        PopupWindow w = new PopupWindow(box, Math.min(dp(1080), mRoot.getWidth() - dp(40)), mRoot.getHeight() * 40 / 100, true);
        w.setAnimationStyle(0);
        Take t = mTake;
        View ok = icon(R.drawable.ic_ok, R.string.done, () -> {
            w.dismiss();
            String s = e.getText().toString().replaceAll("\\s+", " ").trim();
            if (!s.equals(p.text)) t.correct(p, s);
            if (mTake == t) fill();
        });
        box.addView(ok);
        w.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        w.showAtLocation(mRoot, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, dp(STATUS_DP + 10));
        e.requestFocus();
        e.postDelayed(() -> getSystemService(InputMethodManager.class).showSoftInput(e, 0), 150);
    }

    private void more() {
        Take t = mTake;
        Menu m = new Menu(mRoot)
                .add(getString(R.string.copy_all), false, () -> copy(t.plain()))
                .add(getString(R.string.share_text), false, () -> shareText(t));
        if (t.packed().exists()) m.add(getString(R.string.share_sound), false, () -> shareSound(t));
        if (t.done && t.sound().exists()) { // without the sound the text could not come back
            m.line().head(getString(R.string.again));
            for (int i = 0; i < 2; i++) {
                String l = LANGUAGES[i];
                m.add(getString(LANGUAGE_NAMES[i]), false, () -> {
                    silence();
                    t.again(l);
                    Scribe.finish(this, t);
                    fill();
                });
            }
        }
        m.line().add(getString(R.string.rename), false, () -> rename(t, dp(STATUS_DP + 90)))
                .add(getString(R.string.delete), false, () -> delete(t, mRoot.getHeight() - dp(FOOT_DP + 100)));
        m.show(mRoot.getWidth(), mRoot.getHeight());
    }

    /** On a row of the list. */
    private void tools(Take t, int y) {
        if (Scribe.recording() == t) return;
        Bar b = new Bar(this, 3 * Bar.CELL_DP + 40);
        b.icon(R.drawable.ic_rename, R.string.rename, () -> {
            b.win.dismiss();
            rename(t, y);
        }).icon(R.drawable.ic_share, R.string.share, () -> {
            b.win.dismiss();
            shareText(t);
        }).icon(R.drawable.ic_delete, R.string.delete, () -> {
            b.win.dismiss();
            delete(t, y);
        });
        b.show(mRoot, mRoot.getWidth() / 2, Math.min(y, mRoot.getHeight() - dp(FOOT_DP + Bar.HIGH_DP + 10)));
    }

    private void rename(Take t, int y) {
        Bar.rename(mRoot, t.title, mRoot.getWidth() / 2, y, name -> {
            if (name.isEmpty()) return getString(R.string.no_name);
            t.rename(name);
            show();
            return null;
        });
    }

    private void delete(Take t, int y) {
        Bar b = new Bar(this, Bar.FIELD_DP);
        String s = t.title.length() > 30 ? t.title.substring(0, 28).trim() + "…" : t.title;
        b.word(getString(R.string.delete_question, s), false, null).space()
                .word(getString(R.string.no), false, b.win::dismiss)
                .word(getString(R.string.delete), true, () -> {
                    b.win.dismiss();
                    silence();
                    Scribe.delete(t);
                    mTake = null;
                    load();
                    show();
                });
        b.show(mRoot, mRoot.getWidth() / 2, Math.min(y, mRoot.getHeight() - dp(FOOT_DP + Bar.HIGH_DP + 10)));
    }

    private void copy(String s) {
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), s));
        tell(R.string.copied);
    }

    private void shareText(Take t) {
        share(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, t.title).putExtra(Intent.EXTRA_TEXT, t.plain()));
    }

    private void shareSound(Take t) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("audio/mp4").putExtra(Intent.EXTRA_STREAM, Files.uri(t));
        i.setClipData(ClipData.newRawUri("", Files.uri(t)));
        share(i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    private void share(Intent i) {
        try {
            startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (RuntimeException e) { // a text of many hours does not fit in an intent
            Log.w("BooxVoice", "Not shared", e);
            tell(R.string.cannot_share);
        }
    }

    // ---- Pieces ----

    private void tell(int s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private LinearLayout column() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    private LinearLayout row() {
        LinearLayout v = new LinearLayout(this);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    private View edge(int color) {
        View v = new View(this);
        v.setBackgroundColor(color);
        return v;
    }

    private View foot(LinearLayout bar) {
        LinearLayout all = column();
        all.addView(edge(Color.BLACK), new LinearLayout.LayoutParams(-1, dp(1) + 1));
        all.addView(bar, new LinearLayout.LayoutParams(-1, dp(FOOT_DP)));
        return all;
    }

    private TextView word(String s, int sp, int weight) {
        TextView t = Type.display(new TextView(this), sp, weight);
        t.setText(s);
        t.setSingleLine();
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(24), 0, dp(24), 0);
        return t;
    }

    /** The main command, in bold beside a line, at the right end: under the thumb. */
    private LinearLayout main(int icon, String s, Runnable go) {
        LinearLayout v = row();
        v.addView(edge(Color.BLACK), new LinearLayout.LayoutParams(dp(1) + 1, -1));
        v.setPadding(0, 0, dp(44), 0);
        if (icon != 0) {
            ImageView i = new ImageView(this);
            i.setImageResource(icon);
            i.setColorFilter(Color.BLACK);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(44), dp(44));
            p.leftMargin = dp(32);
            p.rightMargin = -dp(20);
            v.addView(i, p);
        }
        TextView t = Type.display(new TextView(this), 42, 750);
        t.setText(s);
        t.setPadding(dp(32), 0, 0, 0);
        v.addView(t);
        v.setContentDescription(s);
        v.setOnClickListener(x -> go.run());
        return v;
    }

    private View icon(int icon, int name, Runnable go) {
        ImageView v = new ImageView(this);
        v.setImageResource(icon);
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setContentDescription(getString(name));
        v.setOnClickListener(x -> go.run());
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(84), -1));
        return v;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
