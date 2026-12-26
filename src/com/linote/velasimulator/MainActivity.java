package com.linote.velasimulator;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.ViewOutlineProvider;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class MainActivity extends Activity {
    static class Model {
        String name; int w; int h; boolean round;
        Model(String n, int w, int h, boolean r) { name = n; this.w = w; this.h = h; round = r; }
    }
    static final Model[] MODELS = {
        new Model("小米手环 9/10 Pro", 336, 480, false),
        new Model("小米手环 9/10 窄屏", 192, 490, false),
        new Model("Watch S3/S4/S5 圆屏", 466, 466, true),
        new Model("Redmi Watch 宽屏", 432, 514, false),
    };
    static class AppInfo {
        String name = "", pkg = "", version = "", entry = "", iconPath = "", rpkPath = "";
        int files = 0; long size = 0; String pages = "";
        int designWidth = 336; String manifestJson = "";
    }

    LinearLayout bandBox, contentBox, modelRow;
    TextView statusTv, logTv, titleTv;
    ScrollView logScroll;
    boolean logPinnedToBottom = true;
    FrameLayout bandFrame;
    int modelIdx = 0;
    String screen = "home";
    AppInfo current = null;
    List<AppInfo> apps = new ArrayList<>();
    int counter = 0, heart = 72, steps = 3286;
    Handler handler = new Handler(Looper.getMainLooper());
    WebView webView;
    AppInfo runningApp = null;
    volatile java.util.Map<String, byte[]> runningFiles = new java.util.concurrent.ConcurrentHashMap<>();
    Runnable ticker;

    int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    // AirSIM MIUI dark palette (airsim-views-restyle Ui.java / colors.xml):
    // BG #000000, SURFACE #1C1C1E, SURFACE_HIGH #2C2C2E, BORDER #38383A,
    // TEXT #FFFFFF, MUTED #AEAEB2, ACCENT #0079FF, BLUE #0A84FF.
    static final int C_BG = 0xFF000000, C_CARD = 0xFF1C1C1E, C_CARD2 = 0xFF2C2C2E;
    static final int C_STROKE = 0xFF38383A, C_TEAL = 0xFF0079FF, C_TEAL_D = 0xFF38383A;
    static final int C_TEXT = 0xFFFFFFFF, C_SUB = 0xFFAEAEB2, C_DARK = 0xFFFFFFFF;
    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(bg(C_CARD, 20, C_STROKE, 1));
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }
    SharedPreferences prefs() { return getSharedPreferences("sim", MODE_PRIVATE); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        modelIdx = prefs().getInt("model", 0);
        loadApps();
        buildUi();
        showHome();
        ticker = new Runnable() {
            public void run() {
                updateStatus();
                if (screen.equals("home") || screen.equals("demo")) refreshClock();
                handler.postDelayed(this, 1000);
            }
        };
        handler.post(ticker);
        Intent it = getIntent();
        if (it != null && Intent.ACTION_VIEW.equals(it.getAction()) && it.getData() != null) {
            importRpk(it.getData());
        }
    }
    @Override protected void onDestroy() { handler.removeCallbacks(ticker); super.onDestroy(); }

    GradientDrawable bg(int color, float radius, int strokeColor, int strokeW) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(radius));
        if (strokeW > 0) g.setStroke(dp(strokeW), strokeColor);
        return g;
    }
    TextView tv(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    Button btn(String s, View.OnClickListener l) { return btn(s, l, false); }
    Button btn(String s, View.OnClickListener l, boolean primary) {
        Button b = new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextSize(14);
        // Single line, no font padding: a wrapping label ("9/10 Pro",
        // "导入 .rpk 安装") used to grow taller than its row neighbours.
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setIncludeFontPadding(false);
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(dp(6), 0, dp(6), 0);
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(l);
        b.setBackground(bg(primary ? C_TEAL : C_CARD2, 14, primary ? C_TEAL : C_STROKE, 1));
        b.setTextColor(primary ? C_DARK : C_TEXT);
        if (primary) b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setMinHeight(dp(48));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(4); lp.bottomMargin = dp(4);
        b.setLayoutParams(lp);
        return b;
    }

    LinearLayout.LayoutParams rowLp() {
        // Fixed height: every button in a row is exactly the same height,
        // whatever its label length.
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1);
        lp.leftMargin = dp(3); lp.rightMargin = dp(3);
        lp.topMargin = dp(4); lp.bottomMargin = dp(4);
        return lp;
    }
    void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(C_BG);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(14), dp(14), dp(20));
        root.setBackgroundColor(C_BG);
        scroll.addView(root);
        // targetSdk 35 edge-to-edge: keep shell below the phone status bar
        getWindow().setStatusBarColor(C_BG);
        getWindow().setNavigationBarColor(C_BG);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                top = insets.getInsets(WindowInsets.Type.statusBars()).top;
                bottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
            }
            root.setPadding(dp(14), dp(14) + top, dp(14), dp(20) + bottom);
            return insets;
        });

        LinearLayout head = card();
        ((LinearLayout.LayoutParams) head.getLayoutParams()).topMargin = 0;
        titleTv = tv("Vela 手环模拟器", 22, C_TEXT, true);
        head.addView(titleTv);
        TextView sub = tv("手机模拟手环 · 导入 .rpk 安装到模拟器测试", 13, C_SUB, false);
        sub.setPadding(0, dp(4), 0, 0);
        head.addView(sub);
        root.addView(head);

        LinearLayout modelCard = card();
        TextView modelLabel = tv("选择型号", 14, C_TEXT, true);
        modelLabel.setPadding(0, 0, 0, dp(8));
        modelCard.addView(modelLabel);
        modelRow = new LinearLayout(this);
        modelRow.setOrientation(LinearLayout.HORIZONTAL);
        modelCard.addView(modelRow);
        root.addView(modelCard);
        buildModelRow();

        // band frame
        bandFrame = new FrameLayout(this);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(dp(320), dp(457));
        flp.gravity = Gravity.CENTER_HORIZONTAL;
        flp.topMargin = dp(12); flp.bottomMargin = dp(12);
        bandFrame.setLayoutParams(flp);
        bandBox = new LinearLayout(this);
        bandBox.setOrientation(LinearLayout.VERTICAL);
        bandBox.setPadding(dp(10), dp(8), dp(10), dp(10));
        bandFrame.addView(bandBox, new FrameLayout.LayoutParams(-1, -1));
        statusTv = tv("", 12, Color.parseColor("#CBD5E1"), false);
        statusTv.setGravity(Gravity.CENTER);
        bandBox.addView(statusTv);
        ScrollView bandScroll = new ScrollView(this);
        bandScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        bandScroll.setOnTouchListener((v, e) -> {
            v.getParent().requestDisallowInterceptTouchEvent(true);
            return false;
        });
        contentBox = new LinearLayout(this);
        contentBox.setOrientation(LinearLayout.VERTICAL);
        bandScroll.addView(contentBox);
        bandBox.addView(bandScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(bandFrame);
        webView = new WebView(this);
        webView.setVisibility(View.GONE);
        webView.setBackgroundColor(Color.BLACK);
        // Ghosting fix: a hardware-accelerated WebView nested in the shell
        // ScrollView smears old tiles over new content while scrolling /
        // switching pages. Software raster of this small viewport is cheap
        // and always repaints a single clean layer.
        webView.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setVerticalScrollBarEnabled(false);
        webView.setHorizontalScrollBarEnabled(false);
        webView.setNestedScrollingEnabled(false);
        // Gestures on the simulated screen belong to the app, not the shell:
        // stop the outer ScrollView intercepting drags (shell+app scrolling
        // together was the visible double-image during scroll).
        webView.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN
                    || e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
            }
            return false;
        });
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        ws.setSupportZoom(false);
        ws.setTextZoom(100);
        webView.addJavascriptInterface(new SimBridge(), "AndroidSim");
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                return intercept(req.getUrl());
            }
        });
        bandFrame.addView(webView, new FrameLayout.LayoutParams(-1, -1));
        applyModel();

        LinearLayout actions = card();
        LinearLayout row1 = new LinearLayout(this);
        Button importBtn = btn("导入 .rpk", v -> pickFile(), true);
        importBtn.setTextSize(13);
        row1.addView(importBtn, rowLp());
        Button demoBtn = btn("测试应用", v -> showDemo()); demoBtn.setTextSize(13);
        row1.addView(demoBtn, rowLp());
        Button selfBtn = btn("运行自检", v -> runSelfTest()); selfBtn.setTextSize(13);
        row1.addView(selfBtn, rowLp());
        actions.addView(row1);
        LinearLayout row2 = new LinearLayout(this);
        Button homeBtn = btn("主页", v -> showHome()); homeBtn.setTextSize(13);
        row2.addView(homeBtn, rowLp());
        Button backBtn = btn("返回", v -> goBack()); backBtn.setTextSize(13);
        row2.addView(backBtn, rowLp());
        Button vibBtn = btn("震动测试", v -> vibrate(200)); vibBtn.setTextSize(13);
        row2.addView(vibBtn, rowLp());
        actions.addView(row2);
        root.addView(actions);

        LinearLayout logCard = card();
        // bordered log panel: clearer teal outline so the log area reads as its own box
        logCard.setBackground(bg(C_CARD, 20, C_TEAL_D, 2));
        LinearLayout logHead = new LinearLayout(this);
        logHead.setOrientation(LinearLayout.HORIZONTAL);
        logHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView logLabel = tv("日志", 13, C_TEAL, true);
        logHead.addView(logLabel, new LinearLayout.LayoutParams(0, -2, 1));
        Button exportBtn = btn("导出日志", v -> exportLog());
        exportBtn.setTextSize(12); exportBtn.setMinHeight(dp(40));
        logHead.addView(exportBtn, new LinearLayout.LayoutParams(-2, dp(40)));
        Button shareBtn = btn("分享", v -> shareLog());
        shareBtn.setTextSize(12); shareBtn.setMinHeight(dp(40));
        LinearLayout.LayoutParams shareLp = new LinearLayout.LayoutParams(-2, dp(40));
        shareLp.leftMargin = dp(6);
        logHead.addView(shareBtn, shareLp);
        logCard.addView(logHead);
        // scrollable log viewport with visible scrollbar
        logScroll = new ScrollView(this);
        logScroll.setVerticalScrollBarEnabled(true);
        logScroll.setScrollbarFadingEnabled(false);
        logScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        logScroll.setOnTouchListener((v, e) -> {
            v.getParent().requestDisallowInterceptTouchEvent(true);
            return false;
        });
        logScroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            View child = logScroll.getChildAt(0);
            if (child == null) return;
            int max = child.getHeight() - logScroll.getHeight();
            // pinned only while at (or near) the bottom; scrolling up to
            // read history must not be yanked back by new log lines
            logPinnedToBottom = max <= 0 || y >= max - dp(24);
        });
        logTv = tv("", 12, C_SUB, false);
        logTv.setPadding(0, dp(6), dp(6), dp(6));
        logScroll.addView(logTv);
        LinearLayout.LayoutParams logLp = new LinearLayout.LayoutParams(-1, dp(170));
        logLp.topMargin = dp(6);
        logCard.addView(logScroll, logLp);
        root.addView(logCard);
        setContentView(scroll);
        log("模拟器已启动，型号：" + MODELS[modelIdx].name + " " + MODELS[modelIdx].w + "×" + MODELS[modelIdx].h);
    }

    void buildModelRow() {
        modelRow.removeAllViews();
        String[] shortNames = {"9/10Pro", "窄屏", "圆屏", "宽屏"};
        for (int i = 0; i < MODELS.length; i++) {
            final int idx = i;
            Button b = btn(shortNames[i], v -> {
                modelIdx = idx;
                prefs().edit().putInt("model", idx).apply();
                buildModelRow(); applyModel();
                if (runningApp != null) launchApp(runningApp); else showHome();
                log("切换型号：" + MODELS[idx].name + " " + MODELS[idx].w + "×" + MODELS[idx].h);
            });
            b.setTextSize(12);
            if (i == modelIdx) {
                b.setBackground(bg(C_TEAL, 12, C_TEAL, 1));
                b.setTextColor(C_DARK);
                b.setTypeface(Typeface.DEFAULT_BOLD);
            }
            modelRow.addView(b, rowLp());
        }
    }

    void applyModel() {
        Model m = MODELS[modelIdx];
        int maxW = dp(330), maxH = dp(470);
        float scale = Math.min((float) maxW / m.w, (float) maxH / m.h);
        int bw = (int) (m.w * scale), bh = (int) (m.h * scale);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) bandFrame.getLayoutParams();
        lp.width = bw; lp.height = bh;
        bandFrame.setLayoutParams(lp);
        float radius = m.round ? Math.min(bw, bh) / 2f / getResources().getDisplayMetrics().density : 34;
        bandBox.setBackground(bg(Color.BLACK, radius, C_STROKE, 2));
        int pad = m.round ? dp(34) : dp(10);
        bandBox.setPadding(pad, m.round ? dp(26) : dp(8), pad, m.round ? dp(26) : dp(10));
        titleTv.setText("Vela 手环模拟器 · " + m.w + "×" + m.h);
        updateStatus();
    }

    void updateStatus() {
        if (statusTv == null) return;
        String t = new SimpleDateFormat("HH:mm", Locale.CHINA).format(new Date());
        statusTv.setText(t + "   " + MODELS[modelIdx].name + "   电量 86%");
    }
    void refreshClock() {
        TextView c = contentBox.findViewWithTag("clock");
        if (c != null) c.setText(new SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(new Date()));
    }
    void log(String s) {
        if (logTv == null) return;
        String t = new SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(new Date());
        String text = logTv.getText() + t + " " + s + "\n";
        if (text.length() > 60000) text = text.substring(text.length() - 60000);
        logTv.setText(text);
        if (logPinnedToBottom && logScroll != null) {
            logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
        }
    }
    String logExportText() {
        String t = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
        return "Vela 手环模拟器日志\n导出时间：" + t + "\n型号：" + MODELS[modelIdx].name
                + " " + MODELS[modelIdx].w + "×" + MODELS[modelIdx].h + "\n\n"
                + (logTv == null ? "" : logTv.getText());
    }
    void exportLog() {
        Intent it = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        it.setType("text/plain");
        it.addCategory(Intent.CATEGORY_OPENABLE);
        String name = "vela-simulator-log-"
                + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(new Date()) + ".txt";
        it.putExtra(Intent.EXTRA_TITLE, name);
        try { startActivityForResult(it, 43); }
        catch (Exception e) { shareLog(); }
    }
    void shareLog() {
        Intent it = new Intent(Intent.ACTION_SEND);
        it.setType("text/plain");
        it.putExtra(Intent.EXTRA_SUBJECT, "Vela 手环模拟器日志");
        it.putExtra(Intent.EXTRA_TEXT, logExportText());
        startActivity(Intent.createChooser(it, "分享日志"));
    }
    void vibrate(long ms) {
        Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (v != null && v.hasVibrator()) v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
    }

    void showHome() {
        screen = "home"; current = null; runningApp = null;
        if (webView != null) { webView.setVisibility(View.GONE); webView.loadUrl("about:blank"); }
        if (bandBox != null) bandBox.setVisibility(View.VISIBLE);
        contentBox.removeAllViews();
        TextView clock = tv("", 34, Color.WHITE, true);
        clock.setTag("clock"); clock.setGravity(Gravity.CENTER);
        contentBox.addView(clock);
        TextView date = tv(new SimpleDateFormat("MM月dd日 EEEE", Locale.CHINA).format(new Date()), 13, Color.parseColor("#94A3B8"), false);
        date.setGravity(Gravity.CENTER);
        contentBox.addView(date);
        TextView health = tv("心率 " + heart + " bpm   步数 " + steps, 13, Color.parseColor("#30D158"), false);
        health.setGravity(Gravity.CENTER); health.setPadding(0, dp(4), 0, dp(10));
        contentBox.addView(health);

        int cols = MODELS[modelIdx].w < 250 ? 2 : 3;
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(cols);
        grid.setAlignmentMode(GridLayout.ALIGN_BOUNDS);
        grid.addView(appCell(null, "测试应用", v -> showDemo()));
        grid.addView(appCell(null, "自检", v -> runSelfTest()));
        for (AppInfo a : apps) { View cell = appCell(a, a.name, v -> launchApp(a)); cell.setOnLongClickListener(v -> { showApp(a); return true; }); grid.addView(cell); }
        contentBox.addView(grid);
        if (apps.isEmpty()) {
            TextView hint = tv("\n还没有导入应用\n点下方「导入 .rpk 安装」\n装好后点图标直接打开界面\n长按图标看信息/卸载", 13, Color.parseColor("#64748B"), false);
            hint.setGravity(Gravity.CENTER);
            contentBox.addView(hint);
        }
        refreshClock();
    }

    View appCell(AppInfo a, String name, View.OnClickListener l) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(4), dp(8), dp(4), dp(8));
        cell.setOnClickListener(l);
        // One uniform circular container for every app: built-in letter
        // icons and imported rpk icons alike get the same size, the same
        // deep-teal disc and the same teal ring, so a row of icons shares
        // one baseline instead of each icon floating at its own size.
        int sz = dp(56);
        FrameLayout f = new FrameLayout(this);
        f.setBackground(bg(Color.parseColor("#2C2C2E"), 28, Color.parseColor("#0079FF"), 1));
        Bitmap bmp = null;
        if (a != null && !a.iconPath.isEmpty()) bmp = BitmapFactory.decodeFile(a.iconPath);
        if (bmp != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(bmp);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setOval(0, 0, view.getWidth(), view.getHeight());
                }
            });
            f.addView(iv, new FrameLayout.LayoutParams(sz, sz));
            // ring on top so imported icons match the built-in disc outline
            View ring = new View(this);
            ring.setBackground(bg(Color.TRANSPARENT, 28, Color.parseColor("#0079FF"), 1));
            f.addView(ring, new FrameLayout.LayoutParams(sz, sz));
        } else {
            TextView letter = tv(name.isEmpty() ? "?" : name.substring(0, 1), 20,
                    Color.parseColor("#0A84FF"), true);
            letter.setGravity(Gravity.CENTER);
            letter.setIncludeFontPadding(false);
            f.addView(letter, new FrameLayout.LayoutParams(sz, sz));
        }
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(sz, sz);
        flp.gravity = Gravity.CENTER_HORIZONTAL;
        cell.addView(f, flp);
        // Fixed-height single-line title: every name sits on one baseline.
        TextView n = tv(name, 12, Color.WHITE, false);
        n.setGravity(Gravity.CENTER);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setIncludeFontPadding(false);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, dp(18));
        nlp.topMargin = dp(6);
        cell.addView(n, nlp);
        GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
        glp.width = 0; glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        cell.setLayoutParams(glp);
        return cell;
    }

    void showDemo() {
        screen = "demo";
        contentBox.removeAllViews();
        TextView t = tv("测试应用", 22, Color.WHITE, true); t.setGravity(Gravity.CENTER);
        contentBox.addView(t);
        TextView clock = tv("", 28, Color.parseColor("#30D158"), true);
        clock.setTag("clock"); clock.setGravity(Gravity.CENTER);
        contentBox.addView(clock);
        final TextView info = tv("", 15, Color.WHITE, false);
        info.setGravity(Gravity.CENTER); info.setPadding(0, dp(10), 0, dp(10));
        contentBox.addView(info);
        Runnable upd = () -> info.setText("点击计数：" + counter + "\n心率：" + heart + " bpm\n步数：" + steps);
        upd.run();
        Button tap = btn("点我 +1", v -> { counter++; steps++; vibrate(30); upd.run(); });
        contentBox.addView(tap);
        Button hr = btn("模拟心率变化", v -> { heart = 62 + new Random().nextInt(38); upd.run(); });
        contentBox.addView(hr);
        Button vb = btn("震动 300ms", v -> vibrate(300));
        contentBox.addView(vb);
        Button back = btn("返回主页", v -> showHome());
        contentBox.addView(back);
        refreshClock();
        log("测试应用已在模拟手环打开");
    }

    void showApp(AppInfo a) {
        screen = "app"; current = a;
        contentBox.removeAllViews();
        if (!a.iconPath.isEmpty()) {
            Bitmap bmp = BitmapFactory.decodeFile(a.iconPath);
            if (bmp != null) {
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(bmp);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(72), dp(72));
                lp.gravity = Gravity.CENTER_HORIZONTAL;
                contentBox.addView(iv, lp);
            }
        }
        TextView t = tv(a.name, 20, Color.WHITE, true); t.setGravity(Gravity.CENTER);
        contentBox.addView(t);
        String info = "包名：" + a.pkg + "\n版本：" + a.version + "\n入口：" + a.entry
            + "\n文件数：" + a.files + "  大小：" + (a.size / 1024) + " KB"
            + "\n页面：" + (a.pages.isEmpty() ? "（无）" : a.pages)
            + "\n\n点图标或下方按钮直接打开界面。\n模拟器会执行快应用页面 JS 并渲染；\n互联/健康等真机能力为模拟桩。";
        TextView iv2 = tv(info, 13, Color.parseColor("#CBD5E1"), false);
        iv2.setPadding(0, dp(8), 0, dp(8));
        contentBox.addView(iv2);
        contentBox.addView(btn("打开快应用界面", v -> launchApp(a)));
        contentBox.addView(btn("卸载此应用", v -> {
            new File(a.rpkPath).delete();
            deleteTree(unpackedDir(a));
            if (!a.iconPath.isEmpty()) new File(a.iconPath).delete();
            apps.remove(a); saveApps(); showHome();
            log("已卸载：" + a.name);
        }));
        contentBox.addView(btn("返回主页", v -> showHome()));
    }

    void pickFile() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.setType("*/*");
        it.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(it, 42);
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 42 && res == RESULT_OK && data != null && data.getData() != null) importRpk(data.getData());
        if (req == 43 && res == RESULT_OK && data != null && data.getData() != null) {
            try (java.io.OutputStream out = getContentResolver().openOutputStream(data.getData())) {
                out.write(logExportText().getBytes(StandardCharsets.UTF_8));
                Toast.makeText(this, "日志已导出", Toast.LENGTH_SHORT).show();
                log("日志已导出到所选文件");
            } catch (Exception e) {
                Toast.makeText(this, "导出失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    void importRpk(Uri uri) {
        new Thread(() -> {
            try {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    byte[] buf = new byte[8192]; int n;
                    while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                }
                byte[] data = bos.toByteArray();
                AppInfo a = parseRpk(data);
                File dir = new File(getFilesDir(), "apps"); dir.mkdirs();
                File rpk = new File(dir, a.pkg + ".rpk");
                try (FileOutputStream fos = new FileOutputStream(rpk)) { fos.write(data); }
                a.rpkPath = rpk.getAbsolutePath();
                unpackRpk(data, a);
                byte[] icon = extractIcon(data, a);
                if (icon != null) {
                    File ic = new File(dir, a.pkg + ".png");
                    try (FileOutputStream fos = new FileOutputStream(ic)) { fos.write(icon); }
                    a.iconPath = ic.getAbsolutePath();
                }
                runOnUiThread(() -> {
                    apps.removeIf(x -> x.pkg.equals(a.pkg));
                    apps.add(a); saveApps(); vibrate(120); launchApp(a);
                    log("安装成功：" + a.name + " " + a.version + "（" + a.files + " 文件）");
                    Toast.makeText(this, "已安装到模拟手环：" + a.name, Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> { log("导入失败：" + e.getMessage()); Toast.makeText(this, "导入失败：" + e.getMessage(), Toast.LENGTH_LONG).show(); });
            }
        }).start();
    }

    AppInfo parseRpk(byte[] data) throws Exception {
        AppInfo a = new AppInfo();
        a.size = data.length;
        String manifest = null;
        List<String> pages = new ArrayList<>();
        try (ZipInputStream zis = new ZipInputStream(new java.io.ByteArrayInputStream(data))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                a.files++;
                String n = e.getName();
                if (n.equals("manifest.json")) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096]; int r;
                    while ((r = zis.read(buf)) > 0) bos.write(buf, 0, r);
                    manifest = bos.toString("UTF-8");
                } else if (n.startsWith("pages/") && n.endsWith(".js")) {
                    pages.add(n);
                }
            }
        }
        if (manifest == null) throw new Exception("不是有效的 .rpk（无 manifest.json）");
        JSONObject j = new JSONObject(manifest);
        a.name = j.optString("name", "未命名应用");
        a.pkg = j.optString("package", "unknown.pkg");
        a.version = j.optString("versionName", j.optString("version", ""));
        JSONObject router = j.optJSONObject("router");
        if (router != null) a.entry = router.optString("entry", "");
        a.manifestJson = manifest;
        JSONObject cfg = j.optJSONObject("config");
        if (cfg != null) a.designWidth = cfg.optInt("designWidth", 336);
        a.pages = String.join(", ", pages);
        return a;
    }

    byte[] extractIcon(byte[] data, AppInfo a) {
        try {
            String iconName = null;
            try (ZipInputStream zis = new ZipInputStream(new java.io.ByteArrayInputStream(data))) {
                ZipEntry e;
                while ((e = zis.getNextEntry()) != null) {
                    if (e.getName().equals("manifest.json")) {
                        ByteArrayOutputStream bos = new ByteArrayOutputStream();
                        byte[] buf = new byte[4096]; int r;
                        while ((r = zis.read(buf)) > 0) bos.write(buf, 0, r);
                        JSONObject j = new JSONObject(bos.toString("UTF-8"));
                        iconName = j.optString("icon", null);
                        break;
                    }
                }
            }
            List<String> cands = new ArrayList<>();
            if (iconName != null) { cands.add(iconName); cands.add(iconName.replaceFirst("^/", "")); }
            cands.add("common/logo.png"); cands.add("common/icon.png"); cands.add("logo.png"); cands.add("icon.png");
            try (ZipInputStream zis = new ZipInputStream(new java.io.ByteArrayInputStream(data))) {
                ZipEntry e;
                while ((e = zis.getNextEntry()) != null) {
                    if (cands.contains(e.getName())) {
                        ByteArrayOutputStream bos = new ByteArrayOutputStream();
                        byte[] buf = new byte[4096]; int r;
                        while ((r = zis.read(buf)) > 0) bos.write(buf, 0, r);
                        return bos.toByteArray();
                    }
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    void runSelfTest() {
        screen = "test";
        contentBox.removeAllViews();
        TextView t = tv("自检", 20, Color.WHITE, true); t.setGravity(Gravity.CENTER);
        contentBox.addView(t);
        StringBuilder sb = new StringBuilder();
        sb.append(check("型号", MODELS[modelIdx].name + " " + MODELS[modelIdx].w + "×" + MODELS[modelIdx].h));
        // storage
        try {
            File f = new File(getFilesDir(), "selftest.txt");
            try (FileOutputStream fos = new FileOutputStream(f)) { fos.write("ok".getBytes("UTF-8")); }
            sb.append(check("存储读写", f.exists() ? "PASS" : "FAIL"));
            f.delete();
        } catch (Exception e) { sb.append(check("存储读写", "FAIL " + e.getMessage())); }
        // manifest parser with in-memory zip
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(bos);
            zos.putNextEntry(new ZipEntry("manifest.json"));
            zos.write("{\"name\":\"自检应用\",\"package\":\"com.test.self\",\"versionName\":\"9.9\",\"router\":{\"entry\":\"pages/index\"}}".getBytes("UTF-8"));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("pages/index.js"));
            zos.write("//x".getBytes("UTF-8")); zos.closeEntry(); zos.close();
            AppInfo a = parseRpk(bos.toByteArray());
            sb.append(check("rpk 解析", a.pkg.equals("com.test.self") && a.files == 2 ? "PASS" : "FAIL"));
        } catch (Exception e) { sb.append(check("rpk 解析", "FAIL " + e.getMessage())); }
        Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        sb.append(check("震动", v != null && v.hasVibrator() ? "PASS" : "无震动马达"));
        sb.append(check("已装应用", apps.size() + " 个"));
        sb.append(check("时钟", new SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(new Date())));
        TextView r = tv(sb.toString(), 14, Color.parseColor("#A7F3D0"), false);
        r.setPadding(0, dp(8), 0, dp(8));
        contentBox.addView(r);
        contentBox.addView(btn("打开测试应用", v2 -> showDemo()));
        contentBox.addView(btn("返回主页", v2 -> showHome()));
        vibrate(60);
        log("自检完成");
    }
    String check(String k, String val) { return "• " + k + "：" + val + "\n"; }

    void saveApps() {
        try {
            JSONArray arr = new JSONArray();
            for (AppInfo a : apps) {
                JSONObject j = new JSONObject();
                j.put("name", a.name); j.put("pkg", a.pkg); j.put("version", a.version);
                j.put("entry", a.entry); j.put("iconPath", a.iconPath); j.put("rpkPath", a.rpkPath);
                j.put("files", a.files); j.put("size", a.size); j.put("pages", a.pages); j.put("designWidth", a.designWidth); j.put("manifestJson", a.manifestJson);
                arr.put(j);
            }
            prefs().edit().putString("apps", arr.toString()).apply();
        } catch (Exception ignored) {}
    }
    void loadApps() {
        try {
            JSONArray arr = new JSONArray(prefs().getString("apps", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject j = arr.getJSONObject(i);
                AppInfo a = new AppInfo();
                a.name = j.optString("name"); a.pkg = j.optString("pkg"); a.version = j.optString("version");
                a.entry = j.optString("entry"); a.iconPath = j.optString("iconPath"); a.rpkPath = j.optString("rpkPath");
                a.files = j.optInt("files"); a.size = j.optLong("size"); a.pages = j.optString("pages"); a.designWidth = j.optInt("designWidth", 336); a.manifestJson = j.optString("manifestJson");
                if (new File(a.rpkPath).exists()) apps.add(a);
            }
        } catch (Exception ignored) {}
    }

    /* ---------- Vela runtime (WebView) ---------- */
    class SimBridge {
        @JavascriptInterface public void exitApp() { runOnUiThread(() -> showHome()); }
        @JavascriptInterface public void vibrate(int ms) { runOnUiThread(() -> MainActivity.this.vibrate(ms)); }
        @JavascriptInterface public void log(String m) { runOnUiThread(() -> MainActivity.this.log(m)); }
    }
    File unpackedDir(AppInfo a) { return new File(new File(getFilesDir(), "apps"), a.pkg + ".unpacked"); }
    void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }
    void unpackRpk(byte[] data, AppInfo a) throws Exception {
        File dir = unpackedDir(a);
        deleteTree(dir); dir.mkdirs();
        String base = dir.getCanonicalPath();
        try (ZipInputStream zis = new ZipInputStream(new java.io.ByteArrayInputStream(data))) {
            ZipEntry e; byte[] buf = new byte[16384];
            while ((e = zis.getNextEntry()) != null) {
                File out = new File(dir, e.getName());
                if (!out.getCanonicalPath().startsWith(base)) continue;
                if (e.isDirectory()) { out.mkdirs(); continue; }
                if (out.getParentFile() != null) out.getParentFile().mkdirs();
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    int n; while ((n = zis.read(buf)) > 0) fos.write(buf, 0, n);
                }
            }
        }
    }
    void ensureUnpacked(AppInfo a) throws Exception {
        // Always reload from the .rpk itself: a stale/partial unpack dir
        // previously caused app.js / pages/*.js to 404 in the WebView.
        byte[] data;
        try (FileInputStream in = new FileInputStream(a.rpkPath);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16384]; int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            data = bos.toByteArray();
        }
        AppInfo parsed = parseRpk(data);
        a.designWidth = parsed.designWidth; a.manifestJson = parsed.manifestJson;
        if (a.entry.isEmpty()) a.entry = parsed.entry;
        // Load every entry into memory; intercept() serves from here first,
        // so rendering no longer depends on the unpacked directory at all.
        java.util.Map<String, byte[]> map = new java.util.concurrent.ConcurrentHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new java.io.ByteArrayInputStream(data))) {
            ZipEntry e; byte[] buf = new byte[16384];
            while ((e = zis.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                int n; while ((n = zis.read(buf)) > 0) bos.write(buf, 0, n);
                map.put(e.getName(), bos.toByteArray());
            }
        }
        runningFiles = map;
        try { unpackRpk(data, a); } catch (Exception ignored) {}
        saveApps();
        String entryFile = entryJsPath(a);
        if (!map.containsKey(entryFile)) {
            throw new Exception("rpk 内无入口文件 " + entryFile + "（共 " + map.size() + " 文件）");
        }
    }
    String entryJsPath(AppInfo a) {
        String entry = a.entry.isEmpty() ? "pages/index" : a.entry.replaceFirst("^/", "");
        String comp = entry.substring(entry.lastIndexOf('/') + 1);
        try {
            JSONObject man = new JSONObject(a.manifestJson);
            JSONObject pages = man.optJSONObject("router") != null
                    ? man.optJSONObject("router").optJSONObject("pages") : null;
            if (pages != null && pages.optJSONObject(entry) != null) {
                comp = pages.optJSONObject(entry).optString("component", comp);
            }
        } catch (Exception ignored) {}
        return entry + "/" + comp + ".js";
    }
    String readAsset(String name) throws Exception {
        try (InputStream in = getAssets().open(name);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16384]; int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toString("UTF-8");
        }
    }
    void launchApp(AppInfo a) {
        new Thread(() -> {
            try {
                ensureUnpacked(a);
                JSONObject man = a.manifestJson.isEmpty() ? new JSONObject() : new JSONObject(a.manifestJson);
                JSONObject cfg = new JSONObject();
                Model m = MODELS[modelIdx];
                cfg.put("pkg", a.pkg); cfg.put("name", a.name);
                cfg.put("entry", a.entry.isEmpty() ? "pages/index" : a.entry);
                cfg.put("modelW", m.w); cfg.put("modelH", m.h); cfg.put("round", m.round);
                cfg.put("modelName", m.name);
                cfg.put("designWidth", a.designWidth > 0 ? a.designWidth : 336);
                cfg.put("versionName", a.version);
                JSONObject router = man.optJSONObject("router");
                cfg.put("pages", router != null && router.optJSONObject("pages") != null
                        ? router.optJSONObject("pages") : new JSONObject());
                String html = readAsset("runtime.html")
                        .replace("__MODEL_W__", String.valueOf(m.w))
                        .replace("__MODEL_H__", String.valueOf(m.h))
                        .replace("__SIM_CONFIG__", cfg.toString().replace("</", "<\\/"));
                runOnUiThread(() -> {
                    screen = "running"; current = a; runningApp = a;
                    bandBox.setVisibility(View.INVISIBLE);
                    webView.setVisibility(View.VISIBLE);
                    webView.post(() -> {
                        int w = bandFrame.getWidth();
                        if (w > 0) webView.setInitialScale(Math.max(10, w * 100 / m.w));
                        webView.clearCache(true);
                        webView.loadDataWithBaseURL("https://velasim.local/", html, "text/html", "UTF-8", null);
                    });
                    vibrate(60);
                    log("打开快应用界面：" + a.name + "（" + m.name + " " + m.w + "×" + m.h + "，包内 " + runningFiles.size() + " 文件，入口 " + entryJsPath(a) + "）");
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    log("打开失败：" + e.getMessage());
                    Toast.makeText(this, "打开失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }
    String mimeFor(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".js")) return "text/javascript";
        if (n.endsWith(".json")) return "application/json";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".gif")) return "image/gif";
        if (n.endsWith(".css")) return "text/css";
        if (n.endsWith(".html")) return "text/html";
        return "application/octet-stream";
    }
    WebResourceResponse intercept(Uri uri) {
        try {
            if (runningApp == null || !"velasim.local".equals(uri.getHost())) return null;
            String path = uri.getPath();
            if (path == null || !path.startsWith("/app/")) return null;
            String rel = path.substring(5);
            byte[] mem = runningFiles.get(rel);
            if (mem != null) {
                return new WebResourceResponse(mimeFor(rel), "UTF-8",
                        new ByteArrayInputStream(mem));
            }
            File dir = unpackedDir(runningApp);
            File f = new File(dir, rel);
            if (!f.getCanonicalPath().startsWith(dir.getCanonicalPath()) || !f.isFile()) {
                final String miss = rel;
                runOnUiThread(() -> log("资源缺失 404: " + miss + "（包内 " + runningFiles.size() + " 文件）"));
                return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found",
                        null, new ByteArrayInputStream("not found".getBytes(StandardCharsets.UTF_8)));
            }
            return new WebResourceResponse(mimeFor(f.getName()), "UTF-8", new FileInputStream(f));
        } catch (Exception e) {
            return null;
        }
    }
    void goBack() {
        if (runningApp != null && webView.getVisibility() == View.VISIBLE) {
            webView.evaluateJavascript("window.__simBack ? window.__simBack() : false", v -> {
                if (!"true".equals(v)) showHome();
            });
        } else showHome();
    }
    @Override public void onBackPressed() {
        if (runningApp != null) goBack();
        else if (!screen.equals("home")) showHome();
        else super.onBackPressed();
    }
}
