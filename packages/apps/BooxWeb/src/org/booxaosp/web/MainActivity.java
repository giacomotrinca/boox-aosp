package org.booxaosp.web;

import android.app.Activity;
import android.app.DownloadManager;
import android.app.SearchManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.booxaosp.ui.Bar;
import org.booxaosp.ui.Menu;
import org.booxaosp.ui.Type;
import org.json.JSONException;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A browser for a panel that redraws slowly: pages are turned, nothing moves by itself, an article is only its text. */
public class MainActivity extends Activity {
    private static final int BAR_DP = 80;
    private static final int LIVE = 5; // tabs kept in memory; the others are loaded again
    private static final int FILE = 1;
    private static final String FONT = "https://font.booxaosp.invalid/atkinson.ttf"; // no such host: answered here
    private static final String[] ENGINES = {"DuckDuckGo", "Google", "Wikipedia"};
    private static final String[] ENGINE_URLS = {"https://duckduckgo.com/?q=", "https://www.google.com/search?q=",
            "https://it.wikipedia.org/w/index.php?search="};
    private static final String STILL = "(function(){if(document.getElementById('boox-still')||!document.documentElement)return;"
            + "var s=document.createElement('style');s.id='boox-still';s.textContent='*,*::before,*::after{animation-duration:0s!important;"
            + "animation-delay:0s!important;animation-iteration-count:1!important;transition:none!important;scroll-behavior:auto!important;caret-color:#000}';"
            + "document.documentElement.appendChild(s)})()";

    /** One page open. Without a view it is only remembered. */
    private static final class Tab {
        PageView view;
        String url = "";
        String title = "";
        boolean loading;
        boolean reader;
        long used;
    }

    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final Runnable mPageNumber = this::pageNumber;
    private final List<Tab> mTabs = new ArrayList<>();
    private Store mStore;
    private Downloads mDownloads;
    private Tab mTab;
    private FrameLayout mPages;
    private LinearLayout mBar;
    private Start mStart;
    private TextView mAddress;
    private TextView mNumber;
    private TextView mCount;
    private View mFull; // a video on the whole screen
    private ValueCallback<Uri[]> mFile;
    private String mAgent;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        mStore = new Store(this);
        mDownloads = new Downloads(this, this::downloaded);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        root.setFitsSystemWindows(true);
        mBar = new LinearLayout(this);
        mBar.setGravity(Gravity.CENTER_VERTICAL);
        mBar.setPadding(dp(12), 0, dp(12), 0);
        icon(org.booxaosp.ui.R.drawable.ic_back, org.booxaosp.ui.R.string.previous_page, this::back);
        mAddress = Type.body(new TextView(this), 24, 400);
        mAddress.setSingleLine();
        mAddress.setEllipsize(TextUtils.TruncateAt.END);
        mAddress.setGravity(Gravity.CENTER_VERTICAL);
        mAddress.setPadding(dp(20), 0, dp(20), 0);
        mAddress.setBackground(Menu.frame(this));
        mAddress.setContentDescription(getString(R.string.address));
        mAddress.setOnClickListener(v -> start(mTab.url));
        mBar.addView(mAddress, new LinearLayout.LayoutParams(0, dp(56), 1));
        mNumber = Type.body(new TextView(this), 20, 400);
        mNumber.setGravity(Gravity.CENTER);
        mBar.addView(mNumber, new LinearLayout.LayoutParams(dp(104), -1));
        icon(R.drawable.ic_reader, R.string.reader, this::reader);
        mCount = Type.body(new TextView(this), 20, 600);
        mCount.setGravity(Gravity.CENTER);
        mCount.setBackground(Menu.frame(this));
        FrameLayout count = new FrameLayout(this);
        count.addView(mCount, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
        count.setContentDescription(getString(R.string.tabs));
        count.setOnClickListener(v -> tabs());
        mBar.addView(count, new LinearLayout.LayoutParams(dp(72), -1));
        icon(org.booxaosp.ui.R.drawable.ic_more, org.booxaosp.ui.R.string.more, this::more);
        root.addView(mBar, new LinearLayout.LayoutParams(-1, dp(BAR_DP)));
        View line = new View(this);
        line.setBackgroundColor(Color.BLACK);
        root.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, Math.round(1.5f * getResources().getDisplayMetrics().density))));
        mPages = new FrameLayout(this);
        root.addView(mPages, new LinearLayout.LayoutParams(-1, 0, 1));
        mStart = new Start(this, mStore, this::go);
        mPages.addView(mStart);
        setContentView(root);
        mAgent = WebSettings.getDefaultUserAgent(this).replace("; wv", "").replaceFirst("Version/\\S+ ", "");

        for (Store.Place p : mStore.read(Store.TABS)) {
            Tab t = new Tab();
            t.url = p.url;
            t.title = p.title;
            mTabs.add(t);
        }
        String asked = state == null ? asked(getIntent()) : null;
        if (asked != null) {
            open(asked);
        } else if (mTabs.isEmpty()) {
            open("");
        } else {
            select(mTabs.get(Math.max(0, Math.min(mTabs.size() - 1, mStore.prefs.getInt("tab", 0)))));
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String asked = asked(intent);
        if (asked != null) open(asked);
    }

    /** What another app wants to see, or null. */
    private static String asked(Intent i) {
        if (Intent.ACTION_WEB_SEARCH.equals(i.getAction())) return i.getStringExtra(SearchManager.QUERY);
        String url = Intent.ACTION_VIEW.equals(i.getAction()) ? i.getDataString() : null;
        return url != null && URLUtil.isNetworkUrl(url) ? url : null;
    }

    private void icon(int icon, int name, Runnable go) {
        ImageView v = new ImageView(this);
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setImageResource(icon);
        v.setContentDescription(getString(name));
        v.setOnClickListener(x -> go.run());
        mBar.addView(v, new LinearLayout.LayoutParams(dp(72), -1));
    }

    // Tabs

    private void open(String url) {
        Tab t = mTab != null && mTab.url.isEmpty() ? mTab : new Tab(); // an empty one is used again
        if (t != mTab) mTabs.add(mTab == null ? mTabs.size() : mTabs.indexOf(mTab) + 1, t);
        select(t);
        if (!url.isEmpty()) go(url);
    }

    private void select(Tab t) {
        if (mTab != null && mTab.view != null && mTab != t) {
            mTab.view.onPause();
            mPages.removeView(mTab.view);
        }
        mTab = t;
        t.used = System.nanoTime();
        boolean again = t.view == null && !t.url.isEmpty();
        if (t.view == null) t.view = page(t);
        if (t.view.getParent() == null) mPages.addView(t.view, 0, new FrameLayout.LayoutParams(-1, -1));
        t.view.onResume();
        if (again) t.view.loadUrl(t.url);
        if (t.url.isEmpty()) start("");
        else mStart.hide();
        mCount.setText(String.valueOf(mTabs.size()));
        address();
        while (true) { // the ones not seen for longest give back their memory
            Tab old = null;
            int live = 0;
            for (Tab x : mTabs) {
                if (x.view == null) continue;
                live++;
                if (x != mTab && (old == null || x.used < old.used)) old = x;
            }
            if (live <= LIVE || old == null) break;
            forget(old);
        }
    }

    private void forget(Tab t) {
        if (t.view == null) return;
        mPages.removeView(t.view);
        t.view.destroy();
        t.view = null;
        t.reader = t.loading = false;
    }

    private void close(Tab t) {
        int at = mTabs.indexOf(t);
        forget(t);
        mTabs.remove(t);
        if (mTab != t) {
            mCount.setText(String.valueOf(mTabs.size()));
            return;
        }
        mTab = null;
        if (mTabs.isEmpty()) open("");
        else select(mTabs.get(Math.max(0, at - 1)));
    }

    private void tabs() {
        Menu m = new Menu(mPages).head(getString(R.string.tabs));
        for (Tab t : mTabs) m.add(t.url.isEmpty() ? getString(R.string.new_tab) : t.title.isEmpty() ? Start.host(t.url) : t.title, t == mTab, () -> select(t));
        m.line().add(getString(R.string.new_tab), false, () -> open(""));
        m.add(getString(R.string.close_tab), false, () -> close(mTab));
        below(m);
    }

    private void below(Menu m) {
        int[] at = new int[2];
        mPages.getLocationOnScreen(at);
        m.showLeftOf(at[0] + mPages.getWidth() - dp(8), at[1] + dp(8));
    }

    // Going somewhere

    private void start(String address) {
        mStart.show(address);
        address();
    }

    /** An address, or words to search. */
    private void go(String s) {
        mStart.hide();
        mTab.reader = false;
        mTab.view.loadUrl(address(s));
        mTab.view.requestFocus();
    }

    private String address(String s) {
        if (URLUtil.isNetworkUrl(s)) return s;
        if (s.matches("(?i)[a-z0-9\\[]([a-z0-9.\\-\\]:]*)(\\.[a-z]{2,}|\\.[0-9]{1,3}|\\])(:[0-9]+)?([/?#]\\S*)?") || s.matches("(?i)localhost(:[0-9]+)?(/\\S*)?")) {
            return "https://" + s;
        }
        return ENGINE_URLS[engine()] + Uri.encode(s);
    }

    private int engine() {
        return Math.max(0, Math.min(ENGINES.length - 1, mStore.prefs.getInt("engine", 0)));
    }

    private void back() {
        if (mFull != null) {
            mTab.view.getWebChromeClient().onHideCustomView();
        } else if (mStart.getVisibility() == View.VISIBLE && !mTab.url.isEmpty()) {
            mStart.hide();
            address();
        } else if (mTab.view.canGoBack()) {
            mTab.view.goBack();
        } else if (mTabs.size() > 1) {
            close(mTab);
        } else {
            moveTaskToBack(true);
        }
    }

    @Override
    public void onBackPressed() {
        back();
    }

    // What the bar says

    private void address() {
        if (mTab.url.isEmpty()) {
            mAddress.setText("");
        } else { // whose page it is comes first, then what it says it is
            String s = Start.host(mTab.url);
            if (!URLUtil.isHttpsUrl(mTab.url)) s += " (" + getString(R.string.insecure) + ")";
            s += "  \u00b7  " + (mTab.loading ? getString(R.string.loading) : mTab.title);
            if (!s.contentEquals(mAddress.getText())) mAddress.setText(s);
        }
        numberSoon();
    }

    /** Only when the page is still. */
    private void numberSoon() {
        mMain.removeCallbacks(mPageNumber);
        mMain.postDelayed(mPageNumber, 350);
    }

    private void pageNumber() {
        String s = "";
        if (mTab != null && mTab.view != null && !mTab.url.isEmpty() && !mTab.loading && mStart.getVisibility() != View.VISIBLE) {
            int of = mTab.view.pages();
            if (of > 1) s = getString(R.string.of, Math.min(of, mTab.view.page()), of);
        }
        if (!s.contentEquals(mNumber.getText())) mNumber.setText(s);
    }

    // Commands

    private void more() {
        WebView v = mTab.view;
        String url = mTab.url;
        Menu m = new Menu(mPages);
        if (!url.isEmpty()) {
            if (v.canGoForward()) m.add(getString(R.string.forward), false, v::goForward);
            m.add(getString(R.string.reload), false, v::reload);
            boolean kept = mStore.has(Store.BOOKMARKS, url);
            m.add(getString(kept ? R.string.forget : R.string.keep), false, () -> {
                if (kept) mStore.remove(Store.BOOKMARKS, url);
                else mStore.add(Store.BOOKMARKS, url, mTab.title);
            });
            m.add(getString(R.string.find), false, this::find);
            m.add(getString(R.string.share_page), false, () -> startActivity(Intent.createChooser(
                    new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), null)));
        }
        m.add(getString(R.string.downloads), false, this::downloads);
        m.line();
        m.add(getString(R.string.bigger), false, () -> zoom(1));
        m.add(getString(R.string.smaller), false, () -> zoom(-1));
        boolean desktop = mStore.prefs.getBoolean("desktop", false);
        m.add(getString(R.string.desktop), desktop, () -> {
            mStore.prefs.edit().putBoolean("desktop", !desktop).apply();
            for (Tab t : mTabs) if (t.view != null) settings(t.view);
            mTab.view.reload();
        });
        m.line();
        m.add(getString(R.string.engine), false, () -> {
            Menu e = new Menu(mPages).head(getString(R.string.engine));
            for (int i = 0; i < ENGINES.length; i++) {
                int n = i;
                e.add(ENGINES[i], i == engine(), () -> mStore.prefs.edit().putInt("engine", n).apply());
            }
            below(e);
        });
        m.add(getString(R.string.clear), false, () -> {
            Bar b = new Bar(this, 900);
            b.word(getString(R.string.clear_question), false, null);
            b.word(getString(org.booxaosp.ui.R.string.no), false, b.win::dismiss);
            b.word(getString(org.booxaosp.ui.R.string.delete), true, () -> {
                b.win.dismiss();
                clear();
            });
            b.show(mPages, mPages.getWidth() / 2, mPages.getHeight() / 3);
        });
        below(m);
    }

    private void downloads() {
        Menu m = new Menu(mPages).head(getString(R.string.downloads));
        List<Object[]> last = mDownloads.last(10);
        if (last.isEmpty()) m.head(getString(R.string.no_downloads));
        for (Object[] d : last) {
            boolean here = (Boolean) d[2];
            m.add(here ? (String) d[1] : d[1] + " (" + getString(R.string.coming) + ")", false, () -> {
                if (here) openFile((Long) d[0], (String) d[1]);
            });
        }
        m.line().add(getString(R.string.all_files), false, () -> {
            try {
                startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS));
            } catch (ActivityNotFoundException e) {
                say(R.string.no_app);
            }
        });
        below(m);
    }

    private void downloaded(long id, String name) {
        if (isFinishing() || mPages.getWindowToken() == null) return;
        Bar b = new Bar(this, 1000);
        b.word(getString(R.string.downloaded, name), false, null);
        b.word(getString(org.booxaosp.ui.R.string.no), false, b.win::dismiss);
        b.word(getString(R.string.open), true, () -> {
            b.win.dismiss();
            openFile(id, name);
        });
        b.show(mPages, mPages.getWidth() / 2, mPages.getHeight() * 3 / 4);
    }

    private void openFile(long id, String name) {
        if (!mDownloads.open(id, name)) say(R.string.no_app_file);
    }

    private void clear() {
        mStore.write(Store.LAST, Collections.emptyList());
        CookieManager.getInstance().removeAllCookies(null);
        WebStorage.getInstance().deleteAllData();
        for (Tab t : mTabs) {
            if (t.view == null) continue;
            t.view.clearCache(true);
            t.view.clearHistory();
            t.view.clearFormData();
        }
        if (mStart.getVisibility() == View.VISIBLE) mStart.show("");
        say(R.string.cleared);
    }

    private void zoom(int way) {
        int now = Math.max(80, Math.min(240, mStore.prefs.getInt("text", 120) + 20 * way));
        mStore.prefs.edit().putInt("text", now).apply();
        for (Tab t : mTabs) if (t.view != null) t.view.getSettings().setTextZoom(now);
        Toast.makeText(this, getString(R.string.text, now), Toast.LENGTH_SHORT).show();
        numberSoon();
    }

    private void find() {
        WebView v = mTab.view;
        Bar b = Bar.search(mPages, "", getString(R.string.find), mPages.getWidth() / 2, dp(BAR_DP), v::findAllAsync);
        b.icon(org.booxaosp.ui.R.drawable.ic_back, org.booxaosp.ui.R.string.previous_page, () -> v.findNext(false));
        b.icon(org.booxaosp.ui.R.drawable.ic_forward, org.booxaosp.ui.R.string.next_page, () -> v.findNext(true));
        b.win.setOnDismissListener(v::clearMatches);
    }

    /** Only the article, in our type; the same button, or going back, returns to the page. */
    private void reader() {
        Tab t = mTab;
        if (t.url.isEmpty() || mStart.getVisibility() == View.VISIBLE) return;
        if (t.reader) {
            t.view.goBack();
            return;
        }
        String url = t.url;
        t.view.evaluateJavascript(raw(R.raw.reader), value -> {
            String page = null;
            try {
                Object o = new JSONTokener(value == null ? "null" : value).nextValue();
                if (o instanceof String) page = (String) o;
            } catch (JSONException e) {
                // as if there were no article
            }
            if (page == null) {
                say(R.string.no_text);
            } else if (t.view != null && url.equals(t.url)) {
                t.reader = true;
                t.view.loadDataWithBaseURL(url, page, "text/html", "utf-8", url);
            }
        });
    }

    private String raw(int id) {
        try (InputStream in = getResources().openRawResource(id)) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] some = new byte[8192];
            for (int n; (n = in.read(some)) > 0; ) all.write(some, 0, n);
            return new String(all.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // The page

    private void settings(WebView v) {
        WebSettings s = v.getSettings();
        boolean desktop = mStore.prefs.getBoolean("desktop", false);
        s.setUserAgentString(desktop ? mAgent.replaceFirst("\\(Linux; Android[^)]*\\)", "(X11; Linux x86_64)") : mAgent);
        s.setTextZoom(mStore.prefs.getInt("text", 120));
    }

    private PageView page(Tab t) {
        PageView v = new PageView(this, this::numberSoon);
        WebSettings s = v.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        settings(v);
        CookieManager.getInstance().setAcceptThirdPartyCookies(v, false);
        v.setWebViewClient(new Client(t));
        v.setWebChromeClient(new Chrome(t));
        v.setDownloadListener((url, agent, disposition, type, size) -> {
            mDownloads.get(url, agent, disposition, type, t.url);
            if (t.url.isEmpty() && mTabs.size() > 1) close(t); // it was opened only for this
        });
        v.setOnLongClickListener(x -> held(v));
        return v;
    }

    /** A link or a picture held down. Text is selected as usual. */
    private boolean held(PageView v) {
        WebView.HitTestResult hit = v.getHitTestResult();
        int type = hit.getType();
        String image = type == WebView.HitTestResult.IMAGE_TYPE || type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE ? hit.getExtra() : null;
        boolean link = type == WebView.HitTestResult.SRC_ANCHOR_TYPE || type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE;
        if (image == null && !link) return false;
        Message where = new Handler(Looper.getMainLooper(), m -> {
            String url = m.getData().getString("url");
            Menu menu = new Menu(mPages);
            if (link && url != null && URLUtil.isNetworkUrl(url)) {
                menu.head(url);
                menu.add(getString(R.string.open_other), false, () -> open(url));
                menu.add(getString(R.string.copy), false, () -> {
                    getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("", url));
                    say(R.string.copied);
                });
                menu.add(getString(R.string.download), false, () -> mDownloads.get(url, mAgent, null, null, mTab.url));
            }
            if (image != null) menu.add(getString(R.string.download_image), false, () -> mDownloads.get(image, mAgent, null, null, mTab.url));
            menu.show(mPages.getWidth() / 2 - dp(Menu.WIDE_DP) / 2, mPages.getHeight() / 3);
            return true;
        }).obtainMessage();
        v.requestFocusNodeHref(where);
        return true;
    }

    private final class Client extends WebViewClient {
        private final Tab mOf;

        Client(Tab t) {
            mOf = t;
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            String url = r.getUrl().toString();
            if (URLUtil.isNetworkUrl(url) || url.startsWith("about:")) return false;
            if (r.isForMainFrame() && r.hasGesture()) other(url);
            return true;
        }

        /** Links for other apps. A page cannot choose which part of an app to open. */
        private void other(String url) {
            try {
                Intent i = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
                String instead = i.getStringExtra("browser_fallback_url");
                String scheme = i.getScheme();
                if (scheme == null || scheme.equals("file") || scheme.equals("content") || scheme.equals("javascript")) return;
                Intent clean = new Intent(Intent.ACTION_VIEW, i.getData()).addCategory(Intent.CATEGORY_BROWSABLE)
                        .setPackage(i.getPackage()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if ("mailto".equals(scheme)) clean.setAction(Intent.ACTION_SENDTO).removeCategory(Intent.CATEGORY_BROWSABLE);
                try {
                    startActivity(clean);
                } catch (ActivityNotFoundException | SecurityException e) {
                    if (instead != null && URLUtil.isNetworkUrl(instead)) mOf.view.loadUrl(instead);
                    else say(R.string.no_app);
                }
            } catch (URISyntaxException e) {
                say(R.string.no_app);
            }
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            if (!FONT.equals(r.getUrl().toString())) return null;
            return new WebResourceResponse("font/ttf", null, 200, "OK", Collections.singletonMap("Access-Control-Allow-Origin", "*"),
                    getResources().openRawResource(org.booxaosp.ui.R.font.atkinson));
        }

        @Override
        public void onPageStarted(WebView v, String url, Bitmap icon) {
            mOf.loading = true;
            seen(url, "");
        }

        @Override
        public void onPageCommitVisible(WebView v, String url) {
            v.evaluateJavascript(STILL, null);
        }

        @Override
        public void onPageFinished(WebView v, String url) {
            v.evaluateJavascript(STILL, null);
            v.evaluateJavascript("!!document.querySelector('meta[content*=\"font.booxaosp.invalid\"]')", is -> mOf.reader = "true".equals(is));
            mOf.loading = false;
            seen(url, v.getTitle());
            if (URLUtil.isNetworkUrl(url)) mStore.add(Store.LAST, url, v.getTitle());
        }

        /** Also when the page changes its address by itself. */
        @Override
        public void doUpdateVisitedHistory(WebView v, String url, boolean again) {
            seen(url, v.getTitle());
        }

        private void seen(String url, String title) {
            if (URLUtil.isNetworkUrl(url)) {
                mOf.url = url;
                mOf.title = title == null || title.equals(url) ? "" : title;
            }
            if (mOf == mTab) address();
        }

        @Override
        public void onReceivedSslError(WebView v, SslErrorHandler h, SslError e) {
            h.cancel();
            if (e.getUrl() != null && e.getUrl().equals(v.getUrl())) say(R.string.bad_certificate);
        }

        /** Out of memory, or a page that broke it: that tab is loaded again when it is looked at. */
        @Override
        public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            forget(mOf);
            if (mOf == mTab) mMain.post(() -> {
                if (mOf == mTab) open("");
            });
            return true;
        }
    }

    private final class Chrome extends WebChromeClient {
        private final Tab mOf;
        private CustomViewCallback mClosed;

        Chrome(Tab t) {
            mOf = t;
        }

        @Override
        public void onReceivedTitle(WebView v, String title) {
            mOf.title = title == null ? "" : title;
            if (mOf == mTab && !mOf.loading) address();
        }

        /** Another window is another tab, if somebody touched for it. */
        @Override
        public boolean onCreateWindow(WebView v, boolean dialog, boolean touched, Message result) {
            if (!touched) return false;
            Tab t = new Tab();
            mTabs.add(mTabs.indexOf(mOf) + 1, t);
            select(t);
            mStart.hide();
            ((WebView.WebViewTransport) result.obj).setWebView(t.view);
            result.sendToTarget();
            return true;
        }

        @Override
        public void onCloseWindow(WebView v) {
            if (mTabs.contains(mOf)) close(mOf);
        }

        @Override
        public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> to, FileChooserParams p) {
            if (mFile != null) mFile.onReceiveValue(null);
            mFile = to;
            try {
                startActivityForResult(p.createIntent(), FILE);
            } catch (ActivityNotFoundException e) {
                mFile = null;
                return false;
            }
            return true;
        }

        @Override
        public void onShowCustomView(View view, CustomViewCallback closed) {
            mFull = view;
            mClosed = closed;
            view.setBackgroundColor(Color.BLACK);
            ((ViewGroup) getWindow().getDecorView()).addView(view, new FrameLayout.LayoutParams(-1, -1));
        }

        @Override
        public void onHideCustomView() {
            if (mFull == null) return;
            ((ViewGroup) getWindow().getDecorView()).removeView(mFull);
            mFull = null;
            if (mClosed != null) mClosed.onCustomViewHidden();
            mClosed = null;
        }
    }

    @Override
    protected void onActivityResult(int what, int result, Intent data) {
        if (what != FILE || mFile == null) return;
        mFile.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data));
        mFile = null;
    }

    // Coming and going

    @Override
    protected void onResume() {
        super.onResume();
        mDownloads.looking = true;
        if (mTab != null && mTab.view != null) mTab.view.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        mDownloads.looking = false;
        if (mTab != null && mTab.view != null) mTab.view.onPause();
        List<Store.Place> open = new ArrayList<>();
        int at = 0;
        for (Tab t : mTabs) {
            if (t.url.isEmpty()) continue;
            if (t == mTab) at = open.size();
            open.add(new Store.Place(t.url, t.title));
        }
        mStore.write(Store.TABS, open);
        mStore.prefs.edit().putInt("tab", at).apply();
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onDestroy() {
        mDownloads.close();
        mMain.removeCallbacksAndMessages(null);
        for (Tab t : mTabs) forget(t);
        super.onDestroy();
    }

    private void say(int what) {
        Toast.makeText(this, what, Toast.LENGTH_LONG).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
