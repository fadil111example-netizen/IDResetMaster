package com.khusus.deviceidreset.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.khusus.deviceidreset.R;
import com.khusus.deviceidreset.core.RootManager;

/**
 * Shown when the device is not rooted. Explains what is required and offers a
 * direct route back once the user has arranged superuser access.
 */
public class NoRootActivity extends AppCompatActivity {

    public static final String EXTRA_STATE = "extra_state";

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_no_root);

        TextView headline = findViewById(R.id.noRootHeadline);
        TextView body = findViewById(R.id.noRootBody);
        View dot = findViewById(R.id.noRootDot);

        String state = getIntent().getStringExtra(EXTRA_STATE);
        boolean denied = state != null && state.contains("DENIED");
        if (denied) {
            headline.setText(R.string.status_root_denied);
            dot.setBackgroundResource(R.drawable.dot_amber);
        } else {
            headline.setText(R.string.status_no_root_title);
            dot.setBackgroundResource(R.drawable.dot_red);
        }

        findViewById(R.id.btnCheckRoot).setOnClickListener(v -> {
            v.setEnabled(false);
            new Thread(() -> {
                final RootManager.State s = RootManager.detect(NoRootActivity.this);
                runOnUiThread(() -> {
                    v.setEnabled(true);
                    if (s == RootManager.State.GRANTED) {
                        startActivity(new Intent(this, MainActivity.class));
                        finish();
                    } else {
                        headline.setText(R.string.status_root_denied);
                        dot.setBackgroundResource(R.drawable.dot_amber);
                        body.setText(R.string.status_root_denied_desc);
                    }
                });
            }, "no-root-probe").start();
        });

        findViewById(R.id.btnOpenSettings).setOnClickListener(v -> {
            openAppSettings();
        });

        findViewById(R.id.btnClose).setOnClickListener(v -> finish());
    }

    private void openAppSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null));
            startActivity(i);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Throwable ignored) {
            }
        }
    }
}
