package com.termux.dsh;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;

/** Read-only direct-file provider for opening real files in external apps.
 *  Exported without MANAGE_DOCUMENTS so apps like MT Manager can reopen the URI;
 *  the path segment contains the local notification token, so the URI is not
 *  discoverable by other apps. No copy or export. */
public class DshOpenProvider extends ContentProvider {
    public static final String AUTHORITY = "com.termux.dsh.openfiles";

    public static Uri uriFor(Context c, String hostPath) {
        String token = DshNotifier.ensureToken(c);
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(token)
                .appendPath(DshDocumentsProvider.docIdForHostPath(hostPath))
                .build();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    private File fileFor(Uri uri) {
        if (getContext() == null) return null;
        java.util.List<String> seg = uri.getPathSegments();
        if (seg == null || seg.size() != 2) return null;
        try {
            String expected = DshNotifier.ensureToken(getContext());
            if (!expected.equals(seg.get(0))) return null;
            String hostPath = DshDocumentsProvider.hostPathForDocId(seg.get(1));
            if (hostPath == null || !hostPath.startsWith("/")) return null;
            return DshDocumentsProvider.resolveHost(hostPath);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File f = fileFor(uri);
        if (f == null || !f.isFile()) return null;
        String[] cols = projection;
        if (cols == null || cols.length == 0) cols = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
            else row[i] = null;
        }
        c.addRow(row);
        return c;
    }

    @Override
    public String getType(Uri uri) {
        File f = fileFor(uri);
        return f == null ? null : DshDocumentsProvider.mimeFor(f);
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = fileFor(uri);
        if (f == null || !f.isFile()) throw new FileNotFoundException(String.valueOf(uri));
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) { return null; }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
