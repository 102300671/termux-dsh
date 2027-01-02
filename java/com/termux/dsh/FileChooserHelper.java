package com.termux.dsh;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.provider.MediaStore;
import android.util.Log;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.UUID;

/**
 * WebView <input type="file"> bridge. The picker itself is launched from a
 * transparent FilePickerActivity so both the fullscreen Activity and the
 * floating Service can receive the result without relying on onActivityResult
 * (a Service cannot implement it).
 */
public final class FileChooserHelper {
    private static final String TAG = "TermuxDshFile";
    private static ValueCallback<Uri[]> pendingCallback;
    private static Intent pendingIntent;
    private static String pendingTitle;
    private static int pendingMode = WebChromeClient.FileChooserParams.MODE_OPEN;
    private static Context pendingContext;
    private static boolean pendingCapture;
    private static Uri pendingCaptureUri;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private FileChooserHelper() { }

    public static boolean hasPending() {
        return pendingCallback != null;
    }

    public static boolean open(Context context, WebChromeClient.FileChooserParams params, ValueCallback<Uri[]> callback) {
        cancel();
        if (context == null || params == null || callback == null) return false;
        try {
            pendingCapture = params.isCaptureEnabled();
            pendingCaptureUri = null;
            if (pendingCapture) {
                pendingIntent = createCameraIntent(context);
            } else {
                pendingIntent = params.createIntent();
            }
            pendingMode = params.getMode();
            pendingTitle = params.getTitle() != null ? params.getTitle().toString() : null;
            pendingCallback = callback;
            pendingContext = context.getApplicationContext();
            Log.i(TAG, "open chooser mode=" + pendingMode + " title=" + pendingTitle);
            Intent launch = new Intent(context, FilePickerActivity.class);
            if (!(context instanceof Activity)) launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(launch);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "open file chooser failed", t);
            pendingIntent = null;
            pendingTitle = null;
            pendingCallback = null;
            pendingContext = null;
            pendingCapture = false;
            pendingCaptureUri = null;
            try { callback.onReceiveValue(null); } catch (Throwable ignored) { }
            return true;
        }
    }

    private static Intent createCameraIntent(Context context) throws Exception {
        File base = new File(context.getCacheDir(), "webview-upload");
        File dir = new File(base, UUID.randomUUID().toString().replace("-", ""));
        if (!dir.mkdirs() && !dir.isDirectory()) throw new IllegalStateException("mkdirs failed");
        File output = new File(dir, "camera.jpg");
        if (!output.createNewFile() && !output.isFile()) throw new IllegalStateException("camera file failed");
        Uri uri = new Uri.Builder().scheme("content").authority(FileCacheProvider.AUTHORITY)
                .appendPath(dir.getName()).appendPath(output.getName()).build();
        Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        intent.putExtra(MediaStore.EXTRA_OUTPUT, uri);
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        pendingCaptureUri = uri;
        return intent;
    }

    static Intent createChooserIntent() {
        if (pendingCapture && pendingIntent != null) return pendingIntent;
        Intent intent = pendingIntent;
        if (intent == null) {
            intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
        }
        if (pendingMode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        }
        String title = pendingTitle != null && pendingTitle.trim().length() > 0 ? pendingTitle : "选择文件";
        return Intent.createChooser(intent, title);
    }

    /** Parse the picker result, copy the selected bytes into our cache, then hand a stable
     *  content:// URI to WebView. The temporary grant on the original picker URI is tied to
     *  the picker task and can be revoked after FilePickerActivity finishes, which made
     *  uploads fail in the WebView renderer. */
    static void deliverResult(int resultCode, Intent data, final Runnable completion) {
        Uri[] uris = null;
        if (resultCode == Activity.RESULT_OK) {
            try {
                uris = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
            } catch (Throwable t) {
                Log.w(TAG, "parse file chooser result failed", t);
            }
            if (pendingCaptureUri != null) {
                uris = new Uri[]{pendingCaptureUri};
            }
            if ((uris == null || uris.length == 0) && data != null) {
                try {
                    if (data.getData() != null) uris = new Uri[]{data.getData()};
                    else if (data.getClipData() != null) {
                        int n = data.getClipData().getItemCount();
                        Uri[] list = new Uri[n];
                        for (int i = 0; i < n; i++) list[i] = data.getClipData().getItemAt(i).getUri();
                        uris = list;
                    }
                } catch (Throwable ignored) { }
            }
        }
        Log.i(TAG, "picker result code=" + resultCode + " uris=" + (uris == null ? 0 : uris.length));
        final ValueCallback<Uri[]> cb = pendingCallback;
        final Context ctx = pendingContext;
        final Uri[] picked = uris;
        pendingCallback = null;
        pendingIntent = null;
        pendingTitle = null;
        pendingContext = null;
        pendingCapture = false;
        pendingCaptureUri = null;

        if (picked == null || picked.length == 0 || ctx == null) {
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    if (cb != null) { try { cb.onReceiveValue(null); } catch (Throwable ignored) { } }
                    if (completion != null) completion.run();
                }
            });
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Uri[] out = new Uri[picked.length];
                for (int i = 0; i < picked.length; i++) {
                    out[i] = cacheUri(ctx, picked[i], i);
                }
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (cb != null) {
                            try { cb.onReceiveValue(out); } catch (Throwable ignored) { }
                        }
                        if (completion != null) completion.run();
                    }
                });
            }
        }, "webview-file-copy").start();
    }

    private static Uri cacheUri(Context ctx, Uri src, int index) {
        try {
            String name = null;
            try (Cursor c = ctx.getContentResolver().query(src,
                    new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) name = c.getString(0);
            } catch (Throwable ignored) { }
            if (name == null || name.trim().isEmpty()) name = src.getLastPathSegment();
            if (name == null || name.trim().isEmpty()) name = "file-" + index;
            name = name.replace('/', '_').replace('\\', '_').replace('\0', '_').trim();
            if (name.length() > 120) name = name.substring(0, 120);
            if (name.isEmpty()) name = "file-" + index;

            File base = new File(ctx.getCacheDir(), "webview-upload");
            File dir = new File(base, UUID.randomUUID().toString().replace("-", ""));
            if (!dir.mkdirs() && !dir.isDirectory()) throw new IllegalStateException("mkdirs failed");
            File dest = new File(dir, name);
            try (InputStream in = ctx.getContentResolver().openInputStream(src);
                 FileOutputStream out = new FileOutputStream(dest)) {
                if (in == null) throw new IllegalStateException("openInputStream returned null");
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            Uri uri = new Uri.Builder().scheme("content").authority(FileCacheProvider.AUTHORITY)
                    .appendPath(dir.getName()).appendPath(name).build();
            try {
                ctx.grantUriPermission(ctx.getPackageName(), uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignored) { }
            Log.i(TAG, "cached upload file " + name + " (" + dest.length() + " bytes) -> " + uri);
            return uri;
        } catch (Throwable t) {
            Log.e(TAG, "cache picked file failed, fallback original uri", t);
            return src;
        }
    }

    public static void cancel() {
        ValueCallback<Uri[]> cb = pendingCallback;
        pendingCallback = null;
        pendingIntent = null;
        pendingTitle = null;
        pendingContext = null;
        pendingCapture = false;
        pendingCaptureUri = null;
        if (cb != null) {
            try { cb.onReceiveValue(null); } catch (Throwable ignored) { }
        }
    }
}
