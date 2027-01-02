package com.termux.dsh;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.WindowInsetsController;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.norman.webviewup.lib.WebViewUpgrade;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DshFloatService extends Service {

    private static final String TAG = "TermuxDsh";
    public static final String ACTION_SHOW_FLOAT = "com.termux.dsh.SHOW_FLOAT";
    public static final String ACTION_HIDE_FLOAT = "com.termux.dsh.HIDE_FLOAT";
    public static final String ACTION_SHOW_BUBBLE = "com.termux.dsh.SHOW_BUBBLE";
    public static final String ACTION_REFRESH_PAGE = "com.termux.dsh.REFRESH_PAGE";
    public static final String ACTION_RESTART_BACKEND = "com.termux.dsh.RESTART_BACKEND";
    public static final String ACTION_EXIT_FULLSCREEN = "com.termux.dsh.EXIT_FULLSCREEN";
    private static final String DSH_URL = "http://127.0.0.1:3080/";
    private static final String TERMUX_DATA = "/data/data/com.termux";
    private static final String TERMUX_HOME = TERMUX_DATA + "/files/home";
    private static final String TERMUX_PREFIX = TERMUX_DATA + "/files/usr";
    private static final String TERMUX_BASH = TERMUX_PREFIX + "/bin/bash";
    private static final String TERMUX_CURL = TERMUX_PREFIX + "/bin/curl";
    private static final String TERMUX_PROOT_DISTRO = TERMUX_PREFIX + "/bin/proot-distro";
    private static final String DSH_LOG = TERMUX_PREFIX
            + "/var/lib/proot-distro/containers/ubuntu/rootfs/root/dsh.log";
    private static final Pattern TOKEN_PATTERN = Pattern.compile("token=([A-Za-z0-9._~-]+)");
    private static final long START_TIMEOUT_MS = 70_000L;
    private static final long POLL_INTERVAL_MS = 700L;
    private static final long TOKEN_WAIT_MS = 45_000L;
    private static final int MAX_AUTH_RETRIES = 90;

    private WindowManager windowManager;
    private WindowManager.LayoutParams windowParams;
    private View windowView;
    private FrameLayout webContainer;
    private TextView statusView;
    private ProgressBar progressView;
    private WebView webView;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean destroyed = false;
    private boolean pageLoaded = false;
    private boolean suspended = false;
    private boolean loading = false;
    private boolean overlayAttached = false;
    private WindowManager.LayoutParams bubbleParams;
    private boolean bubbleMode = false;
    private WindowManager.LayoutParams fullscreenParams;
    private boolean fullscreenMode = false;
    private boolean initialCacheResetDone = false;
    private BroadcastReceiver homeKeyReceiver;
    private static volatile int fullscreenTopInsetPx = 0;

    public static int getFullscreenTopInsetPx() { return fullscreenTopInsetPx; }
    private final Runnable fullscreenFocusLoss = new Runnable() {
        @Override
        public void run() {
            if (!destroyed && fullscreenMode && windowView != null && !windowView.hasWindowFocus()) {
                Log.i(TAG, "fullscreen lost focus (home/other app) -> background");
                exitFullscreen();
                hideOverlay();
            }
        }
    };
    private View bubbleTouchLayer;
    private View bubblePlaceholder;
    private int bubbleSizePx;
    private float bubbleCropX;
    private float bubbleCropY;
    private final Runnable bubbleCropTick = new Runnable() {
        @Override
        public void run() {
            if (destroyed || !bubbleMode) return;
            refreshBubbleCrop();
            main.postDelayed(this, 2500L);
        }
    };
    private View topBar;
    private View resizeHandle;
    private GradientDrawable normalRootBg;
    private int savedStatusVisibility = View.VISIBLE;
    private int imeBottomPx = 0;
    private int authRetries = 0;
    private static final long FOCUS_IDLE_MS = 8000L;
    private final Runnable focusIdle = new Runnable() {
        @Override
        public void run() {
            if (!destroyed && !bubbleMode && !fullscreenMode && imeBottomPx == 0) releaseFocus(true);
        }
    };
    private Process backendProcess;
    private NotifyHttpServer notifyHttpServer;
    private final Runnable vscreenHeartbeat = new Runnable() {
        @Override
        public void run() {
            if (destroyed) return;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try { VscreenBridge.heartbeat(DshFloatService.this); } catch (Throwable ignored) { }
                }
            }, "vscreen-heartbeat").start();
            main.postDelayed(this, 10000);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        DshNotifier.ensureToken(this);
        DshNotifier.ensureChannels(this);
        startAsForeground();
        notifyHttpServer = new NotifyHttpServer(this);
        notifyHttpServer.start();
        main.postDelayed(vscreenHeartbeat, 15000);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        showFloatWindow();
        try {
            homeKeyReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent == null || !Intent.ACTION_CLOSE_SYSTEM_DIALOGS.equals(intent.getAction())) return;
                    String reason = intent.getStringExtra("reason");
                    Log.i(TAG, "close system dialogs: " + reason);
                    boolean home = reason == null || reason.contains("home") || reason.contains("recent")
                            || reason.contains("assist") || reason.contains("globalactions");
                    if (home && fullscreenMode) {
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                exitFullscreen();
                                hideOverlay();
                            }
                        });
                    }
                }
            };
            registerReceiver(homeKeyReceiver, new IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS));
        } catch (Throwable ignored) { }
        waitForWebViewEngine();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            if (ACTION_HIDE_FLOAT.equals(intent.getAction())) {
                hideOverlay();
            } else if (ACTION_SHOW_FLOAT.equals(intent.getAction())) {
                if (bubbleMode) expandBubble();
                else showOverlayIfHidden();
            } else if (ACTION_SHOW_BUBBLE.equals(intent.getAction())) {
                if (!bubbleMode) showBubble();
            } else if (ACTION_REFRESH_PAGE.equals(intent.getAction())) {
                reloadDshPage();
            } else if (ACTION_RESTART_BACKEND.equals(intent.getAction())) {
                restartDshBackend();
            } else if (ACTION_EXIT_FULLSCREEN.equals(intent.getAction())) {
                if (fullscreenMode) exitFullscreen();
            }
        }
        return START_STICKY;
    }

    private WindowManager.LayoutParams activeParams() {
        if (fullscreenMode && fullscreenParams != null) return fullscreenParams;
        if (bubbleMode && bubbleParams != null) return bubbleParams;
        return windowParams;
    }

    /** Overlay windows must not keep key/IME focus when the user is working in the app underneath. */
    private void promoteFocus() {
        if (destroyed || bubbleMode || windowView == null || windowManager == null) return;
        WindowManager.LayoutParams params = activeParams();
        int flags = params.flags;
        if ((flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0) {
            params.flags = flags & ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            try {
                if (overlayAttached) windowManager.updateViewLayout(windowView, params);
            } catch (Throwable ignored) { }
        }
        try { windowView.requestFocus(); } catch (Throwable ignored) { }
        if (webView != null) {
            try { webView.requestFocus(); } catch (Throwable ignored) { }
        }
        scheduleFocusIdle();
    }

    private void releaseFocus(boolean hideIme) {
        main.removeCallbacks(focusIdle);
        if (bubbleMode || fullscreenMode || windowView == null || windowManager == null) return;
        if (hideIme) {
            try {
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(windowView.getWindowToken(), 0);
            } catch (Throwable ignored) { }
        }
        try { if (webView != null) webView.clearFocus(); } catch (Throwable ignored) { }
        try { windowView.clearFocus(); } catch (Throwable ignored) { }
        WindowManager.LayoutParams params = activeParams();
        int flags = params.flags;
        int newFlags = flags | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        if (newFlags != flags) {
            params.flags = newFlags;
            try {
                if (overlayAttached) windowManager.updateViewLayout(windowView, params);
            } catch (Throwable ignored) { }
        }
    }

    private void scheduleFocusIdle() {
        main.removeCallbacks(focusIdle);
        if (bubbleMode || fullscreenMode) return;
        main.postDelayed(focusIdle, FOCUS_IDLE_MS);
    }

    /** Hidden/minimized DSH windows must not keep a full renderer alive: the WebView
     *  renderer is by far the biggest piece of the app's memory footprint. */
    private void suspendWebViewForMemory() {
        if (webView == null || suspended) return;
        suspended = true;
        pageLoaded = false;
        loading = false;
        try { webView.stopLoading(); } catch (Throwable ignored) { }
        try { webView.loadUrl("about:blank"); } catch (Throwable ignored) { }
        Log.i(TAG, "WebView page released (hidden/minimized)");
    }

    private void resumeWebViewPageIfNeeded() {
        if (!suspended || destroyed || webView == null) return;
        suspended = false;
        postLoad();
    }

    private void hideOverlay() {
        if (fullscreenMode) exitFullscreen();
        releaseFocus(true);
        if (overlayAttached && windowView != null && windowManager != null) {
            try {
                windowManager.removeView(windowView);
            } catch (Throwable ignored) {
            }
            overlayAttached = false;
            DshUiState.setOverlayMode(DshUiState.BACKGROUND);
        }
        suspendWebViewForMemory();
    }

    private void showOverlayIfHidden() {
        if (!overlayAttached && windowView != null && windowManager != null && !destroyed) {
            if (!bubbleMode) {
                windowParams.flags = windowParams.flags | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
            }
            try {
                WindowManager.LayoutParams lp = bubbleMode && bubbleParams != null ? bubbleParams
                        : (fullscreenMode && fullscreenParams != null ? fullscreenParams : windowParams);
                windowManager.addView(windowView, lp);
                overlayAttached = true;
                DshUiState.setOverlayMode(bubbleMode ? DshUiState.BUBBLE
                        : (fullscreenMode ? DshUiState.FULLSCREEN : DshUiState.FLOAT));
                try { windowView.requestApplyInsets(); } catch (Throwable ignored) { }
                if (webView != null) {
                    try { webView.onResume(); } catch (Throwable ignored) { }
                    try { webView.resumeTimers(); } catch (Throwable ignored) { }
                    try { webView.requestLayout(); } catch (Throwable ignored) { }
                }
                resumeWebViewPageIfNeeded();
            } catch (Throwable t) {
                Log.e(TAG, "re-add overlay failed", t);
            }
        }
    }

    private void refreshBubbleContent() {
        if (!bubbleMode || !(windowView instanceof FrameLayout)) return;
        boolean needLoading = !(pageLoaded && webView != null);
        FrameLayout root = (FrameLayout) windowView;
        if (needLoading) {
            if (bubblePlaceholder == null) {
                LinearLayout loading = new LinearLayout(this);
                loading.setOrientation(LinearLayout.VERTICAL);
                loading.setGravity(Gravity.CENTER);
                ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
                loading.addView(pb);
                TextView label = new TextView(this);
                label.setText("加载中");
                label.setTextColor(Color.parseColor("#9FB3C8"));
                label.setTextSize(9);
                label.setGravity(Gravity.CENTER);
                loading.addView(label);
                bubblePlaceholder = loading;
                root.addView(bubblePlaceholder, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
                if (bubbleTouchLayer != null) bubbleTouchLayer.bringToFront();
            }
        } else if (bubblePlaceholder != null) {
            try { root.removeView(bubblePlaceholder); } catch (Throwable ignored) { }
            bubblePlaceholder = null;
        }
    }

    private void reloadDshPage() {
        if (destroyed || webView == null) return;
        showStatus("正在刷新…");
        // Reload the HTML with a fresh URL; DSH serves the HTML without
        // Cache-Control, so a plain WebView.reload() can keep an older page
        // (and therefore an older plugin bundle) from the HTTP cache.
        postLoad();
    }

    private void restartDshBackend() {
        if (destroyed) return;
        showStatus("正在重启 DSH Web…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    ProcessBuilder pb = new ProcessBuilder(TERMUX_BASH, "-lc", buildRestartCommand());
                    pb.directory(new File(TERMUX_HOME));
                    pb.environment().put("HOME", TERMUX_HOME);
                    pb.environment().put("PREFIX", TERMUX_PREFIX);
                    pb.environment().put("TMPDIR", TERMUX_PREFIX + "/tmp");
                    pb.environment().put("PATH", TERMUX_PREFIX + "/bin:/system/bin:/system/xbin");
                    pb.environment().put("LD_LIBRARY_PATH", TERMUX_PREFIX + "/lib");
                    pb.redirectErrorStream(true);
                    pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(TERMUX_HOME + "/dsh-restart.log")));
                    Process p = pb.start();
                    Log.i(TAG, "restart: kill process started");
                    p.waitFor();
                    long deadline = System.currentTimeMillis() + 12000L;
                    while (!destroyed && System.currentTimeMillis() < deadline && isServerUp()) {
                        try { Thread.sleep(250L); } catch (InterruptedException e) { return; }
                    }
                    if (!destroyed && isServerUp()) {
                        main.post(new Runnable() {
                            @Override public void run() { showStatus("重启失败：DSH Web 仍在运行"); }
                        });
                        return;
                    }
                } catch (Throwable t) {
                    Log.e(TAG, "restart kill failed", t);
                    if (!destroyed) {
                        main.post(new Runnable() {
                            @Override public void run() { showStatus("重启失败：" + (t.getMessage() == null ? t.toString() : t.getMessage())); }
                        });
                    }
                    return;
                }
                if (!destroyed) {
                    main.post(new Runnable() {
                        @Override public void run() { startBackend(); }
                    });
                }
            }
        }, "dsh-restart").start();
    }

    private static String buildRestartCommand() {
        String inner = "pkill -f 'dsh[ ]web' || true";
        String quoted = "'" + inner.replace("'", "'\"'\"'") + "'";
        return "cd " + TERMUX_HOME + " && exec " + TERMUX_PROOT_DISTRO
                + " login ubuntu -- /bin/bash -lc " + quoted;
    }

    /** Enter fullscreen by resizing the SAME overlay window/WebView; no new Activity and no reload. */
    private void enterFullscreen() {
        if (destroyed || windowManager == null || windowView == null) return;
        if (fullscreenMode || bubbleMode) return;
        int sw = getResources().getDisplayMetrics().widthPixels;
        int sh = getResources().getDisplayMetrics().heightPixels;
        Point real = new Point();
        try {
            Display display = windowManager.getDefaultDisplay();
            display.getRealSize(real);
        } catch (Throwable ignored) { }
        if (real.x > 0) sw = real.x;
        if (real.y > 0) sh = real.y;
        int normalH = getResources().getDisplayMetrics().heightPixels;
        int topFill = Math.max(0, sh - normalH);
        if (topFill <= 0) {
            int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) topFill = getResources().getDimensionPixelSize(id);
        }
        fullscreenParams = new WindowManager.LayoutParams(
                sw, sh,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                        | WindowManager.LayoutParams.FLAG_FULLSCREEN,
                PixelFormat.TRANSLUCENT);
        fullscreenParams.gravity = Gravity.TOP | Gravity.START;
        fullscreenParams.x = 0;
        fullscreenParams.y = 0;
        fullscreenParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED;
        fullscreenMode = true;
        fullscreenTopInsetPx = topFill;
        main.removeCallbacks(fullscreenFocusLoss);
        try { windowView.setBackgroundColor(Color.parseColor("#0B0F14")); } catch (Throwable ignored) { }
        if (topBar != null) topBar.setVisibility(View.GONE);
        if (resizeHandle != null) resizeHandle.setVisibility(View.GONE);
        if (statusBoxRef != null) statusBoxRef.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (webContainer != null) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) webContainer.getLayoutParams();
            if (lp != null) {
                // DSH Web fills the whole screen and draws its own top filler + buttons.
                lp.topMargin = 0;
                lp.bottomMargin = 0;
                webContainer.setLayoutParams(lp);
            }
            webContainer.setTranslationY(0);
        }
        try {
            if (overlayAttached) windowManager.updateViewLayout(windowView, fullscreenParams);
            else {
                windowManager.addView(windowView, fullscreenParams);
                overlayAttached = true;
            }
        } catch (Throwable t) {
            Log.e(TAG, "enter fullscreen failed", t);
            fullscreenMode = false;
            fullscreenTopInsetPx = 0;
            if (topBar != null) topBar.setVisibility(View.VISIBLE);
            if (resizeHandle != null) resizeHandle.setVisibility(View.VISIBLE);
            return;
        }
        DshUiState.setOverlayMode(DshUiState.FULLSCREEN);
        windowView.requestApplyInsets();
        promoteFocus();
        if (webView != null) {
            webView.evaluateJavascript("window.__dshAndroidChrome&&window.__dshAndroidChrome.sync&&window.__dshAndroidChrome.sync()", null);
        }
        windowView.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (Build.VERSION.SDK_INT >= 30) {
                        WindowInsetsController c = windowView.getWindowInsetsController();
                        if (c != null) {
                            c.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                        }
                    } else {
                        windowView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    private void exitFullscreen() {
        if (!fullscreenMode || windowView == null || windowManager == null) return;
        fullscreenMode = false;
        fullscreenTopInsetPx = 0;
        main.removeCallbacks(focusIdle);
        main.removeCallbacks(fullscreenFocusLoss);
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                WindowInsetsController c = windowView.getWindowInsetsController();
                if (c != null) c.show(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
            } else {
                windowView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            }
        } catch (Throwable ignored) { }
        if (topBar != null) topBar.setVisibility(View.VISIBLE);
        if (resizeHandle != null) resizeHandle.setVisibility(View.VISIBLE);
        if (webContainer != null) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) webContainer.getLayoutParams();
            if (lp != null) {
                lp.topMargin = dp(44);
                lp.bottomMargin = 0;
                webContainer.setLayoutParams(lp);
            }
            webContainer.setTranslationY(0);
        }
        try {
            if (normalRootBg != null) windowView.setBackground(normalRootBg);
        } catch (Throwable ignored) { }
        if (webView != null) {
            webView.evaluateJavascript("window.__dshAndroidChrome&&window.__dshAndroidChrome.sync&&window.__dshAndroidChrome.sync()", null);
        }
        try {
            if (overlayAttached) windowManager.updateViewLayout(windowView, windowParams);
            else {
                windowManager.addView(windowView, windowParams);
                overlayAttached = true;
            }
        } catch (Throwable t) {
            Log.e(TAG, "exit fullscreen failed", t);
        }
        DshUiState.setOverlayMode(DshUiState.FLOAT);
        releaseFocus(true);
        windowView.requestApplyInsets();
    }

    /** 进入圆形浮球模式：同一个窗口/同一个 WebView 只缩小并缩放，不换父容器，避免加载中失联。 */
    private void showBubble() {
        if (destroyed || windowManager == null || windowView == null) return;
        if (bubbleMode) return;
        if (fullscreenMode) exitFullscreen();
        releaseFocus(true);
        int normalW = windowView.getWidth() > 0 ? windowView.getWidth() : windowParams.width;
        int normalH = windowView.getHeight() > 0 ? windowView.getHeight() : windowParams.height;
        if (normalW <= 0 || normalH <= 0) {
            normalW = Math.max(1, windowParams.width);
            normalH = Math.max(1, windowParams.height);
        }
        int barH = topBar != null && topBar.getHeight() > 0 ? topBar.getHeight() : dp(44);
        int contentW = Math.max(1, normalW);
        int contentH = Math.max(1, normalH - barH);
        final int bs = dp(72);

        bubbleMode = true;
        if (topBar != null) topBar.setVisibility(View.GONE);
        if (statusBoxRef != null) {
            savedStatusVisibility = statusBoxRef.getVisibility();
            statusBoxRef.setVisibility(View.GONE);
        }
        if (resizeHandle != null) resizeHandle.setVisibility(View.GONE);

        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setColor(Color.parseColor("#0B0F14"));
        oval.setStroke(dp(2), Color.parseColor("#3A4A5A"));
        windowView.setBackground(oval);
        windowView.setClipToOutline(true);
        windowView.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });

        if (webContainer != null) {
            FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(contentW, contentH, Gravity.TOP | Gravity.START);
            webContainer.setLayoutParams(wlp);
            webContainer.setTranslationX(0);
            webContainer.setTranslationY(0);
            webContainer.setPivotX(contentW / 2f);
            webContainer.setPivotY(contentH / 2f);
            webContainer.setScaleX(1f);
            webContainer.setScaleY(1f);
            if (windowView instanceof ViewGroup) ((ViewGroup) windowView).setClipChildren(true);
            bubbleCropX = Math.max(0f, (contentW - bs) / 2f);
            bubbleCropY = Math.max(0f, contentH * 0.55f - bs / 2f);
            webContainer.setTranslationX(-bubbleCropX);
            webContainer.setTranslationY(-bubbleCropY);
        }
        bubbleSizePx = bs;

        bubblePlaceholder = null;
        refreshBubbleContent();
        main.removeCallbacks(bubbleCropTick);
        main.postDelayed(bubbleCropTick, 300L);

        if (bubbleTouchLayer == null && windowView instanceof FrameLayout) {
            View touch = new View(this);
            touch.setBackgroundColor(Color.TRANSPARENT);
            bubbleTouchLayer = touch;
            ((FrameLayout) windowView).addView(touch, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            final int touchSlop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
            touch.setOnTouchListener(new View.OnTouchListener() {
                float downX, downY;
                int startX, startY;
                boolean moved;
                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            downX = event.getRawX();
                            downY = event.getRawY();
                            startX = bubbleParams != null ? bubbleParams.x : 0;
                            startY = bubbleParams != null ? bubbleParams.y : 0;
                            moved = false;
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            float dx = event.getRawX() - downX;
                            float dy = event.getRawY() - downY;
                            if (!moved && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) moved = true;
                            if (moved && bubbleParams != null) {
                                int sw = Math.max(getResources().getDisplayMetrics().widthPixels, realScreenWidth());
                                int sh = Math.max(getResources().getDisplayMetrics().heightPixels, realScreenHeight());
                                bubbleParams.x = Math.max(0, Math.min(startX + (int) dx, sw - bs));
                                bubbleParams.y = Math.max(0, Math.min(startY + (int) dy, sh - bs));
                                if (overlayAttached) windowManager.updateViewLayout(windowView, bubbleParams);
                            }
                            return true;
                        case MotionEvent.ACTION_UP:
                            if (!moved) {
                                expandBubble();
                            } else if (bubbleParams != null && overlayAttached) {
                                int sw = Math.max(getResources().getDisplayMetrics().widthPixels, realScreenWidth());
                                bubbleParams.x = (bubbleParams.x + bs / 2 < sw / 2) ? dp(4) : (sw - bs - dp(4));
                                windowManager.updateViewLayout(windowView, bubbleParams);
                            }
                            return true;
                        case MotionEvent.ACTION_CANCEL:
                            return true;
                        default:
                            return false;
                    }
                }
            });
        }

        int screenW = Math.max(getResources().getDisplayMetrics().widthPixels, realScreenWidth());
        int screenH = Math.max(getResources().getDisplayMetrics().heightPixels, realScreenHeight());
        WindowManager.LayoutParams bp = new WindowManager.LayoutParams(
                bs, bs,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        bp.gravity = Gravity.TOP | Gravity.START;
        bp.x = Math.max(0, screenW - bs - dp(8));
        bp.y = Math.max(0, screenH / 2 - bs / 2);
        bp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED;
        bubbleParams = bp;
        try {
            if (overlayAttached) windowManager.updateViewLayout(windowView, bubbleParams);
            else {
                windowManager.addView(windowView, bubbleParams);
                overlayAttached = true;
            }
            DshUiState.setOverlayMode(DshUiState.BUBBLE);
            if (webView != null) {
                webView.evaluateJavascript("window.__dshAndroidChrome&&window.__dshAndroidChrome.sync&&window.__dshAndroidChrome.sync()", null);
            }
        } catch (Throwable t) {
            Log.e(TAG, "bubble mode failed", t);
            bubbleMode = false;
            if (windowView.getParent() == null) showOverlayIfHidden();
        }
    }

    private void refreshBubbleCrop() {
        if (!bubbleMode || webView == null || !pageLoaded) return;
        final float density = getResources().getDisplayMetrics().density;
        int cssSize = Math.max(1, Math.round(bubbleSizePx / density));
        String js = "(function(){"
                + "var S=" + cssSize + ";"
                + "var flows=document.querySelectorAll('[data-chat-flow]');"
                + "var flow=null,bestArea=0;"
                + "for(var f=0;f<flows.length;f++){var fr=flows[f].getBoundingClientRect();"
                + "if(fr.width<4||fr.height<4)continue;var area=fr.width*fr.height;"
                + "if(area>=bestArea){flow=flows[f];bestArea=area;}}"
                + "var items=flow?Array.prototype.slice.call(flow.children):[];"
                + "var pick=null;"
                + "for(var i=items.length-1;i>=0;i--){var el=items[i];var r=el.getBoundingClientRect();"
                + "if(r.width<4||r.height<4)continue;"
                + "if(r.bottom<0||r.top>window.innerHeight)continue;"
                + "if((el.innerText||'').trim().length===0)continue;"
                + "pick=el;break;}"
                + "if(!pick){var composer=document.querySelector('[contenteditable=\"true\"]');"
                + "var cr=composer?composer.getBoundingClientRect():null;"
                + "var W0=window.innerWidth,H0=window.innerHeight;"
                + "var x0=Math.max(0,Math.min((W0-S)/2,W0-S));"
                + "var y0=cr?cr.top-1.5*S-S/2:H0*0.55-S/2;"
                + "y0=Math.max(0,Math.min(y0,H0-S));"
                + "return {ok:true,x:x0,y:y0,dpr:window.devicePixelRatio||1};}"
                + "var r=pick.getBoundingClientRect();var W=window.innerWidth,H=window.innerHeight;"
                + "var top=Math.max(0,r.top),bottom=Math.min(H,r.bottom);"
                + "var cx=(r.left+r.right)/2,cy=(top+bottom)/2;"
                + "var x=Math.max(0,Math.min(cx-S/2,W-S));"
                + "var y=Math.max(0,Math.min(cy-S/2,H-S));"
                + "return {ok:true,x:x,y:y,dpr:window.devicePixelRatio||1};"
                + "})()";
        try {
            webView.evaluateJavascript(js, new ValueCallback<String>() {
                @Override
                public void onReceiveValue(final String value) {
                    if (value == null) return;
                    try {
                        JSONObject o = new JSONObject(value);
                        if (!o.optBoolean("ok", false)) return;
                        final float x = (float) o.optDouble("x", 0) * (float) o.optDouble("dpr", density);
                        final float y = (float) o.optDouble("y", 0) * (float) o.optDouble("dpr", density);
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!bubbleMode || webContainer == null) return;
                                bubbleCropX = Math.max(0f, x);
                                bubbleCropY = Math.max(0f, y);
                                webContainer.setTranslationX(-bubbleCropX);
                                webContainer.setTranslationY(-bubbleCropY);
                            }
                        });
                    } catch (Throwable ignored) { }
                }
            });
        } catch (Throwable ignored) { }
    }

    private void forceWebFrameFull() {
        if (webView == null) return;
        try {
            webView.evaluateJavascript("(function(){var r=document.documentElement;"
                    + "var full=r.hasAttribute('data-dsh-android-fullscreen');"
                    + "r.style.setProperty('--dsh-xc-frame-h',full?'calc(100% - var(--dsh-android-top, 0px))':'100%','important');"
                    + "r.style.setProperty('--dsh-xc-frame-top','0px','important');"
                    + "delete r.dataset.xcKb; delete r.dataset.xcKbPx;"
                    + "window.dispatchEvent(new Event('resize'));})()", null);
        } catch (Throwable ignored) { }
    }

    private void releaseWebFrameOverride() {
        if (webView == null) return;
        try {
            webView.evaluateJavascript("(function(){var r=document.documentElement;"
                    + "r.style.removeProperty('--dsh-xc-frame-h');"
                    + "r.style.removeProperty('--dsh-xc-frame-top');"
                    + "window.dispatchEvent(new Event('resize'));})()", null);
        } catch (Throwable ignored) { }
    }

    /** 从浮球恢复普通浮窗；同一个 WebView 不换窗口。 */
    private void expandBubble() {
        if (!bubbleMode || windowView == null || windowManager == null) return;
        bubbleMode = false;
        main.removeCallbacks(bubbleCropTick);
        if (bubblePlaceholder != null && windowView instanceof FrameLayout) {
            try { ((FrameLayout) windowView).removeView(bubblePlaceholder); } catch (Throwable ignored) { }
            bubblePlaceholder = null;
        }
        if (bubbleTouchLayer != null && windowView instanceof FrameLayout) {
            try { ((FrameLayout) windowView).removeView(bubbleTouchLayer); } catch (Throwable ignored) { }
            bubbleTouchLayer = null;
        }
        if (topBar != null) topBar.setVisibility(View.VISIBLE);
        // 不要恢复进入浮球那一刻的旧状态：页面可能在浮球期间已经加载完了。
        if (statusBoxRef != null) statusBoxRef.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (resizeHandle != null) resizeHandle.setVisibility(View.VISIBLE);
        if (normalRootBg != null) windowView.setBackground(normalRootBg);
        windowView.setClipToOutline(false);
        windowView.setOutlineProvider(null);
        try {
            if (overlayAttached) windowManager.updateViewLayout(windowView, windowParams);
            else {
                windowManager.addView(windowView, windowParams);
                overlayAttached = true;
            }
        } catch (Throwable t) {
            Log.e(TAG, "expand bubble failed", t);
        }
        if (webContainer != null) {
            FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
            wlp.topMargin = dp(44);
            wlp.bottomMargin = 0;
            webContainer.setLayoutParams(wlp);
            webContainer.setTranslationX(0);
            webContainer.setScaleX(1f);
            webContainer.setScaleY(1f);
            webContainer.setTranslationY(0);
        }
        DshUiState.setOverlayMode(DshUiState.FLOAT);
        windowView.requestApplyInsets();
        if (webView != null) {
            try { webView.onResume(); } catch (Throwable ignored) { }
            try { webView.resumeTimers(); } catch (Throwable ignored) { }
            webView.evaluateJavascript("window.__dshAndroidChrome&&window.__dshAndroidChrome.sync&&window.__dshAndroidChrome.sync()", null);
        }
        promoteFocus();
        resumeWebViewPageIfNeeded();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startAsForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel("dsh_float",
                    "Termux:Dsh 悬浮窗", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("DSH 前端悬浮窗运行中");
            nm.createNotificationChannel(channel);
        }
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(this, "dsh_float");
        } else {
            b = new Notification.Builder(this);
        }
        b.setContentTitle("Termux:Dsh")
                .setContentText("DSH 前端悬浮窗运行中")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setOngoing(true);
        Notification n = b.build();
        startForeground(1, n);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private int realScreenHeight() {
        try {
            DisplayMetrics real = new DisplayMetrics();
            windowManager.getDefaultDisplay().getRealMetrics(real);
            if (real.heightPixels > 0) return real.heightPixels;
        } catch (Throwable ignored) { }
        return getResources().getDisplayMetrics().heightPixels;
    }

    private int realScreenWidth() {
        try {
            DisplayMetrics real = new DisplayMetrics();
            windowManager.getDefaultDisplay().getRealMetrics(real);
            if (real.widthPixels > 0) return real.widthPixels;
        } catch (Throwable ignored) { }
        return getResources().getDisplayMetrics().widthPixels;
    }

    private void showFloatWindow() {
        float density = getResources().getDisplayMetrics().density;
        // The service's Resources can be constrained to a compat/freeform
        // configuration (e.g. half the physical height). Use the real display
        // for the overlay bounds so the float window can use the full screen.
        int screenW = Math.max(getResources().getDisplayMetrics().widthPixels, realScreenWidth());
        int screenH = Math.max(getResources().getDisplayMetrics().heightPixels, realScreenHeight());

        FrameLayout root = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#0B0F14"));
        bg.setCornerRadius(18 * density);
        root.setBackground(bg);
        root.setClipToOutline(false);
        normalRootBg = bg;

        // top bar
        LinearLayout top = new LinearLayout(this);
        topBar = top;
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable topBg = new GradientDrawable();
        topBg.setColor(Color.parseColor("#131B24"));
        topBg.setCornerRadii(new float[]{18 * density, 18 * density, 18 * density, 18 * density, 0, 0, 0, 0});
        top.setBackground(topBg);
        top.setPadding(dp(14), 0, 0, 0);

        TextView title = new TextView(this);
        title.setText("Termux:Dsh");
        title.setTextColor(Color.parseColor("#E6EDF3"));
        title.setTextSize(12);
        title.setSingleLine(true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        top.addView(title);

        TextView refreshTop = new TextView(this);
        refreshTop.setText("刷新");
        refreshTop.setTextColor(Color.parseColor("#C9D6E2"));
        refreshTop.setTextSize(11);
        refreshTop.setGravity(Gravity.CENTER);
        refreshTop.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(44)));
        refreshTop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { reloadDshPage(); }
        });
        top.addView(refreshTop);

        TextView restartTop = new TextView(this);
        restartTop.setText("重启");
        restartTop.setTextColor(Color.parseColor("#C9D6E2"));
        restartTop.setTextSize(11);
        restartTop.setGravity(Gravity.CENTER);
        restartTop.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(44)));
        restartTop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { restartDshBackend(); }
        });
        top.addView(restartTop);

        TextView shrink = new TextView(this);
        shrink.setText("缩小");
        shrink.setTextColor(Color.parseColor("#C9D6E2"));
        shrink.setTextSize(12);
        shrink.setGravity(Gravity.CENTER);
        shrink.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(44)));
        shrink.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showBubble();
            }
        });
        top.addView(shrink);

        TextView full = new TextView(this);
        full.setText("全屏");
        full.setTextColor(Color.parseColor("#C9D6E2"));
        full.setTextSize(13);
        full.setGravity(Gravity.CENTER);
        full.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(44)));
        full.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                enterFullscreen();
            }
        });
        top.addView(full);

        TextView close = new TextView(this);
        close.setText("✕");
        close.setTextColor(Color.parseColor("#C9D6E2"));
        close.setTextSize(18);
        close.setGravity(Gravity.CENTER);
        close.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(44)));
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopSelf();
            }
        });
        top.addView(close);

        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(44), Gravity.TOP);
        root.addView(top, topLp);

        // web container
        webContainer = new FrameLayout(this);
        FrameLayout.LayoutParams webLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        webLp.topMargin = dp(44);
        root.addView(webContainer, webLp);

        // centered status / loading
        LinearLayout statusBox = new LinearLayout(this);
        statusBox.setOrientation(LinearLayout.VERTICAL);
        statusBox.setGravity(Gravity.CENTER);
        progressView = new ProgressBar(this);
        statusBox.addView(progressView);
        statusView = new TextView(this);
        statusView.setText("正在连接 DSH…");
        statusView.setTextColor(Color.parseColor("#9FB3C8"));
        statusView.setTextSize(14);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(dp(16), dp(12), dp(16), dp(4));
        statusBox.addView(statusView);
        FrameLayout.LayoutParams statusLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        root.addView(statusBox, statusLp);
        // statusBox will be hidden after load; keep reference
        statusBoxRef = statusBox;

        // resize handle
        TextView resize = new TextView(this);
        resizeHandle = resize;
        resize.setText("◢");
        resize.setTextColor(Color.parseColor("#5C6F80"));
        resize.setTextSize(16);
        resize.setGravity(Gravity.BOTTOM | Gravity.END);
        resize.setPadding(0, 0, dp(6), dp(2));
        FrameLayout.LayoutParams resizeLp = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM | Gravity.END);
        root.addView(resize, resizeLp);
        resize.bringToFront();

        // 键盘弹起时 WebView 会上移覆盖标题栏，标题栏保持在最上层，方便继续拖动/关闭/全屏
        top.bringToFront();

        windowParams = new WindowManager.LayoutParams(
                Math.min(screenW - dp(16), dp(420)),
                Math.min((int) (screenH * 0.78), dp(760)),
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        windowParams.gravity = Gravity.TOP | Gravity.START;
        windowParams.x = dp(16);
        windowParams.y = dp(96);
        windowParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED;

        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int imeBottom;
                boolean imeVisible;
                if (Build.VERSION.SDK_INT >= 30) {
                    imeBottom = insets.getInsets(WindowInsets.Type.ime()).bottom;
                    imeVisible = insets.isVisible(WindowInsets.Type.ime());
                } else {
                    imeBottom = insets.getSystemWindowInsetBottom();
                    imeVisible = imeBottom > 0;
                }
                if (bubbleMode) {
                    imeBottomPx = 0;
                } else {
                    imeBottomPx = imeVisible ? Math.max(0, imeBottom) : 0;
                }
                // Keyboard handling is owned by DSH Web (frame height from
                // visualViewport); adding a native bottom margin here stacks
                // with that and pushes the composer up twice.
                if (imeVisible) {
                    releaseWebFrameOverride();
                } else {
                    forceWebFrameFull();
                }
                if (!bubbleMode && webContainer != null) {
                    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) webContainer.getLayoutParams();
                    int overlap = 0;
                    if (imeBottomPx > 0 && windowView != null) {
                        int[] loc = new int[2];
                        windowView.getLocationOnScreen(loc);
                        int winBottom = loc[1] + windowView.getHeight();
                        int keyboardTop = realScreenHeight() - imeBottomPx;
                        overlap = Math.max(0, winBottom - keyboardTop);
                    }
                    if (lp != null && lp.bottomMargin != overlap) {
                        lp.bottomMargin = overlap;
                        webContainer.setLayoutParams(lp);
                    }
                }
                if (imeBottomPx == 0) scheduleFocusIdle();
                else main.removeCallbacks(focusIdle);
                return insets;
            }
        });

        root.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                    releaseFocus(true);
                    return true;
                }
                return false;
            }
        });
        try {
            root.getViewTreeObserver().addOnWindowFocusChangeListener(new ViewTreeObserver.OnWindowFocusChangeListener() {
                @Override
                public void onWindowFocusChanged(boolean hasFocus) {
                    if (hasFocus) {
                        main.removeCallbacks(fullscreenFocusLoss);
                        return;
                    }
                    if (fullscreenMode) {
                        main.removeCallbacks(fullscreenFocusLoss);
                        main.postDelayed(fullscreenFocusLoss, 500L);
                    } else if (!bubbleMode) {
                        releaseFocus(false);
                    }
                }
            });
        } catch (Throwable ignored) { }

        try {
            windowManager.addView(root, windowParams);
            windowView = root;
            overlayAttached = true;
            DshUiState.setOverlayMode(DshUiState.FLOAT);
        } catch (Exception e) {
            Log.e(TAG, "add overlay failed", e);
            showStatus("无法显示悬浮窗，请检查悬浮窗权限");
            stopSelf();
            return;
        }

        // drag
        top.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startX, startY;
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getRawX();
                        downY = event.getRawY();
                        startX = windowParams.x;
                        startY = windowParams.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        windowParams.x = startX + (int) (event.getRawX() - downX);
                        windowParams.y = startY + (int) (event.getRawY() - downY);
                        windowParams.x = Math.max(-windowParams.width / 2, Math.min(windowParams.x, screenW - windowParams.width / 2));
                        windowParams.y = Math.max(0, Math.min(windowParams.y, screenH - dp(80)));
                        if (windowView != null) {
                            windowManager.updateViewLayout(windowView, windowParams);
                            windowView.requestApplyInsets();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });

        // resize
        resize.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startW, startH;
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getRawX();
                        downY = event.getRawY();
                        startW = windowParams.width;
                        startH = windowParams.height;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int w = startW + (int) (event.getRawX() - downX);
                        int h = startH + (int) (event.getRawY() - downY);
                        w = Math.max(dp(280), Math.min(w, screenW - dp(8)));
                        int maxH = Math.max(dp(260), realScreenHeight() - windowParams.y - dp(8));
                        h = Math.max(dp(260), Math.min(h, maxH));
                        windowParams.width = w;
                        windowParams.height = h;
                        if (windowView != null) {
                            windowManager.updateViewLayout(windowView, windowParams);
                            windowView.requestApplyInsets();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private LinearLayout statusBoxRef;

    private void showStatus(final String text) {
        loading = true;
        main.post(new Runnable() {
            @Override
            public void run() {
                if (destroyed || statusView == null) return;
                if (statusBoxRef != null) statusBoxRef.setVisibility(bubbleMode ? View.GONE : View.VISIBLE);
                statusView.setText(text);
                if (progressView != null) progressView.setVisibility(View.VISIBLE);
            }
        });
    }

    private void hideStatus() {
        loading = false;
        if (statusBoxRef != null) statusBoxRef.setVisibility(View.GONE);
    }

    private void waitForWebViewEngine() {
        if (destroyed) return;
        if (WebViewUpgrade.isCompleted()) {
            Log.i(TAG, "Chrome WebView ready: " + WebViewUpgrade.getUpgradeWebViewPackageName());
            initWebView();
            return;
        }
        if (WebViewUpgrade.isFailed()) {
            Log.e(TAG, "Chrome WebView upgrade failed", WebViewUpgrade.getUpgradeError());
            showStatus("Chrome 内核加载失败，请确认已安装 Chrome\n" + WebViewUpgrade.getUpgradeError());
            return;
        }
        showStatus("正在准备 Chrome 内核…");
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                waitForWebViewEngine();
            }
        }, 250);
    }

    private void initWebView() {
        if (destroyed || webView != null) return;
        WebView wv = new WebView(this);
        wv.setBackgroundColor(Color.parseColor("#0B0F14"));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        webContainer.addView(wv, lp);
        webView = wv;
        wv.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) promoteFocus();
                return false;
            }
        });
        wv.addJavascriptInterface(new DshJsBridge(this), "DshNative");

        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(s.getUserAgentString() + " TermuxDsh/2.1");

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(wv, true);

        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage cm) {
                Log.i("TermuxDshWeb", cm.message() + " @" + cm.lineNumber() + " " + cm.sourceId());
                return super.onConsoleMessage(cm);
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> filePathCallback,
                                             FileChooserParams fileChooserParams) {
                return FileChooserHelper.open(DshFloatService.this, fileChooserParams, filePathCallback);
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                String[] resources = request.getResources();
                boolean audioOnly = resources != null && resources.length > 0;
                if (resources != null) {
                    for (String r : resources) {
                        if (!PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) audioOnly = false;
                    }
                }
                if (audioOnly && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    Log.i(TAG, "grant WebView audio capture permission");
                    request.grant(resources);
                } else {
                    Log.w(TAG, "deny WebView permission request: " + java.util.Arrays.toString(resources));
                    request.deny();
                }
            }
        });
        wv.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String host = uri.getHost();
                if ("127.0.0.1".equals(host) || "localhost".equals(host)) return false;
                try {
                    Intent i = new Intent(Intent.ACTION_VIEW, uri);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Exception ignored) {
                }
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (suspended || (url != null && url.startsWith("about:"))) {
                    Log.i(TAG, "onPageFinished ignored " + url);
                    return;
                }
                Log.i(TAG, "onPageFinished " + url);
                pageLoaded = true;
                if (!initialCacheResetDone) {
                    initialCacheResetDone = true;
                    try { view.clearCache(true); } catch (Throwable ignored) { }
                    String reset = "(async function(){try{"
                            + "if(navigator.serviceWorker&&navigator.serviceWorker.getRegistrations){"
                            + "var rs=await navigator.serviceWorker.getRegistrations();"
                            + "for(var i=0;i<rs.length;i++)await rs[i].unregister();}"
                            + "if(window.caches&&caches.keys){var ks=await caches.keys();"
                            + "for(var j=0;j<ks.length;j++)await caches.delete(ks[j]);}"
                            + "}catch(e){} setTimeout(function(){location.reload();},250);})()";
                    view.evaluateJavascript(reset, null);
                    return;
                }
                CookieManager.getInstance().flush();
                hideStatus();
                if (bubbleMode) {
                    refreshBubbleContent();
                    main.removeCallbacks(bubbleCropTick);
                    main.postDelayed(bubbleCropTick, 300L);
                }
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                Log.w(TAG, "HTTP " + response.getStatusCode() + " " + request.getUrl());
                if (request.isForMainFrame() && response.getStatusCode() == 401) {
                    if (authRetries < MAX_AUTH_RETRIES) {
                        authRetries++;
                        Log.i(TAG, "DSH token not ready; reload " + authRetries + "/" + MAX_AUTH_RETRIES);
                        main.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                postLoad();
                            }
                        }, 1000L);
                    } else {
                        showStatus("DSH 登录令牌尚未就绪，请稍后重试");
                    }
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                Log.e(TAG, "WebView error " + error.getErrorCode() + " " + error.getDescription() + " " + request.getUrl());
                if (request.isForMainFrame()) showStatus("加载 DSH 失败，请稍后重试");
            }
        });
        checkServerAndStart();
    }

    private void checkServerAndStart() {
        showStatus("正在检查 DSH Web…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                if (isServerUp()) {
                    waitForTokenBriefly();
                    postLoad();
                    return;
                }
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        startBackend();
                    }
                });
            }
        }, "dsh-probe").start();
    }

    private void startBackend() {
        if (destroyed) return;
        showStatus("正在启动 DSH Web（首次可能需要一点时间）…");
        if (!new File(TERMUX_BASH).exists()) {
            showStatus("找不到 Termux 环境（" + TERMUX_BASH + "）");
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                String tokenBeforeStart = readDshToken();
                try {
                    ProcessBuilder pb = new ProcessBuilder(TERMUX_BASH, "-lc", buildLaunchCommand());
                    pb.directory(new File(TERMUX_HOME));
                    pb.environment().put("HOME", TERMUX_HOME);
                    pb.environment().put("PREFIX", TERMUX_PREFIX);
                    pb.environment().put("TMPDIR", TERMUX_PREFIX + "/tmp");
                    pb.environment().put("PATH", TERMUX_PREFIX + "/bin:/system/bin:/system/xbin");
                    pb.environment().put("LD_LIBRARY_PATH", TERMUX_PREFIX + "/lib");
                    pb.redirectErrorStream(true);
                    pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(TERMUX_HOME + "/dsh-web.log")));
                    backendProcess = pb.start();
                    Log.i(TAG, "backend process started");
                } catch (Throwable t) {
                    Log.e(TAG, "backend start failed", t);
                    showStatus("启动 DSH Web 失败：" + t.getMessage());
                    return;
                }
                long deadline = System.currentTimeMillis() + START_TIMEOUT_MS;
                while (!destroyed && System.currentTimeMillis() < deadline) {
                    if (isServerUp()) {
                        waitForNewToken(TOKEN_WAIT_MS, tokenBeforeStart);
                        postLoad();
                        return;
                    }
                    try {
                        Thread.sleep(POLL_INTERVAL_MS);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                if (!destroyed) showStatus("等待 DSH Web 启动超时");
            }
        }, "dsh-backend").start();
    }

    private static String buildLaunchCommand() {
        String inner = "export NODE_EXTRA_CA_CERTS=/root/.dsh/certs/peers-bundle.crt; "
                + "if [ ! -s \"$NODE_EXTRA_CA_CERTS\" ]; then export NODE_EXTRA_CA_CERTS=/root/.dsh/certs/wsl-gateway.crt; fi; "
                + "cd /root && exec /root/.nvm/versions/node/v26.13.1/bin/node "
                + "/root/.nvm/versions/node/v26.13.1/bin/dsh web --no-open >> /root/dsh.log 2>&1";
        String quoted = "'" + inner.replace("'", "'\"'\"'") + "'";
        return "cd " + TERMUX_HOME
                + " && if " + TERMUX_CURL + " -s -m 2 -o /dev/null " + DSH_URL + "; then exit 0; fi"
                + " && exec " + TERMUX_PROOT_DISTRO
                + " login ubuntu -- /bin/bash -lc " + quoted;
    }

    private String readDshToken() {
        try {
            File f = new File(DSH_LOG);
            if (!f.isFile()) return null;
            long len = f.length();
            long start = Math.max(0L, len - 1_000_000L);
            FileInputStream in = new FileInputStream(f);
            long skipped = 0L;
            while (skipped < start) {
                long s = in.skip(start - skipped);
                if (s <= 0) break;
                skipped += s;
            }
            byte[] buf = new byte[(int) (len - start)];
            int n = 0;
            while (n < buf.length) {
                int r = in.read(buf, n, buf.length - n);
                if (r < 0) break;
                n += r;
            }
            in.close();
            if (n <= 0) return null;
            String text = new String(buf, 0, n, StandardCharsets.UTF_8);
            Matcher m = TOKEN_PATTERN.matcher(text);
            String token = null;
            while (m.find()) token = m.group(1);
            return token;
        } catch (Throwable t) {
            return null;
        }
    }

    private void waitForTokenBriefly() {
        long deadline = System.currentTimeMillis() + 3000L;
        while (System.currentTimeMillis() < deadline) {
            if (readDshToken() != null) return;
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private boolean waitForNewToken(long timeoutMs, String oldToken) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            String token = readDshToken();
            if (token != null && !token.equals(oldToken)) return true;
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                return false;
            }
        }
        return false;
    }

    private boolean isServerUp() {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(DSH_URL);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(600);
            conn.setReadTimeout(900);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestMethod("GET");
            int code = conn.getResponseCode();
            return code > 0;
        } catch (Exception e) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void postLoad() {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (destroyed || webView == null) return;
                String token = readDshToken();
                String url = DSH_URL + "?v=" + System.currentTimeMillis();
                if (token != null) url = DSH_URL + "?token=" + Uri.encode(token)
                        + "&v=" + System.currentTimeMillis();
                showStatus("正在加载 DSH 界面…");
                Log.i(TAG, "loadUrl " + DSH_URL);
                webView.loadUrl(url);
            }
        });
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        main.removeCallbacks(vscreenHeartbeat);
        main.removeCallbacks(fullscreenFocusLoss);
        main.removeCallbacksAndMessages(null);
        FileChooserHelper.cancel();
        if (homeKeyReceiver != null) {
            try { unregisterReceiver(homeKeyReceiver); } catch (Throwable ignored) {}
            homeKeyReceiver = null;
        }
        if (webView != null) {
            try { webView.onPause(); } catch (Throwable ignored) {}
            try { webView.destroy(); } catch (Throwable ignored) {}
            webView = null;
        }
        if (notifyHttpServer != null) {
            notifyHttpServer.stop();
            notifyHttpServer = null;
        }
        if (backendProcess != null) {
            try { backendProcess.destroy(); } catch (Throwable ignored) {}
            backendProcess = null;
        }
        if (windowView != null && windowManager != null) {
            try { windowManager.removeView(windowView); } catch (Throwable ignored) {}
            windowView = null;
        }
        DshUiState.setOverlayMode(DshUiState.BACKGROUND);
        super.onDestroy();
    }
}
