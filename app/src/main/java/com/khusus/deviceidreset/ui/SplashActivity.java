package com.khusus.deviceidreset.ui;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.khusus.deviceidreset.R;
import com.khusus.deviceidreset.core.RootManager;

/**
 * Boot animation + root gate. The heavy root probe runs on a worker thread so
 * the UI never freezes, then the correct screen is opened.
 */
public class SplashActivity extends AppCompatActivity {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView status;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        status = findViewById(R.id.splashStatus);
        View ring = findViewById(R.id.splashRing);
        View logo = findViewById(R.id.splashLogo);

        pulse(ring);
        float bob = getResources().getDisplayMetrics().density * 10f;
        ObjectAnimator bobAnim = ObjectAnimator.ofFloat(logo, "translationY", 0f, -bob, 0f);
        bobAnim.setDuration(1800);
        bobAnim.setRepeatCount(ValueAnimator.INFINITE);
        bobAnim.setInterpolator(new AccelerateDecelerateInterpolator());
        bobAnim.start();

        handler.postDelayed(this::checkRoot, 900);
    }

    private void pulse(View view) {
        ObjectAnimator scaleX = ObjectAnimator.ofFloat(view, "scaleX", 1f, 1.18f, 1f);
        ObjectAnimator scaleY = ObjectAnimator.ofFloat(view, "scaleY", 1f, 1.18f, 1f);
        ObjectAnimator alpha = ObjectAnimator.ofFloat(view, "alpha", 0.55f, 1f, 0.55f);
        for (ObjectAnimator a : new ObjectAnimator[]{scaleX, scaleY, alpha}) {
            a.setDuration(1600);
            a.setRepeatCount(ValueAnimator.INFINITE);
            a.setInterpolator(new AccelerateDecelerateInterpolator());
            a.start();
        }
    }

    private void checkRoot() {
        if (status != null) {
            status.setText(R.string.splash_checking);
        }
        new Thread(() -> {
            final RootManager.State state = RootManager.detect(SplashActivity.this);
            handler.postDelayed(() -> go(state), 500);
        }, "root-probe").start();
    }

    private void go(RootManager.State state) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        Intent intent;
        if (state == RootManager.State.GRANTED) {
            intent = new Intent(this, MainActivity.class);
        } else {
            intent = new Intent(this, NoRootActivity.class);
            intent.putExtra(NoRootActivity.EXTRA_STATE, state.name());
        }
        startActivity(intent);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
    }
}
