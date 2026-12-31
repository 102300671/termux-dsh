package com.termux.dsh;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.ContactsContract;
import android.telephony.SmsManager;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

public final class DshCapabilities {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private DshCapabilities() {
    }

    public static void toast(final Context c, final String text) {
        if (text == null) return;
        MAIN.post(new Runnable() {
            @Override public void run() {
                try { Toast.makeText(c.getApplicationContext(), text, Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) { }
            }
        });
    }

    public static void vibrate(Context c, long ms) {
        try {
            Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            if (ms <= 0) ms = 200;
            if (ms > 5000) ms = 5000;
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                v.vibrate(ms);
            }
        } catch (Throwable ignored) { }
    }

    public static void setClipboard(Context c, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Termux:Dsh", text == null ? "" : text));
        } catch (Throwable ignored) { }
    }

    public static String getClipboard(Context c) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()) {
                ClipData clip = cm.getPrimaryClip();
                if (clip != null && clip.getItemCount() > 0) {
                    CharSequence s = clip.getItemAt(0).coerceToText(c);
                    return s == null ? "" : s.toString();
                }
            }
        } catch (Throwable ignored) { }
        return "";
    }

    public static void openUrl(final Context c, final String url) {
        if (url == null || url.isEmpty()) return;
        MAIN.post(new Runnable() {
            @Override public void run() {
                try {
                    Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    c.startActivity(i);
                } catch (Throwable t) { Log.w(DshNotifier.TAG, "openUrl failed", t); }
            }
        });
    }

    public static void shareText(final Context c, final String text) {
        MAIN.post(new Runnable() {
            @Override public void run() {
                try {
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("text/plain");
                    i.putExtra(Intent.EXTRA_TEXT, text == null ? "" : text);
                    Intent chooser = Intent.createChooser(i, "分享");
                    chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    c.startActivity(chooser);
                } catch (Throwable t) { Log.w(DshNotifier.TAG, "share failed", t); }
            }
        });
    }

    public static void requestPermissions(final Context c) {
        MAIN.post(new Runnable() {
            @Override public void run() {
                try {
                    Intent i = new Intent(c, PermissionActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    c.startActivity(i);
                } catch (Throwable t) { Log.w(DshNotifier.TAG, "start permission activity failed", t); }
            }
        });
    }

    public static void cancelNotification(Context c, int id) {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(id);
        } catch (Throwable ignored) { }
    }

    public static String deviceInfo(Context c) {
        JSONObject o = new JSONObject();
        try {
            o.put("model", Build.MODEL);
            o.put("brand", Build.BRAND);
            o.put("manufacturer", Build.MANUFACTURER);
            o.put("sdk", Build.VERSION.SDK_INT);
            o.put("release", Build.VERSION.RELEASE);
            try {
                Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (b != null) {
                    int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                    int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                    if (level >= 0 && scale > 0) o.put("battery_percent", (int) (level * 100 / scale));
                    o.put("charging", b.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING
                            || b.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_FULL);
                }
            } catch (Throwable ignored) { }
        } catch (Throwable ignored) { }
        return o.toString();
    }

    public static String locationInfo(Context c) {
        JSONObject o = new JSONObject();
        try {
            if (!DshPermissions.granted(c, "android.permission.ACCESS_FINE_LOCATION")
                    && !DshPermissions.granted(c, "android.permission.ACCESS_COARSE_LOCATION")) {
                o.put("ok", false);
                o.put("error", "location permission not granted");
                return o.toString();
            }
            LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) {
                o.put("ok", false);
                o.put("error", "no location service");
                return o.toString();
            }
            Location best = null;
            List<String> providers = lm.getProviders(true);
            for (String p : providers) {
                try {
                    Location l = lm.getLastKnownLocation(p);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                } catch (Throwable ignored) { }
            }
            if (best == null) {
                o.put("ok", false);
                o.put("error", "no last known location");
            } else {
                o.put("ok", true);
                o.put("lat", best.getLatitude());
                o.put("lon", best.getLongitude());
                o.put("accuracy", best.getAccuracy());
                o.put("time", best.getTime());
                o.put("provider", best.getProvider());
            }
        } catch (Throwable t) {
            try { o.put("ok", false); o.put("error", String.valueOf(t.getMessage())); } catch (Throwable ignored) { }
        }
        return o.toString();
    }

    public static String permissionStatus(Context c) {
        return DshPermissions.status(c).toString();
    }

    public static String sendSms(Context c, String address, String text) {
        JSONObject o = new JSONObject();
        try {
            if (!DshPermissions.granted(c, "android.permission.SEND_SMS")) {
                o.put("ok", false);
                o.put("error", "SEND_SMS permission not granted");
                return o.toString();
            }
            if (address == null || address.isEmpty()) {
                o.put("ok", false);
                o.put("error", "empty address");
                return o.toString();
            }
            SmsManager sm = SmsManager.getDefault();
            sm.sendTextMessage(address, null, text == null ? "" : text, null, null);
            o.put("ok", true);
        } catch (Throwable t) {
            try { o.put("ok", false); o.put("error", String.valueOf(t.getMessage())); } catch (Throwable ignored) { }
        }
        return o.toString();
    }

    public static String contacts(Context c) {
        JSONObject o = new JSONObject();
        try {
            if (!DshPermissions.granted(c, "android.permission.READ_CONTACTS")) {
                o.put("ok", false);
                o.put("error", "READ_CONTACTS permission not granted");
                return o.toString();
            }
            JSONArray arr = new JSONArray();
            android.database.Cursor cur = c.getContentResolver().query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                            ContactsContract.CommonDataKinds.Phone.NUMBER},
                    null, null,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
            if (cur != null) {
                int nameIdx = cur.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
                int numIdx = cur.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
                while (arr.length() < 200 && cur.moveToNext()) {
                    JSONObject row = new JSONObject();
                    row.put("name", nameIdx >= 0 ? cur.getString(nameIdx) : "");
                    row.put("number", numIdx >= 0 ? cur.getString(numIdx) : "");
                    arr.put(row);
                }
                cur.close();
            }
            o.put("ok", true);
            o.put("contacts", arr);
        } catch (Throwable t) {
            try { o.put("ok", false); o.put("error", String.valueOf(t.getMessage())); } catch (Throwable ignored) { }
        }
        return o.toString();
    }

    public static String installedApps(Context c) {
        JSONObject o = new JSONObject();
        try {
            PackageManager pm = c.getPackageManager();
            List<ApplicationInfo> apps = pm.getInstalledApplications(0);
            JSONArray arr = new JSONArray();
            for (ApplicationInfo ai : apps) {
                if (arr.length() >= 300) break;
                JSONObject row = new JSONObject();
                row.put("package", ai.packageName);
                row.put("label", String.valueOf(pm.getApplicationLabel(ai)));
                arr.put(row);
            }
            o.put("ok", true);
            o.put("apps", arr);
        } catch (Throwable t) {
            try { o.put("ok", false); o.put("error", String.valueOf(t.getMessage())); } catch (Throwable ignored) { }
        }
        return o.toString();
    }

    public static String accounts(Context c) {
        JSONObject o = new JSONObject();
        try {
            if (!DshPermissions.granted(c, "android.permission.GET_ACCOUNTS")) {
                o.put("ok", false);
                o.put("error", "GET_ACCOUNTS permission not granted");
                return o.toString();
            }
            AccountManager am = AccountManager.get(c);
            Account[] accounts = am.getAccounts();
            JSONArray arr = new JSONArray();
            for (Account a : accounts) {
                JSONObject row = new JSONObject();
                row.put("name", a.name);
                row.put("type", a.type);
                arr.put(row);
            }
            o.put("ok", true);
            o.put("accounts", arr);
        } catch (Throwable t) {
            try { o.put("ok", false); o.put("error", String.valueOf(t.getMessage())); } catch (Throwable ignored) { }
        }
        return o.toString();
    }
}
