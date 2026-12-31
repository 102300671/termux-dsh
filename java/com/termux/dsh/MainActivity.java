package com.termux.dsh;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {

    private boolean waitingForPermission = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Settings.canDrawOverlays(this)) {
            startFloatService();
            finish();
            return;
        }
        showPermissionScreen();
    }

    private void showPermissionScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.parseColor("#0B0F14"));
        int pad = dp(28);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Termux:Dsh");
        title.setTextColor(Color.parseColor("#E6EDF3"));
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("把 DSH 前端作为 Termux:Float 风格的悬浮窗运行，直接复用 Termux 的 Ubuntu 环境。");
        sub.setTextColor(Color.parseColor("#8FA3B3"));
        sub.setTextSize(15);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(12), 0, dp(28));
        root.addView(sub);

        TextView hint = new TextView(this);
        hint.setText("首次使用需要授予“显示在其他应用的上层”权限；授权后回到本页即可启动悬浮窗。");
        hint.setTextColor(Color.parseColor("#9FB3C8"));
        hint.setTextSize(14);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, 0, 0, dp(20));
        root.addView(hint);

        Button button = new Button(this);
        button.setText("授予悬浮窗权限");
        button.setTextColor(Color.WHITE);
        button.setAllCaps(false);
        button.setTextSize(16);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#00BFA5"));
        bg.setCornerRadius(dp(24));
        button.setBackground(bg);
        button.setPadding(dp(20), dp(12), dp(20), dp(12));
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                waitingForPermission = true;
                Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                try {
                    startActivity(i);
                } catch (Exception e) {
                    // fall back to general settings
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
                }
            }
        });
        root.addView(button);

        TextView note = new TextView(this);
        note.setText("也可以手动到：设置 → 应用 → Termux:Dsh → 悬浮窗/显示在其他应用上层");
        note.setTextColor(Color.parseColor("#6F8496"));
        note.setTextSize(12);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, dp(20), 0, 0);
        root.addView(note);

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (waitingForPermission && Settings.canDrawOverlays(this)) {
            waitingForPermission = false;
            startFloatService();
            finish();
        }
    }

    private void startFloatService() {
        Intent i = new Intent(this, DshFloatService.class);
        i.setAction(DshFloatService.ACTION_SHOW_FLOAT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(i);
        } else {
            startService(i);
        }
        finish();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
