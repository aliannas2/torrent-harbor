/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.qbittorrent.android.tooling;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Host-tooling experiment; deliberately contains no engine or networking. */
public final class MainActivity extends Activity {
    private final ExecutorService checks = Executors.newSingleThreadExecutor();
    private boolean passed;

    private static void event(String name, String result) {
        Log.i("QbtTooling", "{\"schema_version\":1,\"event\":\"" + name
            + "\",\"result\":\"" + result + "\",\"engine\":\"not_integrated\"}");
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        getWindow().getDecorView().setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(
                android.view.WindowInsets.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        passed = state != null && state.getBoolean("self_check_passed", false);
        if (passed) ((TextView) findViewById(R.id.check_result)).setText(R.string.check_passed);
        findViewById(R.id.self_check).setOnClickListener(this::selfCheck);
        event("activity_created", state == null ? "cold_start" : "recreated");
    }

    @Override public void onResume() {
        super.onResume();
        event("activity_resumed", "ready");
    }

    private void selfCheck(View view) {
        Button button = (Button) view;
        button.setEnabled(false);
        checks.execute(() -> {
            File probe = null;
            boolean ok = false;
            try {
                probe = File.createTempFile("tooling-check-", ".tmp", getCacheDir());
                String expected = "qbt-tooling-poc";
                Files.write(probe.toPath(), expected.getBytes(StandardCharsets.UTF_8));
                ok = expected.equals(new String(Files.readAllBytes(probe.toPath()), StandardCharsets.UTF_8));
            } catch (IOException error) {
                event("storage_check_error", error.getClass().getSimpleName());
            } finally {
                if (probe != null && !probe.delete()) ok = false;
            }
            event("self_check", ok ? "passed" : "failed");
            final boolean success = ok;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                passed = success;
                ((TextView) findViewById(R.id.check_result)).setText(
                    passed ? R.string.check_passed : R.string.check_failed);
                button.setEnabled(true);
            });
        });
    }

    @Override public void onSaveInstanceState(Bundle state) {
        state.putBoolean("self_check_passed", passed);
        super.onSaveInstanceState(state);
    }

    @Override public void onDestroy() {
        checks.shutdown();
        super.onDestroy();
    }
}
