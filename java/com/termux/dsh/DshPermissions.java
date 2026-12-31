package com.termux.dsh;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public final class DshPermissions {

    private DshPermissions() {
    }

    public static List<String> runtimeList() {
        List<String> l = new ArrayList<>();
        l.add("android.permission.CAMERA");
        l.add("android.permission.RECORD_AUDIO");
        l.add("android.permission.ACCESS_FINE_LOCATION");
        l.add("android.permission.ACCESS_COARSE_LOCATION");
        l.add("android.permission.READ_EXTERNAL_STORAGE");
        l.add("android.permission.WRITE_EXTERNAL_STORAGE");
        l.add("android.permission.READ_CONTACTS");
        l.add("android.permission.WRITE_CONTACTS");
        l.add("android.permission.READ_CALENDAR");
        l.add("android.permission.WRITE_CALENDAR");
        l.add("android.permission.READ_PHONE_STATE");
        l.add("android.permission.READ_CALL_LOG");
        l.add("android.permission.WRITE_CALL_LOG");
        l.add("android.permission.CALL_PHONE");
        l.add("android.permission.READ_SMS");
        l.add("android.permission.RECEIVE_SMS");
        l.add("android.permission.SEND_SMS");
        l.add("android.permission.RECEIVE_MMS");
        l.add("android.permission.GET_ACCOUNTS");
        l.add("android.permission.BODY_SENSORS");
        if (Build.VERSION.SDK_INT >= 26) {
            l.add("android.permission.READ_PHONE_NUMBERS");
            l.add("android.permission.ANSWER_PHONE_CALLS");
        }
        if (Build.VERSION.SDK_INT >= 29) {
            l.add("android.permission.ACTIVITY_RECOGNITION");
            l.add("android.permission.ACCESS_MEDIA_LOCATION");
        }
        if (Build.VERSION.SDK_INT >= 31) {
            l.add("android.permission.BLUETOOTH_SCAN");
            l.add("android.permission.BLUETOOTH_CONNECT");
            l.add("android.permission.BLUETOOTH_ADVERTISE");
        }
        if (Build.VERSION.SDK_INT >= 33) {
            l.add("android.permission.POST_NOTIFICATIONS");
            l.add("android.permission.READ_MEDIA_IMAGES");
            l.add("android.permission.READ_MEDIA_VIDEO");
            l.add("android.permission.READ_MEDIA_AUDIO");
        }
        return l;
    }

    public static String[] requestable() {
        List<String> l = runtimeList();
        if (Build.VERSION.SDK_INT >= 29) {
            l.add("android.permission.ACCESS_BACKGROUND_LOCATION");
        }
        return l.toArray(new String[0]);
    }

    public static boolean granted(Context c, String perm) {
        try {
            return c.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static int grantedCount(Context c) {
        int n = 0;
        for (String p : runtimeList()) if (granted(c, p)) n++;
        return n;
    }

    public static JSONObject status(Context c) {
        JSONObject o = new JSONObject();
        try {
            o.put("runtime_granted", grantedCount(c));
            o.put("runtime_total", runtimeList().size());
            o.put("overlay", Settings.canDrawOverlays(c));
            o.put("write_settings", Build.VERSION.SDK_INT < 23 || Settings.System.canWrite(c));
            boolean allFiles = true;
            if (Build.VERSION.SDK_INT >= 30) {
                try { allFiles = Environment.isExternalStorageManager(); } catch (Throwable t) { allFiles = false; }
            }
            o.put("all_files", allFiles);
            boolean installUnknown = true;
            if (Build.VERSION.SDK_INT >= 26) {
                try { installUnknown = c.getPackageManager().canRequestPackageInstalls(); } catch (Throwable t) { installUnknown = false; }
            }
            o.put("install_unknown_apps", installUnknown);
            try {
                android.app.AppOpsManager aom = (android.app.AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
                int mode = aom.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), c.getPackageName());
                o.put("usage_access", mode == android.app.AppOpsManager.MODE_ALLOWED);
            } catch (Throwable t) {
                o.put("usage_access", false);
            }
            boolean ignoreBattery = false;
            try {
                android.os.PowerManager pm = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
                ignoreBattery = pm.isIgnoringBatteryOptimizations(c.getPackageName());
            } catch (Throwable ignored) { }
            o.put("ignore_battery_optimizations", ignoreBattery);
            o.put("runtime_permissions", new JSONArray(runtimeList()));
        } catch (Throwable ignored) { }
        return o;
    }

    public static void openOverlaySettings(Activity a) {
        try {
            a.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + a.getPackageName())));
        } catch (Throwable t) {
            try { a.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)); } catch (Throwable ignored) { }
        }
    }

    public static void openAllFilesSettings(Activity a) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + a.getPackageName())));
                return;
            }
        } catch (Throwable ignored) { }
        openAppDetails(a);
    }

    public static void openInstallUnknownSettings(Activity a) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + a.getPackageName())));
                return;
            }
        } catch (Throwable ignored) { }
        openAppDetails(a);
    }

    public static void openWriteSettings(Activity a) {
        try {
            a.startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:" + a.getPackageName())));
        } catch (Throwable t) {
            openAppDetails(a);
        }
    }

    public static void openUsageAccess(Activity a) {
        try { a.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); } catch (Throwable ignored) { }
    }

    public static void openIgnoreBattery(Activity a) {
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + a.getPackageName()));
            a.startActivity(i);
        } catch (Throwable t) {
            try { a.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); } catch (Throwable ignored) { }
        }
    }

    public static void openNotificationPolicy(Activity a) {
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                a.startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
            } else {
                openAppDetails(a);
            }
        } catch (Throwable t) {
            openAppDetails(a);
        }
    }

    public static void openExactAlarm(Activity a) {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                a.startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:" + a.getPackageName())));
                return;
            }
        } catch (Throwable ignored) { }
        openAppDetails(a);
    }

    public static void openAppDetails(Activity a) {
        try {
            a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + a.getPackageName())));
        } catch (Throwable ignored) { }
    }
}
