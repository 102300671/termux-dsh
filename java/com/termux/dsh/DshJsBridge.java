package com.termux.dsh;

import android.content.Context;
import android.content.Intent;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

public class DshJsBridge {
    private final Context context;

    public DshJsBridge(Context context) {
        this.context = context.getApplicationContext();
    }

    @JavascriptInterface
    public void notify(String title, String content) {
        DshNotifier.post(context, title, content, 1001, "");
    }

    @JavascriptInterface
    public void notifyWithId(String title, String content, int id) {
        DshNotifier.post(context, title, content, id, "");
    }

    @JavascriptInterface
    public void notifyJson(String json) {
        try {
            JSONObject o = new JSONObject(json);
            String title = o.optString("title", "Termux:Dsh");
            String content = o.optString("content", o.optString("message", ""));
            int id = o.optInt("id", 1001);
            String tag = o.optString("tag", "");
            JSONArray options = o.optJSONArray("options");
            String resultKey = o.optString("resultKey", "");
            DshNotifier.post(context, title, content, id, tag, options, resultKey);
        } catch (Throwable ignored) { }
    }

    @JavascriptInterface
    public void cancelNotification(int id) {
        DshCapabilities.cancelNotification(context, id);
    }

    @JavascriptInterface
    public void toast(String text) {
        DshCapabilities.toast(context, text);
    }

    @JavascriptInterface
    public void vibrate(int ms) {
        DshCapabilities.vibrate(context, ms);
    }

    @JavascriptInterface
    public void setClipboard(String text) {
        DshCapabilities.setClipboard(context, text);
    }

    @JavascriptInterface
    public String getClipboard() {
        return DshCapabilities.getClipboard(context);
    }

    @JavascriptInterface
    public void openUrl(String url) {
        DshCapabilities.openUrl(context, url);
    }

    @JavascriptInterface
    public void shareText(String text) {
        DshCapabilities.shareText(context, text);
    }

    @JavascriptInterface
    public String getDeviceInfo() {
        return DshCapabilities.deviceInfo(context);
    }

    @JavascriptInterface
    public String getLocation() {
        return DshCapabilities.locationInfo(context);
    }

    @JavascriptInterface
    public String getPermissionStatus() {
        return DshCapabilities.permissionStatus(context);
    }

    @JavascriptInterface
    public void requestPermissions() {
        DshCapabilities.requestPermissions(context);
    }

    @JavascriptInterface
    public String sendSms(String address, String text) {
        return DshCapabilities.sendSms(context, address, text);
    }

    @JavascriptInterface
    public String getContacts() {
        return DshCapabilities.contacts(context);
    }

    @JavascriptInterface
    public String getInstalledApps() {
        return DshCapabilities.installedApps(context);
    }

    @JavascriptInterface
    public String getAccounts() {
        return DshCapabilities.accounts(context);
    }

    private void serviceAction(String action) {
        try {
            Intent i = new Intent(context, DshFloatService.class);
            i.setAction(action);
            context.startService(i);
        } catch (Throwable ignored) { }
    }

    /** DSH Web chrome buttons (rendered inside the WebView) use these. */
    @JavascriptInterface
    public void chromeRefresh() { serviceAction(DshFloatService.ACTION_REFRESH_PAGE); }

    @JavascriptInterface
    public void chromeRestart() { serviceAction(DshFloatService.ACTION_RESTART_BACKEND); }

    @JavascriptInterface
    public void chromeMinimize() { serviceAction(DshFloatService.ACTION_SHOW_BUBBLE); }

    @JavascriptInterface
    public void chromeExitFullscreen() { serviceAction(DshFloatService.ACTION_EXIT_FULLSCREEN); }

    @JavascriptInterface
    public String getUiMode() { return DshUiState.getMode(); }

    @JavascriptInterface
    public int getTopInset() { return DshFloatService.getFullscreenTopInsetPx(); }

    @JavascriptInterface
    public String vscreenPing() {
        return VscreenBridge.ping(context);
    }

    @JavascriptInterface
    public String vscreenStatus() {
        return VscreenBridge.status(context);
    }

    @JavascriptInterface
    public String vscreenCreate(int width, int height, int dpi) {
        return VscreenBridge.create(context, width, height, dpi);
    }

    @JavascriptInterface
    public String vscreenLaunch(String pkg) {
        return VscreenBridge.launch(context, pkg);
    }

    @JavascriptInterface
    public String vscreenSee(int grid) {
        return VscreenBridge.see(context, grid);
    }

    @JavascriptInterface
    public String vscreenPreview() {
        return VscreenBridge.preview(context);
    }

    @JavascriptInterface
    public String vscreenTap(double fx, double fy) {
        return VscreenBridge.tapFraction(context, (float) fx, (float) fy);
    }

    @JavascriptInterface
    public String vscreenTapPx(int x, int y) {
        return VscreenBridge.tapPixels(context, x, y);
    }

    @JavascriptInterface
    public String vscreenSwipe(double fx1, double fy1, double fx2, double fy2, int dur) {
        return VscreenBridge.swipeFraction(context, (float) fx1, (float) fy1, (float) fx2, (float) fy2, dur);
    }

    @JavascriptInterface
    public String vscreenSwipePx(int x1, int y1, int x2, int y2, int dur) {
        return VscreenBridge.swipePixels(context, x1, y1, x2, y2, dur);
    }

    @JavascriptInterface
    public String vscreenKey(int keycode) {
        return VscreenBridge.key(context, keycode);
    }

    @JavascriptInterface
    public String vscreenClose() {
        return VscreenBridge.close(context);
    }

    @JavascriptInterface
    public String vscreenRaw(String path, String query) {
        return VscreenBridge.proxy(context, path, query);
    }
}
