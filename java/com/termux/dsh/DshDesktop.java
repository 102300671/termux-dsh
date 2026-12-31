package com.termux.dsh;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;

/** Android-native desktop handoff: Android Intents + app ContentProvider, not xdg-open/termux-open. */
public final class DshDesktop {
    private static final String PROOT_ROOT =
            "/data/data/com.termux/files/usr/var/lib/proot-distro/containers/ubuntu/rootfs";
    private static final String TERMUX_HOME = "/data/data/com.termux/files/home";

    private DshDesktop() { }

    public static JSONObject open(Context c, String hostPath, String action) {
        JSONObject result = new JSONObject();
        try {
            File target = resolve(c, hostPath);
            String mode = "reveal".equals(action) ? "reveal" : "open";
            hideOverlay(c);
            if (target.isDirectory() || "reveal".equals(mode)) {
                reveal(c, target, hostPath);
            } else {
                openFile(c, target, hostPath);
            }
            result.put("ok", true);
            result.put("action", mode);
        } catch (Throwable t) {
            try {
                result.put("ok", false);
                result.put("error", t.getMessage() == null ? t.toString() : t.getMessage());
            } catch (Throwable ignored) { }
        }
        return result;
    }

    public static JSONObject status(Context c) {
        JSONObject r = new JSONObject();
        try {
            r.put("ok", true);
            r.put("available", true);
            r.put("provider", DshOpenProvider.AUTHORITY);
        } catch (Throwable ignored) { }
        return r;
    }

    private static void hideOverlay(Context c) {
        try {
            Intent i = new Intent(c, DshFloatService.class);
            i.setAction(DshFloatService.ACTION_HIDE_FLOAT);
            c.startService(i);
        } catch (Throwable ignored) { }
    }

    private static File resolve(Context c, String hostPath) throws IOException {
        if (hostPath == null || hostPath.isEmpty()) throw new IOException("empty path");
        File candidate = null;
        File direct = new File(hostPath);
        if (direct.exists()) candidate = direct;
        else if (hostPath.startsWith("/")) {
            File mapped = new File(PROOT_ROOT, hostPath);
            if (mapped.exists()) candidate = mapped;
        }
        if (candidate == null) throw new IOException("path not accessible: " + hostPath);
        File canonical = candidate.getCanonicalFile();
        String p = canonical.getPath();
        String ext = Environment.getExternalStorageDirectory().getCanonicalPath();
        boolean allowed = p.startsWith(PROOT_ROOT + "/") || p.startsWith(TERMUX_HOME + "/")
                || p.startsWith(ext + "/") || p.startsWith("/sdcard/")
                || p.startsWith("/storage/emulated/") || p.startsWith("/mnt/sdcard/");
        if (!allowed) throw new IOException("path outside allowed storage: " + hostPath);
        return canonical;
    }

    private static void openFile(Context c, File src, String hostPath) throws IOException {
        Uri uri = DshOpenProvider.uriFor(c, hostPath);
        String name = src.getName();
        Intent view = new Intent(Intent.ACTION_VIEW);
        view.setDataAndType(uri, DshDocumentsProvider.mimeFor(src));
        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        view.setClipData(ClipData.newUri(c.getContentResolver(), name, uri));
        Intent chooser = Intent.createChooser(view, "用安卓应用打开 " + name);
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            c.startActivity(chooser);
        } catch (ActivityNotFoundException e) {
            throw new IOException("没有可打开该文件的应用");
        }
    }

    private static void reveal(Context c, File target, String hostPath) throws IOException {
        // Android has no "reveal in folder": open the real parent directory via DocumentsProvider.
        String folderHost = target.isDirectory() ? hostPath : new File(hostPath).getParent();
        if (folderHost == null) throw new IOException("路径没有父目录");
        File folder = resolve(c, folderHost);
        if (folder == null || !folder.isDirectory()) throw new IOException("找不到所在文件夹");
        Uri uri = DshDocumentsProvider.uriForHostPath(folderHost);
        Intent view = new Intent(Intent.ACTION_VIEW);
        view.setDataAndType(uri, "vnd.android.document/directory");
        view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            c.startActivity(view);
        } catch (ActivityNotFoundException e) {
            throw new IOException("没有可用的安卓文件管理器");
        }
    }
}
