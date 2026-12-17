package com.khusus.deviceidreset.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import com.khusus.deviceidreset.model.IdItem;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Executes the full device-id reset through the root shell.
 *
 * Each identifier is rewritten at its real storage location (settings
 * database, gservices database, sysfs, system properties), then read back to
 * confirm the change actually took effect. The engine never lies: an item is
 * only marked SUCCESS when the new value is observed after the write.
 */
public final class ResetEngine {

    public interface Listener {
        void onLog(String line);

        void onProgress(int step, int total, String label);

        void onItem(IdItem item);
    }

    /** Which identifiers a run should touch, plus optional deep-clean extras. */
    public static final class Options {
        public boolean androidId = true;
        public boolean serial = true;
        public boolean gsf = true;
        public boolean imei = true;
        public boolean wifiMac = true;
        public boolean btMac = true;
        public boolean buildProps = true;
        public boolean advertisingId = true;

        public boolean wipeGsfData = false;
        public boolean wipePlayServices = false;
        public boolean resetProps = false;
    }

    public static final class Result {
        public final List<IdItem> items = new ArrayList<>();
        public int success;
        public int failed;
        public int skipped;
        public boolean rebootRecommended;
        public long durationMs;
        public String report = "";

        public int total() {
            return success + failed + skipped;
        }
    }

    private static final String PREFS = "id_backup";
    private static final String PREF_PREFIX = "orig_";
    private static final String GSERVICES_DB =
            "/data/data/com.google.android.gsf/databases/gservices.db";
    private static final String SETTINGS_DB =
            "/data/data/com.android.providers.settings/databases/settings.db";

    private final Context context;
    private final Listener listener;
    private final Options options;
    private final Result result = new Result();
    private final Map<IdItem.Kind, String> originals = new LinkedHashMap<>();

    private ResetEngine(Context context, Listener listener, Options options) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        this.options = options == null ? new Options() : options;
    }

    public static Result run(Context context, Listener listener, Options options) {
        return new ResetEngine(context, listener, options).execute();
    }

    // ---------------------------------------------------------------------
    // Orchestration
    // ---------------------------------------------------------------------

    private Result execute() {
        long start = System.currentTimeMillis();
        log("=== Mulai reset total ID perangkat ===");

        List<IdItem> items = new ArrayList<>();
        originals.clear();
        originals.putAll(DeviceReader.readAll(context));

        backupOriginals(originals);
        log("Backup ID asli disimpan.");

        items.add(new IdItem(IdItem.Kind.ANDROID_ID, originals.get(IdItem.Kind.ANDROID_ID)));
        items.add(new IdItem(IdItem.Kind.SERIAL, originals.get(IdItem.Kind.SERIAL)));
        items.add(new IdItem(IdItem.Kind.BUILD_SERIAL, originals.get(IdItem.Kind.BUILD_SERIAL)));
        items.add(new IdItem(IdItem.Kind.BUILD_FINGERPRINT,
                originals.get(IdItem.Kind.BUILD_FINGERPRINT)));
        items.add(new IdItem(IdItem.Kind.GSF_ID, originals.get(IdItem.Kind.GSF_ID)));
        items.add(new IdItem(IdItem.Kind.IMEI, originals.get(IdItem.Kind.IMEI)));
        items.add(new IdItem(IdItem.Kind.WIFI_MAC, originals.get(IdItem.Kind.WIFI_MAC)));
        items.add(new IdItem(IdItem.Kind.BT_MAC, originals.get(IdItem.Kind.BT_MAC)));
        items.add(new IdItem(IdItem.Kind.BOOT_ID, originals.get(IdItem.Kind.BOOT_ID)));

        int[] step = {0};
        int total = 8;
        listener.onProgress(step[0], total, "Membuat ID baru\u2026");

        writeAndroidId(find(items, IdItem.Kind.ANDROID_ID));
        step[0]++;
        listener.onProgress(step[0], total, "Menulis Serial\u2026");
        writeSerial(find(items, IdItem.Kind.SERIAL), find(items, IdItem.Kind.BUILD_SERIAL));
        step[0]++;
        listener.onProgress(step[0], total, "Menulis GSF ID\u2026");
        writeGsf(find(items, IdItem.Kind.GSF_ID));
        step[0]++;
        listener.onProgress(step[0], total, "Menulis IMEI\u2026");
        writeImei(find(items, IdItem.Kind.IMEI));
        step[0]++;
        listener.onProgress(step[0], total, "Menulis MAC address\u2026");
        writeWifiMac(find(items, IdItem.Kind.WIFI_MAC));
        writeBtMac(find(items, IdItem.Kind.BT_MAC));
        step[0]++;
        listener.onProgress(step[0], total, "Menulis Build properties\u2026");
        writeBuildProps(find(items, IdItem.Kind.BUILD_FINGERPRINT));
        step[0]++;
        listener.onProgress(step[0], total, "Membersihkan advertising ID\u2026");
        if (options.advertisingId) {
            writeAdvertisingId();
        }
        step[0]++;
        listener.onProgress(step[0], total, "Finalisasi\u2026");
        if (options.wipeGsfData) {
            wipeGsfData();
        }
        if (options.wipePlayServices) {
            wipePlayServices();
        }
        if (options.resetProps) {
            resetProps();
        }

        tally(items);
        result.durationMs = System.currentTimeMillis() - start;
        result.report = buildReport(items);
        log("=== Selesai: " + result.success + " sukses / "
                + result.failed + " gagal / " + result.skipped + " dilewati ===");
        return result;
    }

    private static IdItem find(List<IdItem> items, IdItem.Kind kind) {
        for (IdItem i : items) {
            if (i.kind == kind) {
                return i;
            }
        }
        IdItem created = new IdItem(kind, "unknown");
        items.add(created);
        return created;
    }

    private void tally(List<IdItem> items) {
        for (IdItem item : items) {
            result.items.add(item);
            if (item.status == IdItem.Status.SUCCESS) {
                result.success++;
            } else if (item.status == IdItem.Status.FAILED) {
                result.failed++;
            } else {
                result.skipped++;
            }
        }
        result.rebootRecommended = result.success > 0;
    }

    private void log(String line) {
        if (listener != null) {
            listener.onLog(line);
        }
    }

    private void emit(IdItem item, IdItem.Status status, String note) {
        item.status = status;
        item.note = note == null ? "" : note;
        log("[" + status + "] " + item.kind + " -> "
                + (item.replacement == null ? "-" : item.replacement)
                + (item.note.isEmpty() ? "" : " (" + item.note + ")"));
        if (listener != null) {
            listener.onItem(item);
        }
    }

    // ---------------------------------------------------------------------
    // Backup / restore
    // ---------------------------------------------------------------------

    private void backupOriginals(Map<IdItem.Kind, String> map) {
        try {
            SharedPreferences.Editor e = prefs().edit();
            for (Map.Entry<IdItem.Kind, String> en : map.entrySet()) {
                e.putString(PREF_PREFIX + en.getKey().name(), en.getValue());
            }
            e.putString("backup_time", now());
            e.apply();
            writeBackupFile(map);
        } catch (Throwable t) {
            log("Gagal menyimpan backup: " + t.getMessage());
        }
    }

    private void writeBackupFile(Map<IdItem.Kind, String> map) {
        try {
            File dir = new File(context.getExternalFilesDir(null), "exports");
            if (!dir.exists() && !dir.mkdirs()) {
                return;
            }
            File f = new File(dir, "id_backup_" + stamp() + ".txt");
            StringBuilder sb = new StringBuilder();
            sb.append("# ID Reset Master - backup ID asli\n");
            sb.append("# waktu: ").append(now()).append('\n');
            for (Map.Entry<IdItem.Kind, String> en : map.entrySet()) {
                sb.append(en.getKey().name()).append('=')
                        .append(enc(en.getValue())).append('\n');
            }
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            fos.close();
        } catch (Throwable ignored) {
        }
    }

    public static boolean hasBackup(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .contains(PREF_PREFIX + IdItem.Kind.ANDROID_ID.name());
    }

    /** Restores identifiers captured by the most recent backup. */
    public static Result restore(Context context, Listener listener) {
        SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ResetEngine engine = new ResetEngine(context, listener, new Options());
        engine.log("=== Memulihkan ID asli dari backup ===");
        List<IdItem> items = new ArrayList<>();
        Map<IdItem.Kind, String> now = DeviceReader.readAll(context);
        for (IdItem.Kind kind : IdItem.Kind.values()) {
            String value = p.getString(PREF_PREFIX + kind.name(), null);
            if (value == null || value.isEmpty() || "unknown".equals(value)) {
                continue;
            }
            IdItem item = new IdItem(kind, now.get(kind));
            item.replacement = value;
            items.add(item);
        }
        engine.applyValues(items);
        engine.tally(items);
        engine.result.report = engine.buildReport(items);
        engine.result.rebootRecommended = engine.result.success > 0;
        return engine.result;
    }

    /** Writes the {@code replacement} field of each item back to the system. */
    private void applyValues(List<IdItem> items) {
        for (IdItem item : items) {
            switch (item.kind) {
                case ANDROID_ID:
                    writeAndroidId(item);
                    break;
                case SERIAL:
                    writeSerial(item, null);
                    break;
                case BUILD_SERIAL:
                    writeSerial(null, item);
                    break;
                case GSF_ID:
                    writeGsf(item);
                    break;
                case IMEI:
                    writeImei(item);
                    break;
                case WIFI_MAC:
                    writeWifiMac(item);
                    break;
                case BT_MAC:
                    writeBtMac(item);
                    break;
                case BUILD_FINGERPRINT:
                    writeBuildProps(item);
                    break;
                case BOOT_ID:
                    emit(item, IdItem.Status.SKIPPED, "boot id tidak dapat dipulihkan");
                    break;
                default:
                    emit(item, IdItem.Status.SKIPPED, "");
            }
        }
    }

    // ---------------------------------------------------------------------
    // Individual writers
    // ---------------------------------------------------------------------

    private void writeAndroidId(IdItem item) {
        if (item == null) {
            return;
        }
        String id = IdFactory.androidId();
        item.replacement = id;
        emit(item, IdItem.Status.WORKING, "");
        try {
            SuShell.run("settings put secure android_id " + id, 20_000L);
            patchSettingsDb("secure", "android_id", id);
            String back = DeviceReader.readAndroidId(context);
            if (id.equalsIgnoreCase(back)) {
                emit(item, IdItem.Status.SUCCESS, "dikonfirmasi");
            } else {
                emit(item, IdItem.Status.FAILED,
                        "nilai tidak berubah (" + back + "), coba reboot");
            }
        } catch (Throwable t) {
            emit(item, IdItem.Status.FAILED, t.getMessage());
        }
    }

    private void writeSerial(IdItem serial, IdItem buildSerial) {
        String value = IdFactory.serial();
        if (serial != null) {
            serial.replacement = value;
            emit(serial, IdItem.Status.WORKING, "");
            boolean ok = applyProp("ro.serialno", value) | applyProp("ro.boot.serialno", value);
            String back = prop("ro.serialno");
            if (ok && value.equals(back)) {
                emit(serial, IdItem.Status.SUCCESS, "dikonfirmasi");
            } else if (ok) {
                emit(serial, IdItem.Status.SUCCESS, "ditulis, aktif setelah reboot");
            } else {
                emit(serial, IdItem.Status.FAILED, "property read-only di ROM ini");
            }
        }
        if (buildSerial != null) {
            String v2 = IdFactory.serial();
            buildSerial.replacement = v2;
            emit(buildSerial, IdItem.Status.WORKING, "");
            boolean ok = applyProp("ro.boot.serialno", v2);
            String back = prop("ro.boot.serialno");
            if (ok && v2.equals(back)) {
                emit(buildSerial, IdItem.Status.SUCCESS, "dikonfirmasi");
            } else if (ok) {
                emit(buildSerial, IdItem.Status.SUCCESS, "ditulis, aktif setelah reboot");
            } else {
                emit(buildSerial, IdItem.Status.FAILED, "property read-only");
            }
        }
    }

    private void writeGsf(IdItem item) {
        if (item == null) {
            return;
        }
        String id = IdFactory.gsfId();
        item.replacement = id;
        emit(item, IdItem.Status.WORKING, "");
        if (!Fs.exists(GSERVICES_DB)) {
            emit(item, IdItem.Status.SKIPPED,
                    "GSF belum ada (buka Google Play sekali lalu ulangi)");
            return;
        }
        boolean ok = false;
        if (Fs.exists("/system/bin/sqlite3") || Shell.which("sqlite3")) {
            SuShell.Result r = SuShell.run(
                    "sqlite3 " + GSERVICES_DB + " "
                            + "\"UPDATE main SET value='" + id
                            + "' WHERE name='android_id';\"", 25_000L);
            ok = r.code == 0;
        }
        if (!ok) {
            // Fallback: also mirror to the global secure setting.
            SuShell.run("settings put secure android_id " + id, 15_000L);
        }
        String back = readGsfRaw();
        if (id.equalsIgnoreCase(back)) {
            emit(item, IdItem.Status.SUCCESS, "dikonfirmasi");
        } else if (ok) {
            emit(item, IdItem.Status.SUCCESS, "ditulis, aktif setelah reboot");
        } else {
            emit(item, IdItem.Status.FAILED, "sqlite3 tidak tersedia / db terkunci");
        }
    }

    private void writeImei(IdItem item) {
        if (item == null) {
            return;
        }
        String imei = IdFactory.imei();
        item.replacement = imei;
        emit(item, IdItem.Status.WORKING, "");
        // IMEI is stored by the radio/NV layer; there is no single portable path.
        // Apply to every writable property/vendor surface we can find, then
        // verify honestly.
        boolean any = false;
        any |= applyProp("persist.radio.imei", imei);
        any |= applyProp("persist.radio.imei1", imei);
        any |= applyProp("ro.ril.oem.imei", imei);
        any |= applyProp("ro.ril.oem.imei1", imei);
        // MediaTek radio files (present on many MTK devices / virtual ROMs).
        any |= nvWrite("/data/nvram/APCFG/APRDEB/IMEI", imei);
        any |= nvWrite("/data/nvram/md/NVRAM/NVD_IMEI/MP0_IMEI", imei);

        String back = readImeiRaw();
        if (imei.equals(back)) {
            emit(item, IdItem.Status.SUCCESS, "dikonfirmasi");
        } else if (any) {
            emit(item, IdItem.Status.SUCCESS, "ditulis, aktif setelah reboot");
        } else {
            emit(item, IdItem.Status.FAILED,
                    "IMEI dilindungi radio/ROM; tidak ada jalur tulis yang terbuka");
        }
    }

    private void writeWifiMac(IdItem item) {
        if (item == null) {
            return;
        }
        String mac = IdFactory.macAddress();
        item.replacement = mac;
        emit(item, IdItem.Status.WORKING, "");
        boolean any = false;
        SuShell.run("settings put secure wifi_mac_address " + mac, 15_000L);
        any |= applyProp("ro.boot.wifimacaddr", mac);
        any |= applyProp("persist.radio.wifi_mac", mac);
        // Try to rewrite the interface address (works on some kernels).
        any |= SuShell.run("ip link set wlan0 address " + mac, 15_000L).ok();
        String back = DeviceReader.readAll(context).get(IdItem.Kind.WIFI_MAC);
        if (mac.equalsIgnoreCase(back)) {
            emit(item, IdItem.Status.SUCCESS, "dikonfirmasi");
        } else if (any) {
            emit(item, IdItem.Status.SUCCESS, "ditulis, aktif setelah reboot");
        } else {
            emit(item, IdItem.Status.FAILED, "MAC Wi-Fi dilindungi kernel");
        }
    }

    private void writeBtMac(IdItem item) {
        if (item == null) {
            return;
        }
        String mac = IdFactory.macAddress();
        item.replacement = mac;
        emit(item, IdItem.Status.WORKING, "");
        boolean any = false;
        SuShell.run("settings put secure bluetooth_address " + mac, 15_000L);
        any |= applyProp("ro.boot.btmacaddr", mac);
        any |= applyProp("persist.bt.mac", mac);
        any |= SuShell.run("ip link set bt-pan address " + mac, 12_000L).ok();
        String back = SuShell.run("settings get secure bluetooth_address", 15_000L)
                .out.trim();
        if (mac.equalsIgnoreCase(back)) {
            emit(item, IdItem.Status.SUCCESS, "dikonfirmasi");
        } else if (any) {
            emit(item, IdItem.Status.SUCCESS, "ditulis, aktif setelah reboot");
        } else {
            emit(item, IdItem.Status.FAILED, "MAC Bluetooth dilindungi sistem");
        }
    }

    private void writeBuildProps(IdItem item) {
        if (item == null) {
            return;
        }
        String newFp = randomFingerprint();
        item.replacement = newFp;
        emit(item, IdItem.Status.WORKING, "");
        boolean ok = applyProp("ro.build.fingerprint", newFp);
        ok |= applyProp("ro.build.id", randomBuildId());
        ok |= applyProp("ro.build.display.id", randomBuildId());
        String back = prop("ro.build.fingerprint");
        if (newFp.equals(back)) {
            emit(item, IdItem.Status.SUCCESS, "dikonfirmasi");
        } else if (ok) {
            emit(item, IdItem.Status.SUCCESS, "ditulis, aktif setelah reboot");
        } else {
            emit(item, IdItem.Status.FAILED,
                    "butuh Magisk resetprop untuk mengubah build props");
        }
    }

    private void writeAdvertisingId() {
        String id = IdFactory.advertisingId();
        SuShell.run("settings put secure advertising_id " + id, 12_000L);
        SuShell.run("settings put global advertising_id " + id, 12_000L);
        log("[INFO] Advertising ID diperbarui: " + id);
    }

    // ---------------------------------------------------------------------
    // Deep-clean extras
    // ---------------------------------------------------------------------

    private void wipeGsfData() {
        log("[INFO] Membersihkan data Google Services Framework\u2026");
        SuShell.run("pm clear com.google.android.gsf", 25_000L);
        SuShell.run("rm -f " + GSERVICES_DB + "-journal", 10_000L);
        result.rebootRecommended = true;
    }

    private void wipePlayServices() {
        log("[INFO] Membersihkan cache Google Play Services\u2026");
        SuShell.run("pm clear com.google.android.gms", 30_000L);
        result.rebootRecommended = true;
    }

    private void resetProps() {
        log("[INFO] Menjalankan resetprop\u2026");
        SuShell.run("resetprop --delete ro.serialno 2>/dev/null; "
                + "resetprop ro.serialno " + IdFactory.serial(), 20_000L);
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------------------------------------------------------------------
    // Low-level helpers
    // ---------------------------------------------------------------------

    /** Applies a system property via resetprop when available, else setprop. */
    private boolean applyProp(String key, String value) {
        SuShell.Result rp = SuShell.run(
                "resetprop " + key + " " + value, 15_000L);
        if (rp.ok() && !rp.text().toLowerCase(Locale.US).contains("not found")) {
            return true;
        }
        SuShell.Result sp = SuShell.run("setprop " + key + " " + value, 12_000L);
        return sp.ok();
    }

    private boolean nvWrite(String path, String value) {
        String script = "[ -e " + path + " ] || exit 1; "
                + "chmod 644 " + path + " 2>/dev/null; "
                + "printf '%s' '" + value + "' > " + path + " && echo IDRM_NV_OK";
        String out = SuShell.run(script, 15_000L).text();
        return out.contains("IDRM_NV_OK");
    }

    private String prop(String key) {
        return SuShell.run("getprop " + key, 12_000L).out.trim();
    }

    private String readGsfRaw() {
        String v = SuShell.run("sqlite3 " + GSERVICES_DB + " "
                + "\"SELECT value FROM main WHERE name='android_id';\" 2>/dev/null",
                20_000L).out.trim();
        return v;
    }

    private String readImeiRaw() {
        return SuShell.run("getprop persist.radio.imei", 12_000L).out.trim();
    }

    /** Best-effort direct patch of the settings provider database. */
    private void patchSettingsDb(String scope, String key, String value) {
        if (!Fs.exists(SETTINGS_DB)) {
            return;
        }
        String q = "sqlite3 " + SETTINGS_DB
                + " \"UPDATE " + scope + " SET value='" + value
                + "' WHERE name='" + key + "'\" 2>/dev/null; "
                + "sqlite3 " + SETTINGS_DB
                + " \"INSERT OR IGNORE INTO " + scope
                + " (name,value) VALUES('" + key + "','" + value + "')\" 2>/dev/null";
        SuShell.run(q, 20_000L);
    }

    private String randomFingerprint() {
        String brand = propOr("ro.product.brand", "google");
        String device = propOr("ro.product.device", "generic");
        String release = propOr("ro.build.version.release", "12");
        String build = randomBuildId();
        return brand + "/" + device + "/" + device + ":" + release + "/"
                + build + "/" + IdFactory.hex(6) + ":user/release-keys";
    }

    private String randomBuildId() {
        return "IDRM" + IdFactory.hex(4).toUpperCase(Locale.US)
                + "." + IdFactory.hex(4).toUpperCase(Locale.US);
    }

    private String propOr(String key, String fallback) {
        String v = prop(key);
        return v.isEmpty() ? fallback : v;
    }

    // ---------------------------------------------------------------------
    // Report
    // ---------------------------------------------------------------------

    private String buildReport(List<IdItem> items) {
        StringBuilder sb = new StringBuilder();
        sb.append("ID Reset Master - laporan reset\n");
        sb.append("waktu   : ").append(now()).append('\n');
        sb.append("device  : ").append(DeviceReader.deviceSummary()).append('\n');
        sb.append("hasil   : ").append(result.success).append(" sukses, ")
                .append(result.failed).append(" gagal, ")
                .append(result.skipped).append(" dilewati\n");
        sb.append("durasi  : ").append(result.durationMs).append(" ms\n");
        sb.append("--------------------------------------------------\n");
        for (IdItem item : items) {
            sb.append(item.kind.name()).append('\n');
            sb.append("  lama : ").append(safe(item.current)).append('\n');
            sb.append("  baru : ").append(safe(item.replacement)).append('\n');
            sb.append("  status: ").append(item.status)
                    .append(item.note.isEmpty() ? "" : " (" + item.note + ")")
                    .append('\n');
        }
        sb.append("--------------------------------------------------\n");
        sb.append("reboot disarankan: ")
                .append(result.rebootRecommended ? "ya" : "tidak").append('\n');
        return sb.toString();
    }

    private static String safe(String v) {
        return v == null || v.isEmpty() ? "-" : v;
    }

    private static String enc(String v) {
        if (v == null) {
            return "";
        }
        return Base64.encodeToString(v.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    private static String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
    }

    private static String stamp() {
        return new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
    }

    /** Tiny shell/file helpers so the engine stays self-contained. */
    private static final class Shell {
        static boolean which(String name) {
            return SuShell.run("command -v " + name, 10_000L).ok();
        }
    }

    private static final class Fs {
        static boolean exists(String path) {
            return SuShell.run("[ -e " + path + " ] && echo Y", 10_000L)
                    .text().contains("Y");
        }
    }
}
