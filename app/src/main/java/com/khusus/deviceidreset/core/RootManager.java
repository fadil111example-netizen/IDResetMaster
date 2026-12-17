package com.khusus.deviceidreset.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Detects and remembers superuser access.
 *
 * Detection runs {@code id} through {@code su}; when the command reports uid 0
 * the device is considered rooted and the app may proceed.
 */
public final class RootManager {

    private static final String PREFS = "root_state";
    private static final String KEY_LAST_GRANTED = "last_granted";
    private static final String KEY_SHELL_VERSION = "shell_version";

    public enum State {
        /** su ran and returned uid 0. */
        GRANTED,
        /** su exists but the request was refused / timed out. */
        DENIED,
        /** no superuser binary was found at all. */
        ABSENT
    }

    private RootManager() {
    }

    public static State detect(Context context) {
        // Fast path: no su binary anywhere -> definitely not rooted.
        boolean binaryPresent = SuShell.suBinaryPresent();

        SuShell.Result r = SuShell.run("id", 20_000L);
        String text = r.text();
        boolean uid0 = text.contains("uid=0") || text.contains("(root)")
                || (r.ok() && text.contains("root"));

        if (uid0) {
            remember(context, true);
            return State.GRANTED;
        }
        remember(context, false);
        if (binaryPresent || r.code != -1) {
            return State.DENIED;
        }
        return State.ABSENT;
    }

    /** Returns the shell (BusyBox/ToyBox/su) version string, or empty. */
    public static String shellProbe() {
        SuShell.Result r = SuShell.run("echo IDRM_SHELL_OK; uname -a", 20_000L);
        if (r.text().contains("IDRM_SHELL_OK")) {
            return r.text().replace("IDRM_SHELL_OK", "").trim();
        }
        return "";
    }

    public static boolean isGranted(Context context) {
        return prefs(context).getBoolean(KEY_LAST_GRANTED, false);
    }

    public static boolean hasRootTools(Context context) {
        // A rooted redirect exists when either `resetprop`, `magisk` or a plain
        // writable /system path is available under su.
        SuShell.Result r = SuShell.run(
                "command -v resetprop || command -v magisk || command -v sqlite3 "
                        + "|| echo NONE", 20_000L);
        String t = r.text().trim();
        return !t.isEmpty() && !t.endsWith("NONE");
    }

    private static void remember(Context context, boolean granted) {
        try {
            SharedPreferences.Editor e = prefs(context).edit();
            e.putBoolean(KEY_LAST_GRANTED, granted);
            e.apply();
        } catch (Throwable ignored) {
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
