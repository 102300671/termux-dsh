package com.termux.dsh;

import android.content.Context;
import android.content.res.AssetManager;
import android.system.Os;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.concurrent.TimeUnit;

/**
 * Termux:Dsh 的虚拟屏集成。
 *
 * 虚拟屏核心是一个以 shell(uid 2000) 身份跑的 app_process 进程，本应用本身
 * 没有 shell 权限；但 Termux 里已经有可用的 adb（无线调试/本机 adb server），
 * 而且 Termux:Dsh 与 Termux 共享 UID，所以这里直接调用 Termux 的 adb，
 * 把随 APK 打包的 vscreen.jar 推到 /data/local/tmp 再以 shell 身份启动。
 */
public final class VscreenBridge {

    public static final int PORT = 8997;
    public static final String TOKEN_PATH = "/data/data/com.termux/files/home/.termux-dsh-vscreen.token";
    private static final String JAR_REMOTE = "/data/local/tmp/termux-dsh-vscreen.jar";
    private static final String JAR_ASSET = "vscreen.jar";
    private static final String MAIN_CLASS = "com.deepseek.harness.vscreen.Main";
    private static final String TERMUX_DATA = "/data/data/com.termux";
    private static final String TERMUX_HOME = TERMUX_DATA + "/files/home";
    private static final String TERMUX_PREFIX = TERMUX_DATA + "/files/usr";
    private static final String TERMUX_BASH = TERMUX_PREFIX + "/bin/bash";
    private static final String TERMUX_ADB = TERMUX_PREFIX + "/bin/adb";
    private static final String TAG = "TermuxDshVscreen";
    private static final Object SERVER_LOCK = new Object();
    private static String cachedSerial;

    private VscreenBridge() {
    }

    // ==================== token ====================

    public static String ensureToken(Context context) {
        try {
            File f = new File(TOKEN_PATH);
            if (f.isFile() && f.length() > 0) {
                String token = readText(f).trim();
                if (token.length() >= 16) {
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

    private static String readToken(Context context) {
        try {
            File f = new File(TOKEN_PATH);
            if (!f.isFile()) return "";
            return readText(f).trim();
        } catch (Throwable t) {
            return "";
        }
    }

    private static String readText(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        byte[] buf = new byte[(int) Math.min(f.length(), 8192L)];
        int n = in.read(buf);
        in.close();
        return n <= 0 ? "" : new String(buf, 0, n, StandardCharsets.UTF_8);
    }

    // ==================== health ====================

    private static String httpGet(String path, String token, int timeoutMs) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL("http://127.0.0.1:" + PORT + path);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("X-DSH-Token", token == null ? "" : token);
            int code = conn.getResponseCode();
            InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            if (is == null) return "";
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) >= 0) bos.write(buf, 0, n);
            is.close();
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static boolean isPingOk(Context context) {
        String token = readToken(context);
        if (token.length() < 16) return false;
        String body = httpGet("/vscreen/ping", token, 800);
        if (body.isEmpty()) return false;
        try {
            return new JSONObject(body).optBoolean("ok", false);
        } catch (Throwable t) {
            return false;
        }
    }

    /** 只做存活探测，不启动服务；用于服务存活心跳，避免虚拟屏被 60 秒看门狗误杀。 */
    public static void heartbeat(Context context) {
        try {
            if (isPingOk(context)) {
                httpGet("/vscreen/status", readToken(context), 2000);
            }
        } catch (Throwable ignored) {
        }
    }

    // ==================== adb / startup ====================

    private static String findSerial(Context context) {
        if (cachedSerial != null && !cachedSerial.isEmpty()) return cachedSerial;
        String out = runTermux(context, "export PATH=" + TERMUX_PREFIX + "/bin:$PATH; "
                + "adb devices", 10000);
        if (out == null) return null;
        for (String line : out.split("\n")) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("List of devices")) continue;
            if (line.startsWith("adb") || line.startsWith("* daemon")) continue;
            String[] parts = line.split("\\s+");
            if (parts.length >= 2 && "device".equals(parts[1])) {
                cachedSerial = parts[0];
                return cachedSerial;
            }
        }
        return null;
    }

    private static String runTermux(Context context, String command, long timeoutMs) {
        Process p = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(TERMUX_BASH, "-lc", command);
            pb.directory(new File(TERMUX_HOME));
            pb.environment().put("HOME", TERMUX_HOME);
            pb.environment().put("PREFIX", TERMUX_PREFIX);
            pb.environment().put("TMPDIR", TERMUX_PREFIX + "/tmp");
            pb.environment().put("PATH", TERMUX_PREFIX + "/bin:/system/bin:/system/xbin");
            pb.environment().put("LD_LIBRARY_PATH", TERMUX_PREFIX + "/lib");
            pb.redirectErrorStream(true);
            p = pb.start();
            final InputStream in = p.getInputStream();
            final ByteArrayOutputStream bos = new ByteArrayOutputStream();
            Thread reader = new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = in.read(buf)) >= 0) bos.write(buf, 0, n);
                    } catch (Throwable ignored) { }
                }
            }, "vscreen-adb-read");
            reader.setDaemon(true);
            reader.start();
            boolean ended = p.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            if (!ended) {
                try { p.destroy(); } catch (Throwable ignored) { }
                return null;
            }
            try { reader.join(1500); } catch (Throwable ignored) { }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            Log.e(TAG, "runTermux failed", t);
            if (p != null) { try { p.destroy(); } catch (Throwable ignored) { } }
            return null;
        }
    }

    private static File copyAsset(Context context) throws Exception {
        File out = new File(context.getFilesDir(), JAR_ASSET);
        AssetManager am = context.getAssets();
        InputStream in = am.open(JAR_ASSET);
        FileOutputStream fos = new FileOutputStream(out);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) >= 0) fos.write(buf, 0, n);
        fos.close();
        in.close();
        return out;
    }

    private static String err(String msg) {
        try {
            JSONObject o = new JSONObject();
            o.put("ok", false);
            o.put("error", msg);
            return o.toString();
        } catch (Throwable t) {
            return "{\"ok\":false,\"error\":\"vscreen error\"}";
        }
    }

    /**
     * 保证虚拟屏服务在本机运行。返回 null 表示成功，否则返回错误 JSON 字符串。
     * 只有 shell 身份才能 createVirtualDisplay；这里通过 Termux 的 adb shell 启动。
     */
    private static String ensureServer(Context context) {
        synchronized (SERVER_LOCK) {
            if (isPingOk(context)) return null;
            String token = ensureToken(context);
            if (token.length() < 16) return err("无法生成虚拟屏令牌");
            if (!new File(TERMUX_ADB).exists() || !new File(TERMUX_BASH).exists()) {
                return err("找不到 Termux 的 adb/bash，无法启动虚拟屏服务");
            }
            String serial = findSerial(context);
            if (serial == null) {
                return err("Termux 的 adb 没有已连接的设备；请先在 Termux 里 adb connect/无线调试连接本机");
            }
            File localJar;
            try {
                localJar = copyAsset(context);
            } catch (Throwable t) {
                return err("APK 内缺少 vscreen.jar: " + t.getMessage());
            }
            String push = "export PATH=" + TERMUX_PREFIX + "/bin:$PATH; "
                    + "adb -s " + serial + " push " + quote(localJar.getAbsolutePath()) + " " + JAR_REMOTE;
            String pushOut = runTermux(context, push, 20000);
            if (pushOut == null) return err("adb push 超时");
            String remoteCmd = "nohup app_process -Djava.class.path=" + JAR_REMOTE
                    + " /system/bin " + MAIN_CLASS + " --port " + PORT
                    + " --token " + token + " >/dev/null 2>&1 &";
            String start = "export PATH=" + TERMUX_PREFIX + "/bin:$PATH; "
                    + "adb -s " + serial + " shell " + quote(remoteCmd);
            String startOut = runTermux(context, start, 15000);
            long deadline = System.currentTimeMillis() + 30000;
            while (System.currentTimeMillis() < deadline) {
                if (isPingOk(context)) return null;
                try { Thread.sleep(350); } catch (InterruptedException e) { break; }
            }
            String log = "";
            String logCmd = "export PATH=" + TERMUX_PREFIX + "/bin:$PATH; "
                    + "adb -s " + serial + " shell 'tail -8 /data/local/tmp/vscreen.log 2>/dev/null'";
            String l = runTermux(context, logCmd, 5000);
            if (l != null) log = l;
            try {
                JSONObject o = new JSONObject();
                o.put("ok", false);
                o.put("error", "虚拟屏服务启动失败（adb push/启动后未通过 ping）");
                o.put("push", trim(pushOut, 500));
                o.put("start", trim(startOut, 500));
                o.put("log", trim(log, 800));
                return o.toString();
            } catch (Throwable t) {
                return err("虚拟屏服务启动失败");
            }
        }
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        s = s.trim();
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static String quote(String s) {
        return "'" + s.replace("'", "'\"'\"'") + "'";
    }

    // ==================== public proxy ====================

    /** 通过 Termux:Dsh 的本地 HTTP/JS 接口代理 vscreen 的 GET API。 */
    public static String proxy(Context context, String path, String query) {
        if (path == null || !path.startsWith("/vscreen/")) return err("bad vscreen path");
        String e = ensureServer(context);
        if (e != null) return e;
        String full = path + (query == null || query.isEmpty() ? "" : "?" + query);
        String body = httpGet(full, readToken(context), 20000);
        if (body == null || body.isEmpty()) return err("虚拟屏服务无响应");
        return body;
    }

    public static String status(Context context) {
        return proxy(context, "/vscreen/status", "");
    }

    public static String ping(Context context) {
        return proxy(context, "/vscreen/ping", "");
    }

    public static String create(Context context, int width, int height, int dpi) {
        return proxy(context, "/vscreen/create", "width=" + width + "&height=" + height + "&dpi=" + dpi);
    }

    public static String launch(Context context, String pkg) {
        try {
            return proxy(context, "/vscreen/launch", "pkg=" + URLEncoder.encode(pkg == null ? "" : pkg, "UTF-8"));
        } catch (Throwable t) {
            return err("bad package");
        }
    }

    public static String see(Context context, int grid) {
        return proxy(context, "/vscreen/see", "grid=" + grid);
    }

    public static String preview(Context context) {
        return proxy(context, "/vscreen/preview", "");
    }

    public static String tapFraction(Context context, float fx, float fy) {
        return proxy(context, "/vscreen/tap", "fx=" + fx + "&fy=" + fy);
    }

    public static String tapPixels(Context context, int x, int y) {
        return proxy(context, "/vscreen/tap", "x=" + x + "&y=" + y);
    }

    public static String swipeFraction(Context context, float fx1, float fy1, float fx2, float fy2, int dur) {
        return proxy(context, "/vscreen/swipe", "fx1=" + fx1 + "&fy1=" + fy1 + "&fx2=" + fx2
                + "&fy2=" + fy2 + "&dur=" + dur);
    }

    public static String swipePixels(Context context, int x1, int y1, int x2, int y2, int dur) {
        return proxy(context, "/vscreen/swipe", "x1=" + x1 + "&y1=" + y1 + "&x2=" + x2
                + "&y2=" + y2 + "&dur=" + dur);
    }

    public static String key(Context context, int keycode) {
        return proxy(context, "/vscreen/key", "keycode=" + keycode);
    }

    public static String close(Context context) {
        return proxy(context, "/vscreen/close", "");
    }
}
