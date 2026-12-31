package com.termux.dsh;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.system.Os;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

public final class DshNotifier {

    public static final String TAG = "TermuxDshNotify";
    public static final String TOKEN_PATH = "/data/data/com.termux/files/home/.termux-dsh-notify.token";
    public static final int HTTP_PORT = 3097;
    public static final String ACTION_NOTIFY = "com.termux.dsh.action.NOTIFY";
    public static final String ACTION_NOTIFY_OPTION = "com.termux.dsh.action.NOTIFY_OPTION";
    public static final String RESULT_DIR = "/data/data/com.termux/files/home/.termux-dsh-notify-results";
    public static final String CHANNEL_ALERTS = "dsh_alerts";
    public static final String CHANNEL_FLOAT = "dsh_float";

    private DshNotifier() {
    }

    public static String ensureToken(Context context) {
        try {
            File f = new File(TOKEN_PATH);
            if (f.isFile() && f.length() > 0) {
                String token = readFile(f).trim();
                if (token.length() > 0) {
                    try { Os.chmod(TOKEN_PATH, 0600); } catch (Throwable ignored) { }
                    return token;
                }
            }
            byte[] rnd = new byte[32];
            new SecureRandom().nextBytes(rnd);
            StringBuilder sb = new StringBuilder();
            for (byte b : rnd) sb.append(String.format("%02x", b & 0xff));
            String token = sb.toString();
            f.getParentFile().mkdirs();
            FileOutputStream fos = new FileOutputStream(f);
            fos.write((token + "\n").getBytes(StandardCharsets.UTF_8));
            fos.close();
            try { Os.chmod(TOKEN_PATH, 0600); } catch (Throwable ignored) { }
            return token;
        } catch (Throwable t) {
            Log.e(TAG, "ensureToken failed", t);
            return "";
        }
    }

    public static String readToken(Context context) {
        try {
            File f = new File(TOKEN_PATH);
            if (!f.isFile()) return "";
            return readFile(f).trim();
        } catch (Throwable t) {
            return "";
        }
    }

    private static String readFile(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        byte[] buf = new byte[(int) Math.min(f.length(), 4096L)];
        int n = in.read(buf);
        in.close();
        if (n <= 0) return "";
        return new String(buf, 0, n, StandardCharsets.UTF_8);
    }

    public static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel alerts = new NotificationChannel(CHANNEL_ALERTS,
                "Termux:Dsh 通知", NotificationManager.IMPORTANCE_HIGH);
        alerts.setDescription("DSH 插件触发的事件通知");
        alerts.enableVibration(true);
        alerts.setShowBadge(true);
        nm.createNotificationChannel(alerts);

        NotificationChannel floating = new NotificationChannel(CHANNEL_FLOAT,
                "Termux:Dsh 悬浮窗", NotificationManager.IMPORTANCE_LOW);
        floating.setDescription("悬浮窗前台服务保活通知");
        nm.createNotificationChannel(floating);
    }

    public static void post(Context context, String title, String content, int id, String tag) {
        post(context, title, content, id, tag, null, "");
    }

    public static String normalizeResultKey(String raw, int id, String tag) {
        String base = raw == null ? "" : raw.trim();
        if (base.isEmpty()) base = (tag != null && !tag.isEmpty() ? tag + "-" : "") + id;
        String safe = base.replaceAll("[^A-Za-z0-9._-]", "_");
        if (safe.length() > 80) safe = safe.substring(0, 80);
        if (safe.isEmpty()) safe = "notification-" + id;
        return safe;
    }

    public static File resultFile(String key) {
        return new File(RESULT_DIR, normalizeResultKey(key, 1001, "") + ".json");
    }

    public static void writeOptionResult(Context context, String key, JSONObject result) {
        try {
            File dir = new File(RESULT_DIR);
            if (!dir.isDirectory()) dir.mkdirs();
            try { Os.chmod(RESULT_DIR, 0700); } catch (Throwable ignored) { }
            File f = resultFile(key);
            FileOutputStream out = new FileOutputStream(f);
            out.write(result.toString().getBytes(StandardCharsets.UTF_8));
            out.close();
            try { Os.chmod(f.getAbsolutePath(), 0600); } catch (Throwable ignored) { }
        } catch (Throwable t) {
            Log.e(TAG, "write option result failed", t);
        }
    }

    public static JSONObject readOptionResult(String key) {
        try {
            File f = resultFile(key);
            if (!f.isFile() || f.length() > 65536L) return null;
            FileInputStream in = new FileInputStream(f);
            byte[] buf = new byte[(int) f.length()];
            int n = 0;
            while (n < buf.length) {
                int r = in.read(buf, n, buf.length - n);
                if (r < 0) break;
                n += r;
            }
            in.close();
            if (n <= 0) return null;
            return new JSONObject(new String(buf, 0, n, StandardCharsets.UTF_8));
        } catch (Throwable t) {
            return null;
        }
    }

    public static void clearOptionResult(String key) {
        try { resultFile(key).delete(); } catch (Throwable ignored) { }
    }

    public static void cancelNotification(Context context, int id, String tag) {
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (tag != null && !tag.isEmpty()) nm.cancel(tag, id);
            else nm.cancel(id);
        } catch (Throwable ignored) { }
    }

    public static void post(Context context, String title, String content, int id, String tag,
                            JSONArray options, String resultKey) {
        if (title == null || title.trim().isEmpty()) title = "Termux:Dsh";
        if (content == null) content = "";
        if (id <= 0) id = 1001;
        ensureChannels(context);
        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) piFlags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent contentIntent = PendingIntent.getActivity(context, 0, open, piFlags);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(context, CHANNEL_ALERTS);
        } else {
            b = new Notification.Builder(context);
            b.setPriority(Notification.PRIORITY_HIGH);
        }
        b.setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(content)
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .setShowWhen(true);
        boolean hasOptions = false;
        if (options != null && options.length() > 0) {
            String token = readToken(context);
            if (token.isEmpty()) token = ensureToken(context);
            String key = normalizeResultKey(resultKey, id, tag);
            int count = Math.min(options.length(), 5);
            for (int i = 0; i < count; i++) {
                String label = "";
                String optId = "";
                Object item = options.opt(i);
                if (item instanceof JSONObject) {
                    JSONObject obj = (JSONObject) item;
                    label = obj.optString("label", obj.optString("title", obj.optString("text", "")));
                    optId = obj.optString("id", obj.optString("value", "option-" + (i + 1)));
                } else if (item != null) {
                    label = String.valueOf(item);
                    optId = "option-" + (i + 1);
                }
                label = label == null ? "" : label.trim();
                if (label.isEmpty()) continue;
                if (label.length() > 60) label = label.substring(0, 60);
                Intent optIntent = new Intent(context, NotifyReceiver.class);
                optIntent.setAction(ACTION_NOTIFY_OPTION);
                optIntent.putExtra("token", token);
                optIntent.putExtra("id", id);
                optIntent.putExtra("tag", tag == null ? "" : tag);
                optIntent.putExtra("resultKey", key);
                optIntent.putExtra("optionId", optId);
                optIntent.putExtra("optionLabel", label);
                optIntent.putExtra("title", title);
                optIntent.putExtra("content", content);
                int req = 60000 + (Math.abs((key + "#" + id + "#" + tag).hashCode()) % 100000) * 10 + i;
                PendingIntent optionPi = PendingIntent.getBroadcast(context, req, optIntent, piFlags);
                b.addAction(new Notification.Action.Builder(R.mipmap.ic_launcher, label, optionPi).build());
                hasOptions = true;
            }
        }
        if (content.length() > 80 || hasOptions) {
            b.setStyle(new Notification.BigTextStyle().bigText(content));
        }
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        try {
            if (tag != null && !tag.isEmpty()) {
                nm.notify(tag, id, b.build());
            } else {
                nm.notify(id, b.build());
            }
        } catch (Throwable t) {
            Log.e(TAG, "post notification failed", t);
        }
    }
}
