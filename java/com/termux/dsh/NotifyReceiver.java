package com.termux.dsh;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

public class NotifyReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String expected = DshNotifier.ensureToken(context);
        String token = intent.getStringExtra("token");
        if (TextUtils.isEmpty(expected) || TextUtils.isEmpty(token) || !expected.equals(token)) {
            Log.w(DshNotifier.TAG, "reject notify broadcast: bad token");
            return;
        }
        if (DshNotifier.ACTION_NOTIFY_OPTION.equals(intent.getAction())) {
            try {
                int oid = intent.getIntExtra("id", 1001);
                String otag = intent.getStringExtra("tag");
                String key = intent.getStringExtra("resultKey");
                if (TextUtils.isEmpty(key)) key = DshNotifier.normalizeResultKey("", oid, otag);
                JSONObject result = new JSONObject();
                result.put("ok", true);
                result.put("id", oid);
                result.put("tag", otag == null ? "" : otag);
                result.put("resultKey", DshNotifier.normalizeResultKey(key, oid, otag));
                result.put("optionId", intent.getStringExtra("optionId"));
                result.put("label", intent.getStringExtra("optionLabel"));
                result.put("title", intent.getStringExtra("title"));
                result.put("content", intent.getStringExtra("content"));
                result.put("at", System.currentTimeMillis());
                DshNotifier.writeOptionResult(context, key, result);
                DshNotifier.cancelNotification(context, oid, otag);
            } catch (Throwable t) {
                Log.e(DshNotifier.TAG, "handle notification option failed", t);
            }
            return;
        }
        String title = intent.getStringExtra("title");
        if (TextUtils.isEmpty(title)) title = "Termux:Dsh";
        String content = intent.getStringExtra("content");
        if (content == null) content = intent.getStringExtra("message");
        if (content == null) content = intent.getStringExtra("text");
        if (content == null) content = "";
        int id = 1001;
        try {
            if (intent.hasExtra("id")) {
                id = intent.getIntExtra("id", 1001);
            } else if (intent.hasExtra("tagId")) {
                id = Integer.parseInt(intent.getStringExtra("tagId"));
            }
        } catch (Throwable ignored) {
        }
        if ("com.termux.dsh.action.REQUEST_PERMISSIONS".equals(intent.getAction())) {
            DshCapabilities.requestPermissions(context);
            return;
        }
        String tag = intent.getStringExtra("tag");
        JSONArray options = null;
        String optionsJson = intent.getStringExtra("options");
        if (!TextUtils.isEmpty(optionsJson)) {
            try { options = new JSONArray(optionsJson); } catch (Throwable ignored) { }
        }
        String resultKey = intent.getStringExtra("resultKey");
        DshNotifier.post(context, title, content, id, tag, options, resultKey);
    }
}
