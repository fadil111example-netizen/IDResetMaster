package com.khusus.deviceidreset.util;

import android.content.Context;

import com.khusus.deviceidreset.core.DeviceReader;
import com.khusus.deviceidreset.core.IdFactory;
import com.khusus.deviceidreset.model.IdItem;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

/**
 * Writes backup and report files to the app's external files folder so the
 * user can locate them with any file manager.
 */
public final class ReportExporter {

    private ReportExporter() {
    }

    private static String stamp() {
        return new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
    }

    private static File dir(Context context) {
        File d = new File(context.getExternalFilesDir(null), "exports");
        if (!d.exists()) {
            d.mkdirs();
        }
        return d;
    }

    public static String writeReport(Context context, String content) {
        try {
            File f = new File(dir(context), "reset_report_" + stamp() + ".txt");
            write(f, content == null ? "" : content);
            return f.getAbsolutePath();
        } catch (Throwable t) {
            return "(gagal menyimpan: " + t.getMessage() + ")";
        }
    }

    public static String writeBackup(Context context, Map<IdItem.Kind, String> map) {
        try {
            StringBuilder sb = new StringBuilder();
            sb.append("# ID Reset Master - backup ID asli\n");
            sb.append("# waktu : ").append(new SimpleDateFormat(
                    "yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date())).append('\n');
            sb.append("# device: ").append(DeviceReader.deviceSummary()).append('\n');
            sb.append("--------------------------------------------------\n");
            for (Map.Entry<IdItem.Kind, String> e : map.entrySet()) {
                sb.append(e.getKey().name()).append(" = ").append(e.getValue()).append('\n');
            }
            sb.append("--------------------------------------------------\n");
            sb.append("# checksum: ").append(IdFactory.sha256(sb.toString())).append('\n');

            File f = new File(dir(context), "id_backup_" + stamp() + ".txt");
            write(f, sb.toString());
            return f.getAbsolutePath();
        } catch (Throwable t) {
            return "(gagal menyimpan: " + t.getMessage() + ")";
        }
    }

    private static void write(File f, String content) throws Exception {
        FileOutputStream fos = new FileOutputStream(f);
        try {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        } finally {
            fos.close();
        }
    }
}
