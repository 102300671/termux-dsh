package com.termux.dsh;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Transparent trampoline that opens the system document picker and returns its result to WebView. */
public class FilePickerActivity extends Activity {
    private static final int REQUEST_PICK_FILE = 4101;
    private boolean delivered = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!FileChooserHelper.hasPending()) {
            finish();
            return;
        }
        try {
            startActivityForResult(FileChooserHelper.createChooserIntent(), REQUEST_PICK_FILE);
        } catch (Throwable t) {
            FileChooserHelper.cancel();
            delivered = true;
            finish();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PICK_FILE) {
            delivered = true;
            FileChooserHelper.deliverResult(resultCode, data, new Runnable() {
                @Override
                public void run() { finish(); }
            });
        }
    }

    @Override
    protected void onDestroy() {
        if (!delivered && isFinishing()) FileChooserHelper.cancel();
        super.onDestroy();
    }
}
