package com.khusus.deviceidreset.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.khusus.deviceidreset.R;
import com.khusus.deviceidreset.core.DeviceReader;
import com.khusus.deviceidreset.core.ResetEngine;
import com.khusus.deviceidreset.core.RootManager;
import com.khusus.deviceidreset.core.SuShell;
import com.khusus.deviceidreset.model.IdItem;
import com.khusus.deviceidreset.util.ReportExporter;

import java.util.List;
import java.util.Map;

/**
 * The control dashboard: shows every identifier, runs the total reset and
 * exposes backup, restore, export and reboot actions.
 */
public class MainActivity extends AppCompatActivity implements ResetEngine.Listener {

    private final Handler ui = new Handler(Looper.getMainLooper());
    private IdAdapter adapter;
    private TextView logView;
    private LinearProgressIndicator progress;
    private TextView progressLabel;
    private TextView deviceLabel;
    private TextView resultLabel;
    private View heroDot;
    private TextView heroStatus;
    private MaterialButton btnReset;
    private MaterialButton btnRestore;
    private boolean busy;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        adapter = new IdAdapter();
        RecyclerView list = findViewById(R.id.idList);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);
        list.setNestedScrollingEnabled(false);

        logView = findViewById(R.id.logView);
        progress = findViewById(R.id.progress);
        progressLabel = findViewById(R.id.progressLabel);
        deviceLabel = findViewById(R.id.deviceLabel);
        resultLabel = findViewById(R.id.resultLabel);
        heroDot = findViewById(R.id.heroDot);
        heroStatus = findViewById(R.id.heroStatus);
        btnReset = findViewById(R.id.btnReset);
        btnRestore = findViewById(R.id.btnRestore);

        deviceLabel.setText(DeviceReader.deviceSummary());
        wireActions();
        refreshRoot();
        refreshIds();
    }

    private void wireActions() {
        btnReset.setOnClickListener(v -> confirmReset());
        findViewById(R.id.btnRefresh).setOnClickListener(v -> refreshIds());
        findViewById(R.id.btnCopy).setOnClickListener(v -> copyAll());
        findViewById(R.id.btnExport).setOnClickListener(v -> exportReport());
        findViewById(R.id.btnReboot).setOnClickListener(v -> confirmReboot());
        findViewById(R.id.btnBackup).setOnClickListener(v -> doBackup());
        btnRestore.setOnClickListener(v -> doRestore());
        findViewById(R.id.btnAdvance).setOnClickListener(v -> showAdvanced());
    }

    // ---------------------------------------------------------------------
    // Root / id refresh
    // ---------------------------------------------------------------------

    private void refreshRoot() {
        new Thread(() -> {
            RootManager.State state = RootManager.detect(this);
            String shell = RootManager.shellProbe();
            ui.post(() -> {
                if (state == RootManager.State.GRANTED) {
                    heroDot.setBackgroundResource(R.drawable.dot_green);
                    heroStatus.setText(R.string.status_root_ok);
                    btnReset.setEnabled(true);
                } else {
                    heroDot.setBackgroundResource(R.drawable.dot_red);
                    heroStatus.setText(state == RootManager.State.DENIED
                            ? R.string.status_root_denied : R.string.status_no_root_title);
                    btnReset.setEnabled(false);
                }
                if (!shell.isEmpty()) {
                    log("shell: " + firstLine(shell));
                }
            });
        }, "root-refresh").start();
    }

    private void refreshIds() {
        setBusy(true, getString(R.string.progress_preparing));
        new Thread(() -> {
            Map<IdItem.Kind, String> map = DeviceReader.readAll(this);
            final List<IdItem> items = DeviceReader.toItems(map);
            ui.post(() -> {
                adapter.submit(items);
                resultLabel.setText(getString(R.string.label_current) + ": "
                        + items.size() + " identifier");
                setBusy(false, getString(R.string.progress_done));
            });
        }, "id-refresh").start();
    }

    // ---------------------------------------------------------------------
    // Reset flow
    // ---------------------------------------------------------------------

    private void confirmReset() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.confirm_reset_title)
                .setMessage(R.string.confirm_reset_msg)
                .setPositiveButton(R.string.confirm_yes, (d, w) -> startReset(null))
                .setNegativeButton(R.string.confirm_no, null)
                .show();
    }

    private void startReset(ResetEngine.Options options) {
        if (busy) {
            return;
        }
        clearLog();
        logView.append(bold("Reset total dimulai\u2026\n"));
        setBusy(true, getString(R.string.progress_preparing));
        Toast.makeText(this, R.string.toast_reset_started, Toast.LENGTH_SHORT).show();

        new Thread(() -> {
            ResetEngine.Result r = ResetEngine.run(this, this, options);
            ui.post(() -> onResetDone(r));
        }, "reset-engine").start();
    }

    private void onResetDone(ResetEngine.Result r) {
        adapter.submit(r.items);
        setBusy(false, getString(R.string.progress_done));
        resultLabel.setText(getString(R.string.result_success_count,
                r.success, r.total()));
        log("\n" + r.report);

        String msg = r.failed == 0
                ? getString(R.string.toast_reset_success)
                : getString(R.string.toast_reset_failed);
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();

        if (r.rebootRecommended) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.result_title)
                    .setMessage(getString(R.string.result_success_count,
                            r.success, r.total())
                            + "\n\n" + getString(R.string.reboot_required_note)
                            + "\n\n" + getString(R.string.important_note))
                    .setPositiveButton(R.string.confirm_reboot_yes,
                            (d, w) -> rebootNow())
                    .setNeutralButton(R.string.btn_export, (d, w) -> exportReport())
                    .setNegativeButton(R.string.btn_close, null)
                    .show();
        }
    }

    // ---------------------------------------------------------------------
    // Backup / restore / export
    // ---------------------------------------------------------------------

    private void doBackup() {
        new Thread(() -> {
            Map<IdItem.Kind, String> map = DeviceReader.readAll(this);
            String path = ReportExporter.writeBackup(this, map);
            ui.post(() -> Toast.makeText(this,
                    "\u2714 Backup disimpan: " + path, Toast.LENGTH_LONG).show());
        }, "backup").start();
    }

    private void doRestore() {
        if (!ResetEngine.hasBackup(this)) {
            Toast.makeText(this, "Belum ada backup ID asli.", Toast.LENGTH_SHORT).show();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.btn_restore)
                .setMessage("Kembalikan semua ID ke nilai yang tersimpan di backup?")
                .setPositiveButton(R.string.adv_apply, (d, w) -> {
                    clearLog();
                    setBusy(true, "Memulihkan\u2026");
                    new Thread(() -> {
                        ResetEngine.Result r = ResetEngine.restore(this, this);
                        ui.post(() -> {
                            adapter.submit(r.items);
                            setBusy(false, getString(R.string.progress_done));
                            log("\n" + r.report);
                            Toast.makeText(this, "Restore selesai: "
                                    + r.success + " item", Toast.LENGTH_LONG).show();
                        });
                    }, "restore").start();
                })
                .setNegativeButton(R.string.confirm_no, null)
                .show();
    }

    private void exportReport() {
        String report = logView.getText().toString();
        new Thread(() -> {
            String path = ReportExporter.writeReport(this, report);
            ui.post(() -> Toast.makeText(this,
                    "Laporan diekspor ke:\n" + path, Toast.LENGTH_LONG).show());
        }, "export").start();
    }

    private void copyAll() {
        StringBuilder sb = new StringBuilder();
        for (IdItem i : adapter.items()) {
            sb.append(i.kind.name()).append(": ")
                    .append(i.replacement != null && !i.replacement.isEmpty()
                            ? i.replacement : i.current)
                    .append('\n');
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("device-ids", sb.toString()));
            Toast.makeText(this, R.string.toast_copied, Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------------
    // Reboot / advanced
    // ---------------------------------------------------------------------

    private void confirmReboot() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.confirm_reboot_title)
                .setMessage(R.string.confirm_reboot_msg)
                .setPositiveButton(R.string.confirm_reboot_yes, (d, w) -> rebootNow())
                .setNegativeButton(R.string.confirm_no, null)
                .show();
    }

    private void rebootNow() {
        Toast.makeText(this, R.string.toast_reboot_confirm, Toast.LENGTH_SHORT).show();
        new Thread(() -> SuShell.run("reboot", 15_000L), "reboot").start();
    }

    private void showAdvanced() {
        final boolean[] checks = {true, true, false, false};
        String[] labels = {
                getString(R.string.adv_wipe_gsf),
                getString(R.string.adv_reset_props),
                getString(R.string.adv_wipe_adid),
                getString(R.string.adv_wipe_accounts),
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.adv_title)
                .setMultiChoiceItems(labels, checks, (d, which, isChecked) -> checks[which] = isChecked)
                .setPositiveButton(R.string.adv_apply, (d, w) -> {
                    ResetEngine.Options o = new ResetEngine.Options();
                    o.wipeGsfData = checks[0];
                    o.resetProps = checks[1];
                    o.advertisingId = checks[2];
                    o.wipePlayServices = checks[3];
                    startReset(o);
                })
                .setNegativeButton(R.string.confirm_no, null)
                .setMessage(R.string.adv_warn)
                .show();
    }

    // ---------------------------------------------------------------------
    // Engine.Listener (called from the engine thread)
    // ---------------------------------------------------------------------

    @Override
    public void onLog(final String line) {
        ui.post(() -> appendLog(line));
    }

    @Override
    public void onProgress(final int step, final int total, final String label) {
        ui.post(() -> {
            progressLabel.setText(label);
            if (total > 0) {
                progress.setIndeterminate(false);
                progress.setMax(total);
                progress.setProgressCompat(step, true);
            } else {
                progress.setIndeterminate(true);
            }
        });
    }

    @Override
    public void onItem(final IdItem item) {
        ui.post(() -> adapter.update(item));
    }

    // ---------------------------------------------------------------------
    // Small helpers
    // ---------------------------------------------------------------------

    private void appendLog(String line) {
        if (logView == null) {
            return;
        }
        logView.append(line + "\n");
        int scroll = logView.getLayout() != null
                ? logView.getLayout().getLineTop(logView.getLineCount())
                - logView.getHeight() : 0;
        logView.scrollTo(0, Math.max(scroll, 0));
    }

    private void log(String line) {
        ui.post(() -> appendLog(line));
    }

    private CharSequence bold(String s) {
        android.text.SpannableString span = new android.text.SpannableString(s);
        span.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),
                0, s.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return span;
    }

    private void clearLog() {
        logView.setText("");
    }

    private void setBusy(boolean value, String label) {
        busy = value;
        btnReset.setEnabled(!value && RootManager.isGranted(this));
        btnReset.setText(value ? R.string.progress_done : R.string.btn_reset_now);
        progress.setVisibility(value ? View.VISIBLE : View.GONE);
        if (value) {
            progressLabel.setText(label);
            progress.setIndeterminate(true);
        } else {
            progressLabel.setText(label);
            progress.setIndeterminate(false);
            progress.setProgressCompat(progress.getMax(), true);
        }
    }

    private static String firstLine(String s) {
        int i = s.indexOf('\n');
        return i > 0 ? s.substring(0, i) : s;
    }
}
