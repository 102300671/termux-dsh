package com.termux.dsh;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class NotifyHttpServer {
    private final Context context;
    private volatile boolean running = false;
    private ServerSocket server;

    public NotifyHttpServer(Context context) {
        this.context = context.getApplicationContext();
    }

    public void start() {
        running = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "dsh-native-http");
        t.setDaemon(true);
        t.start();
    }

    public void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (Throwable ignored) { }
    }

    private void loop() {
        try {
            ServerSocket ss = new ServerSocket(DshNotifier.HTTP_PORT, 8,
                    InetAddress.getByName("127.0.0.1"));
            server = ss;
            Log.i(DshNotifier.TAG, "native api listening on 127.0.0.1:" + DshNotifier.HTTP_PORT);
            while (running) {
                Socket s;
                try {
                    s = ss.accept();
                } catch (Throwable e) {
                    if (!running) break;
                    continue;
                }
                try {
                    handle(s);
                } catch (Throwable e) {
                    Log.w(DshNotifier.TAG, "handle request failed", e);
                } finally {
                    try { s.close(); } catch (Throwable ignored) { }
                }
            }
        } catch (Throwable e) {
            Log.e(DshNotifier.TAG, "native server failed", e);
        }
    }

    private void handle(Socket s) throws Exception {
        s.setSoTimeout(5000);
        InputStream in = s.getInputStream();
        OutputStream out = s.getOutputStream();
        BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String request = br.readLine();
        if (request == null) return;
        String[] parts = request.split(" ");
        Map<String, String> headers = new HashMap<>();
        String line;
        while ((line = br.readLine()) != null && !line.isEmpty()) {
            int idx = line.indexOf(':');
            if (idx > 0) headers.put(line.substring(0, idx).trim().toLowerCase(Locale.ROOT),
                    line.substring(idx + 1).trim());
        }
        int length = 0;
        try {
            if (headers.containsKey("content-length")) length = Integer.parseInt(headers.get("content-length"));
        } catch (Throwable ignored) { }
        if (length < 0 || length > 65536) length = 65536;
        StringBuilder body = new StringBuilder();
        int remaining = length;
        while (remaining > 0) {
            char[] cbuf = new char[Math.min(remaining, 4096)];
            int r = br.read(cbuf, 0, cbuf.length);
            if (r < 0) break;
            body.append(cbuf, 0, r);
            remaining -= r;
        }
        String token = headers.get("x-dsh-token");
        if (token == null) {
            String auth = headers.get("authorization");
            if (auth != null && auth.startsWith("Bearer ")) token = auth.substring(7).trim();
        }
        String expected = DshNotifier.ensureToken(context);
        if (token == null || !expected.equals(token)) {
            respond(out, 401, "{\"ok\":false,\"error\":\"bad token\"}");
            return;
        }
        if (parts.length < 2) {
            respond(out, 400, "{\"ok\":false,\"error\":\"bad request\"}");
            return;
        }
        String target = parts[1];
        String query = "";
        int qi = target.indexOf('?');
        if (qi >= 0) {
            query = target.substring(qi + 1);
            target = target.substring(0, qi);
        }
        String path = target;
        if (path.length() > 1 && path.endsWith("/")) path = path.substring(0, path.length() - 1);
        if (path.startsWith("/vscreen/")) {
            respond(out, 200, VscreenBridge.proxy(context, path, query));
            return;
        }
        JSONObject req = new JSONObject();
        if (body.length() > 0) {
            try {
                req = new JSONObject(body.toString());
            } catch (Throwable e) {
                respond(out, 400, "{\"ok\":false,\"error\":\"bad json\"}");
                return;
            }
        }
        String result;
        if ("/ui/state".equals(path)) {
            respond(out, 200, DshUiState.toJson().toString());
            return;
        }
        if ("/notify/result".equals(path)) {
            Map<String, String> params = parseQuery(query);
            String key = params.get("key");
            int rid = 1001;
            try { rid = Integer.parseInt(params.get("id")); } catch (Throwable ignored) { }
            String rtag = params.get("tag");
            if (key == null || key.isEmpty()) key = DshNotifier.normalizeResultKey("", rid, rtag);
            JSONObject found = DshNotifier.readOptionResult(key);
            if (params.get("clear") != null && !"0".equals(params.get("clear"))) {
                DshNotifier.clearOptionResult(key);
            }
            if (found == null) respond(out, 404, "{\"ok\":false,\"error\":\"no result\"}");
            else respond(out, 200, found.toString());
            return;
        }
        if ("/notify".equals(path)) {
            String title = req.optString("title", "Termux:Dsh");
            String content = req.optString("content", null);
            if (content == null || content.isEmpty()) content = req.optString("message", "");
            if (content == null || content.isEmpty()) content = req.optString("text", "");
            int id = req.optInt("id", 1001);
            String tag = req.optString("tag", "");
            JSONArray options = req.optJSONArray("options");
            String resultKey = req.optString("resultKey", "");
            DshNotifier.post(context, title, content, id, tag, options, resultKey);
            JSONObject r = new JSONObject();
            r.put("ok", true);
            if (options != null && options.length() > 0) {
                r.put("resultKey", DshNotifier.normalizeResultKey(resultKey, id, tag));
                r.put("options", Math.min(options.length(), 5));
            }
            result = r.toString();
        } else if ("/toast".equals(path)) {
            DshCapabilities.toast(context, req.optString("text", req.optString("content", "")));
            result = "{\"ok\":true}";
        } else if ("/vibrate".equals(path)) {
            DshCapabilities.vibrate(context, req.optLong("ms", 200));
            result = "{\"ok\":true}";
        } else if ("/clipboard/set".equals(path)) {
            DshCapabilities.setClipboard(context, req.optString("text", ""));
            result = "{\"ok\":true}";
        } else if ("/clipboard/get".equals(path)) {
            JSONObject r = new JSONObject();
            r.put("ok", true);
            r.put("text", DshCapabilities.getClipboard(context));
            result = r.toString();
        } else if ("/open".equals(path)) {
            DshCapabilities.openUrl(context, req.optString("url", ""));
            result = "{\"ok\":true}";
        } else if ("/desktop/open".equals(path)) {
            result = DshDesktop.open(context, req.optString("path", ""), req.optString("action", "open")).toString();
        } else if ("/desktop/status".equals(path)) {
            result = DshDesktop.status(context).toString();
        } else if ("/share".equals(path)) {
            DshCapabilities.shareText(context, req.optString("text", ""));
            result = "{\"ok\":true}";
        } else if ("/permissions/request".equals(path)) {
            DshCapabilities.requestPermissions(context);
            result = "{\"ok\":true,\"note\":\"permission activity opened\"}";
        } else if ("/permissions/status".equals(path)) {
            result = DshCapabilities.permissionStatus(context);
        } else if ("/device".equals(path)) {
            result = DshCapabilities.deviceInfo(context);
        } else if ("/location".equals(path)) {
            result = DshCapabilities.locationInfo(context);
        } else if ("/sms/send".equals(path)) {
            result = DshCapabilities.sendSms(context, req.optString("address", ""), req.optString("text", ""));
        } else if ("/contacts".equals(path)) {
            result = DshCapabilities.contacts(context);
        } else if ("/apps".equals(path)) {
            result = DshCapabilities.installedApps(context);
        } else if ("/accounts".equals(path)) {
            result = DshCapabilities.accounts(context);
        } else {
            respond(out, 404, "{\"ok\":false,\"error\":\"unknown endpoint\"}");
            return;
        }
        respond(out, 200, result);
    }

    private static Map<String, String> parseQuery(String query) {
        Map<String, String> out = new HashMap<>();
        if (query == null || query.isEmpty()) return out;
        for (String part : query.split("&")) {
            int idx = part.indexOf('=');
            try {
                String k = idx >= 0 ? part.substring(0, idx) : part;
                String v = idx >= 0 ? part.substring(idx + 1) : "";
                out.put(URLDecoder.decode(k, "UTF-8"), URLDecoder.decode(v, "UTF-8"));
            } catch (Throwable ignored) { }
        }
        return out;
    }

    private void respond(OutputStream out, int code, String body) throws Exception {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        String reason = code == 200 ? "OK"
                : (code == 400 ? "Bad Request"
                : (code == 401 ? "Unauthorized"
                : (code == 404 ? "Not Found" : "Error")));
        String head = "HTTP/1.1 " + code + " " + reason + "\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + b.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(b);
        out.flush();
    }
}
