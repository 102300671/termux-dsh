package com.termux.dsh;

import android.app.Application;
import android.util.Log;

import com.norman.webviewup.lib.WebViewUpgrade;
import com.norman.webviewup.lib.source.UpgradeFileSource;

import java.io.File;

public class DshApplication extends Application {
    private String currentProcessName() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                return getProcessName();
            }
            byte[] buf = new byte[256];
            int n;
            java.io.FileInputStream in = new java.io.FileInputStream("/proc/self/cmdline");
            try {
                n = in.read(buf);
            } finally {
                in.close();
            }
            if (n > 0) {
                int end = 0;
                while (end < n && buf[end] != 0) end++;
                return new String(buf, 0, end, "UTF-8");
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        String process = currentProcessName();
        if (process != null && !process.equals(getPackageName())) {
            Log.i("TermuxDsh", "skip WebViewUpgrade in process " + process);
            return;
        }
        try {
            DshNotifier.ensureToken(this);
            DshNotifier.ensureChannels(this);
        } catch (Throwable ignored) {
        }
        try {
            String sourceDir = getPackageManager().getApplicationInfo("com.android.chrome", 0).sourceDir;
            Log.i("TermuxDsh", "WebViewUpgrade start, chrome=" + sourceDir);
            WebViewUpgrade.upgrade(new UpgradeFileSource(this, new File(sourceDir)));
        } catch (Throwable t) {
            Log.w("TermuxDsh", "WebViewUpgrade failed to start", t);
        }
    }
}
