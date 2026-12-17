package com.khusus.deviceidreset.core;

import android.content.Context;
import android.os.Build;
import android.provider.Settings;

import com.khusus.deviceidreset.model.IdItem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads the current device identifiers.
 *
 * All root-only values are fetched in a <b>single</b> superuser call using a
 * self-delimiting script, which keeps the UI responsive even on slow virtual
 * ROMs where spawning one shell per value would be painfully slow.
 */
public final class DeviceReader {

    private static final String TAG = "IDRM_";

    private DeviceReader() {
    }

    public static Map<IdItem.Kind, String> readAll(Context context) {
        Map<IdItem.Kind, String> out = new LinkedHashMap<>();

        // One batched root read for every value we can reach through the shell.
        String script =
                "echo " + TAG + "AID:$(settings get secure android_id 2>/dev/null)\n"
                        + "echo " + TAG + "SER:$(getprop ro.serialno)\n"
                        + "echo " + TAG + "BSER:$(getprop ro.boot.serialno)\n"
                        + "echo " + TAG + "FP:$(getprop ro.build.fingerprint)\n"
                        + "echo " + TAG + "GSF:$(sqlite3 "
                        + "/data/data/com.google.android.gsf/databases/gservices.db "
                        + "\"SELECT value FROM main WHERE name='android_id';\" 2>/dev/null)\n"
                        + "echo " + TAG + "IMEI:$(getprop persist.radio.imei)"
                        + "$(getprop gsm.sim.imei)$(getprop ro.ril.oem.imei)\n"
                        + "echo " + TAG + "WIFI:$(cat /sys/class/net/wlan0/address 2>/dev/null)"
                        + "$(getprop ro.boot.wifimacaddr)\n"
                        + "echo " + TAG + "BT:$(settings get secure bluetooth_address 2>/dev/null)"
                        + "$(getprop ro.boot.btmacaddr)\n"
                        + "echo " + TAG + "BOOT:$(cat /proc/sys/kernel/random/boot_id 2>/dev/null)\n";

        SuShell.Result r = SuShell.run(script, 30_000L);
        Map<String, String> parsed = parse(r.out);

        String androidId = Settings.Secure.getString(
                context.getContentResolver(), Settings.Secure.ANDROID_ID);
        if (androidId == null || androidId.isEmpty()) {
            androidId = value(parsed, "AID");
        }
        if (androidId == null || androidId.isEmpty()) {
            androidId = "unknown";
        }

        out.put(IdItem.Kind.ANDROID_ID, androidId);
        out.put(IdItem.Kind.SERIAL, orUnknown(value(parsed, "SER")));
        out.put(IdItem.Kind.BUILD_SERIAL, orUnknown(value(parsed, "BSER")));
        out.put(IdItem.Kind.BUILD_FINGERPRINT, orUnknown(value(parsed, "FP")));
        out.put(IdItem.Kind.GSF_ID, orUnknown(value(parsed, "GSF")));
        out.put(IdItem.Kind.IMEI, orUnknown(value(parsed, "IMEI")));
        out.put(IdItem.Kind.WIFI_MAC, orUnknown(value(parsed, "WIFI")));
        out.put(IdItem.Kind.BT_MAC, orUnknown(value(parsed, "BT")));
        out.put(IdItem.Kind.BOOT_ID, orUnknown(value(parsed, "BOOT")));
        return out;
    }

    public static List<IdItem> toItems(Map<IdItem.Kind, String> map) {
        List<IdItem> list = new ArrayList<>();
        for (Map.Entry<IdItem.Kind, String> e : map.entrySet()) {
            list.add(new IdItem(e.getKey(), e.getValue()));
        }
        return list;
    }

    public static String readAndroidId(Context context) {
        try {
            String v = Settings.Secure.getString(
                    context.getContentResolver(), Settings.Secure.ANDROID_ID);
            if (v != null && !v.isEmpty()) {
                return v;
            }
        } catch (Throwable ignored) {
        }
        String su = SuShell.run("settings get secure android_id", 15_000L).out.trim();
        return su.isEmpty() ? "unknown" : su;
    }

    private static Map<String, String> parse(String output) {
        Map<String, String> map = new LinkedHashMap<>();
        if (output == null) {
            return map;
        }
        for (String line : output.split("\n")) {
            String s = line.trim();
            if (!s.startsWith(TAG)) {
                continue;
            }
            String body = s.substring(TAG.length());
            int colon = body.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String key = body.substring(0, colon);
            String val = body.substring(colon + 1).trim();
            map.put(key, val);
        }
        return map;
    }

    private static String value(Map<String, String> map, String key) {
        String v = map.get(key);
        return v == null ? "" : v.trim();
    }

    private static String orUnknown(String v) {
        return v == null || v.isEmpty() || v.equalsIgnoreCase("")
                ? "unknown" : v;
    }

    public static String deviceSummary() {
        return Build.MANUFACTURER + " " + Build.MODEL
                + " \u2022 Android " + Build.VERSION.RELEASE
                + " (API " + Build.VERSION.SDK_INT + ")";
    }

    /** Locale-safe lowercase helper used by callers doing comparisons. */
    public static String lower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.US);
    }
}
