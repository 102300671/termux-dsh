package com.termux.dsh;

import android.content.ContentProviderClient;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsProvider;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Read-only DocumentsProvider exposing the real proot filesystem to Android file managers.
 *  No copy/export: open and reveal both point at the actual file in place. */
public class DshDocumentsProvider extends DocumentsProvider {
    public static final String AUTHORITY = "com.termux.dsh.docs";
    private static final String PROOT_ROOT =
            "/data/data/com.termux/files/usr/var/lib/proot-distro/containers/ubuntu/rootfs";
    private static final String TERMUX_HOME = "/data/data/com.termux/files/home";
    private static final String ROOT_HOST = "/root";
    private static final String[] DEFAULT_PROJECTION = new String[]{
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
    };

    public static String docIdForHostPath(String hostPath) {
        byte[] bytes = hostPath.getBytes(StandardCharsets.UTF_8);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String hostPathForDocId(String docId) {
        try {
            return new String(Base64.getUrlDecoder().decode(docId), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Content URI for a Host path; the Android opener grants read access to this URI. */
    public static Uri uriForHostPath(String hostPath) {
        return DocumentsContract.buildDocumentUri(AUTHORITY, docIdForHostPath(hostPath));
    }

    public static String mimeFor(File file) {
        if (file.isDirectory()) return Document.MIME_TYPE_DIR;
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        String ext = dot >= 0 ? name.substring(dot + 1).toLowerCase() : "";
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        if (mime != null) return mime;
        if (ext.matches("md|markdown|txt|log|json|ya?ml|toml|ini|js|mjs|ts|tsx|jsx|py|java|kt|sh|css|html|xml|csv|conf|gradle|properties")) {
            return "text/plain";
        }
        return "application/octet-stream";
    }

    public static File resolveHost(String hostPath) {
        if (hostPath == null || hostPath.isEmpty()) return null;
        try {
            File direct = new File(hostPath);
            File candidate = direct.exists() ? direct : new File(PROOT_ROOT, hostPath);
            if (!candidate.exists()) return null;
            File canonical = candidate.getCanonicalFile();
            String p = canonical.getPath();
            boolean allowed = p.startsWith(PROOT_ROOT + "/")
                    || p.startsWith(TERMUX_HOME + "/")
                    || p.startsWith("/sdcard/")
                    || p.startsWith("/storage/emulated/")
                    || p.startsWith("/mnt/sdcard/");
            return allowed ? canonical : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private File fileForDocId(String docId) {
        String hostPath = hostPathForDocId(docId);
        if (hostPath == null) {
            // The root document ID is the encoded /root path, but accept a plain root alias too.
            if ("root".equals(docId)) hostPath = ROOT_HOST;
            else return null;
        }
        return resolveHost(hostPath);
    }

    private String hostPathOf(File file) {
        String p = file.getAbsolutePath();
        if (p.equals(PROOT_ROOT)) return "/";
        if (p.startsWith(PROOT_ROOT + "/")) return p.substring(PROOT_ROOT.length());
        return p;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    private String[] projectionOr(String[] projection) {
        return projection == null || projection.length == 0 ? DEFAULT_PROJECTION : projection;
    }

    private Object columnValue(String column, File file, String docId) {
        if (Document.COLUMN_DOCUMENT_ID.equals(column)) return docId;
        if (Document.COLUMN_DISPLAY_NAME.equals(column)) return file.getName().isEmpty() ? "/" : file.getName();
        if (Document.COLUMN_MIME_TYPE.equals(column)) return mimeFor(file);
        if (Document.COLUMN_SIZE.equals(column)) return file.isDirectory() ? null : file.length();
        if (Document.COLUMN_LAST_MODIFIED.equals(column)) return file.lastModified();
        if (Document.COLUMN_FLAGS.equals(column)) {
            // Read-only, no create/delete. Directories advertise children.
            return file.isDirectory() ? Document.FLAG_DIR_PREFERS_LAST_MODIFIED : 0;
        }
        return null;
    }

    private void addFileRow(MatrixCursor cursor, String[] cols, File file, String docId) {
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) row[i] = columnValue(cols[i], file, docId);
        cursor.addRow(row);
    }

    @Override
    public Cursor queryRoots(String[] projection) {
        String[] cols = projectionOr(projection);
        MatrixCursor cursor = new MatrixCursor(cols);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            String c = cols[i];
            if (Document.COLUMN_DOCUMENT_ID.equals(c)) row[i] = docIdForHostPath(ROOT_HOST);
            else if (DocumentsContract.Root.COLUMN_TITLE.equals(c)) row[i] = "Termux:Dsh";
            else if (DocumentsContract.Root.COLUMN_SUMMARY.equals(c)) row[i] = "DSH 工作区（只读）";
            else if (DocumentsContract.Root.COLUMN_FLAGS.equals(c)) row[i] = DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD;
            else if (DocumentsContract.Root.COLUMN_ICON.equals(c)) row[i] = R.mipmap.ic_launcher;
            else row[i] = null;
        }
        cursor.addRow(row);
        return cursor;
    }

    @Override
    public Cursor queryDocument(String documentId, String[] projection) throws FileNotFoundException {
        String[] cols = projectionOr(projection);
        MatrixCursor cursor = new MatrixCursor(cols);
        File file = fileForDocId(documentId);
        if (file == null) throw new FileNotFoundException(documentId);
        addFileRow(cursor, cols, file, docIdForHostPath(hostPathOf(file)));
        return cursor;
    }

    @Override
    public Cursor queryChildDocuments(String parentDocumentId, String[] projection, String sortOrder)
            throws FileNotFoundException {
        String[] cols = projectionOr(projection);
        MatrixCursor cursor = new MatrixCursor(cols);
        File parent = fileForDocId(parentDocumentId);
        if (parent == null || !parent.isDirectory()) throw new FileNotFoundException(parentDocumentId);
        File[] children = parent.listFiles();
        List<File> files = new ArrayList<>();
        if (children != null) Collections.addAll(files, children);
        Collections.sort(files, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        for (File f : files) {
            addFileRow(cursor, cols, f, docIdForHostPath(hostPathOf(f)));
        }
        return cursor;
    }

    @Override
    public Cursor querySearchDocuments(String rootId, String query, String[] projection) {
        String[] cols = projectionOr(projection);
        return new MatrixCursor(cols);
    }

    @Override
    public String getDocumentType(String documentId) throws FileNotFoundException {
        File file = fileForDocId(documentId);
        if (file == null) throw new FileNotFoundException(documentId);
        return mimeFor(file);
    }

    @Override
    public ParcelFileDescriptor openDocument(String documentId, String mode, android.os.CancellationSignal signal)
            throws FileNotFoundException {
        File file = fileForDocId(documentId);
        if (file == null || !file.isFile()) throw new FileNotFoundException(documentId);
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public boolean isChildDocument(String parentDocumentId, String childDocumentId) {
        File parent = fileForDocId(parentDocumentId);
        File child = fileForDocId(childDocumentId);
        if (parent == null || child == null) return false;
        try {
            return child.getCanonicalPath().startsWith(parent.getCanonicalPath() + File.separator);
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public String createDocument(String parentDocumentId, String mimeType, String displayName) {
        throw new UnsupportedOperationException("read-only");
    }

    @Override
    public void deleteDocument(String documentId) {
        throw new UnsupportedOperationException("read-only");
    }

    @Override
    public String renameDocument(String documentId, String displayName) {
        throw new UnsupportedOperationException("read-only");
    }
}
