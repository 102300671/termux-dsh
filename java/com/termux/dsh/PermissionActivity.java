package com.termux.dsh;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class PermissionActivity extends Activity {

    private static final int REQ_RUNTIME = 200;
    private static final int REQ_BACKGROUND = 201;
    private TextView status;
    private ScrollView scroll;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            Intent hide = new Intent(this, DshFloatService.class);
            hide.setAction(DshFloatService.ACTION_HIDE_FLOAT);
            startService(hide);
        } catch (Throwable ignored) { }

        scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#0B0F14"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(22);
        root.setPadding(pad, dp(36), pad, pad);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("Termux:Dsh 权限与原生能力");
        title.setTextColor(Color.parseColor("#E6EDF3"));
        title.setTextSize(22);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        status = new TextView(this);
        status.setTextColor(Color.parseColor("#9FB3C8"));
        status.setTextSize(13);
        status.setPadding(0, dp(12), 0, dp(12));
        root.addView(status);

        root.addView(button("一键申请全部运行时权限", new Runnable() {
            @Override public void run() { requestRuntime(); }
        }));

        root.addView(button("悬浮窗 / 显示在其他应用上层", new Runnable() {
            @Override public void run() { DshPermissions.openOverlaySettings(PermissionActivity.this); }
        }));
        root.addView(button("所有文件访问权限（Android 11+）", new Runnable() {
            @Override public void run() { DshPermissions.openAllFilesSettings(PermissionActivity.this); }
        }));
        root.addView(button("安装未知应用", new Runnable() {
            @Override public void run() { DshPermissions.openInstallUnknownSettings(PermissionActivity.this); }
        }));
        root.addView(button("修改系统设置", new Runnable() {
            @Override public void run() { DshPermissions.openWriteSettings(PermissionActivity.this); }
        }));
        root.addView(button("使用情况访问", new Runnable() {
            @Override public void run() { DshPermissions.openUsageAccess(PermissionActivity.this); }
        }));
        root.addView(button("忽略电池优化", new Runnable() {
            @Override public void run() { DshPermissions.openIgnoreBattery(PermissionActivity.this); }
        }));
        root.addView(button("勿扰模式访问", new Runnable() {
            @Override public void run() { DshPermissions.openNotificationPolicy(PermissionActivity.this); }
        }));
        root.addView(button("精确闹钟", new Runnable() {
            @Override public void run() { DshPermissions.openExactAlarm(PermissionActivity.this); }
        }));
        root.addView(button("打开系统应用详情页", new Runnable() {
            @Override public void run() { DshPermissions.openAppDetails(PermissionActivity.this); }
        }));
        root.addView(button("启动悬浮窗", new Runnable() {
            @Override public void run() {
                Intent i = new Intent(PermissionActivity.this, DshFloatService.class);
                i.setAction(DshFloatService.ACTION_SHOW_FLOAT);
                try { startService(i); } catch (Throwable ignored) { }
                finish();
            }
        }));

        TextView note = new TextView(this);
        note.setText("提示：短信、通话记录等敏感权限在 Android 12 上可能被系统限制授予；部分权限需要在该权限对应的系统设置页手动开启。所有权限均可按需申请，不申请不影响悬浮窗与通知。");
        note.setTextColor(Color.parseColor("#6F8496"));
        note.setTextSize(12);
        note.setPadding(0, dp(16), 0, dp(10));
        root.addView(note);

        setContentView(scroll);
        updateStatus();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private Button button(String text, final Runnable onClick) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.parseColor("#E6EDF3"));
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#151E29"));
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        b.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onClick.run(); }
        });
        return b;
    }

    private void requestRuntime() {
        List<String> ask = new ArrayList<>();
        for (String p : DshPermissions.requestable()) {
            if ("android.permission.ACCESS_BACKGROUND_LOCATION".equals(p)) continue;
            if (!DshPermissions.granted(this, p)) ask.add(p);
        }
        if (ask.isEmpty()) {
            maybeAskBackground();
            updateStatus();
            return;
        }
        requestPermissions(ask.toArray(new String[0]), REQ_RUNTIME);
    }

    private void maybeAskBackground() {
        if (Build.VERSION.SDK_INT >= 29
                && DshPermissions.granted(this, "android.permission.ACCESS_FINE_LOCATION")
                && !DshPermissions.granted(this, "android.permission.ACCESS_BACKGROUND_LOCATION")) {
            requestPermissions(new String[]{"android.permission.ACCESS_BACKGROUND_LOCATION"}, REQ_BACKGROUND);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        updateStatus();
        if (requestCode == REQ_RUNTIME) {
            maybeAskBackground();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    private void updateStatus() {
        if (status == null) return;
        try {
            JSONObject s = DshPermissions.status(this);
            status.setText("运行时权限：" + s.optInt("runtime_granted") + " / " + s.optInt("runtime_total")
                    + "\n悬浮窗：" + (s.optBoolean("overlay") ? "已开" : "未开")
                    + "　所有文件：" + (s.optBoolean("all_files") ? "已开" : "未开")
                    + "　安装未知应用：" + (s.optBoolean("install_unknown_apps") ? "已开" : "未开")
                    + "\n修改系统设置：" + (s.optBoolean("write_settings") ? "已开" : "未开")
                    + "　使用情况访问：" + (s.optBoolean("usage_access") ? "已开" : "未开")
                    + "　电池优化忽略：" + (s.optBoolean("ignore_battery_optimizations") ? "已开" : "未开"));
        } catch (Throwable t) {
            status.setText("权限状态读取失败");
        }
    }

    @Override
    protected void onDestroy() {
        try {
            Intent show = new Intent(this, DshFloatService.class);
            show.setAction(DshFloatService.ACTION_SHOW_FLOAT);
            startService(show);
        } catch (Throwable ignored) { }
        super.onDestroy();
    }
}
