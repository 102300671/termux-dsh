package com.termux.dsh;

import org.json.JSONObject;

/** Shared UI mode for DSH approval routing: fullscreen/float use the in-app card,
 *  bubble/background use Android notifications. */
public final class DshUiState {
    public static final String BACKGROUND = "background";
    public static final String FULLSCREEN = "fullscreen";
    public static final String FLOAT = "float";
    public static final String BUBBLE = "bubble";

    private static volatile String mode = BACKGROUND;
    private static volatile boolean fullscreenActive = false;
    private static volatile long updatedAt = System.currentTimeMillis();

    private DshUiState() { }

    public static void setFullscreen(boolean active) {
        fullscreenActive = active;
        mode = active ? FULLSCREEN : BACKGROUND;
        updatedAt = System.currentTimeMillis();
    }

    /** Leave the fullscreen Activity, but keep an overlay mode already published
     *  by the float service (prevents onPause racing the bubble/float update). */
    public static void leaveFullscreen() {
        fullscreenActive = false;
        if (FULLSCREEN.equals(mode)) mode = BACKGROUND;
        updatedAt = System.currentTimeMillis();
    }

    public static void setOverlayMode(String overlayMode) {
        if (fullscreenActive) return;
        mode = overlayMode;
        updatedAt = System.currentTimeMillis();
    }

    public static boolean isFullscreen() {
        return fullscreenActive;
    }

    public static String getMode() {
        return mode;
    }

    public static JSONObject toJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("mode", mode);
            o.put("updatedAt", updatedAt);
            return o;
        } catch (Throwable t) {
            return new JSONObject();
        }
    }
}
