package com.example.netkeepalive;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Button;
import android.widget.RadioGroup;
import android.widget.TextView;

public class MainActivity extends Activity {

    private Button toggleBtn;
    private TextView statusText;
    private RadioGroup intervalGroup;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        toggleBtn = findViewById(R.id.toggleBtn);
        statusText = findViewById(R.id.statusText);
        intervalGroup = findViewById(R.id.intervalGroup);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 100);
            }
        }

        toggleBtn.setOnClickListener(v -> {
            if (KeepAliveService.isRunning) {
                stopService(new Intent(this, KeepAliveService.class));
                updateUi(KeepAliveService.lastStatus, false);
            } else {
                long intervalMs = 5000;
                int checked = intervalGroup.getCheckedRadioButtonId();
                if (checked == R.id.rb3s) intervalMs = 3000;
                else if (checked == R.id.rb10s) intervalMs = 10000;

                Intent intent = new Intent(this, KeepAliveService.class);
                intent.putExtra(KeepAliveService.EXTRA_INTERVAL_MS, intervalMs);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(intent);
                } else {
                    startService(intent);
                }
                updateUi("Starting...", true);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        KeepAliveService.setListener((status, running) -> updateUi(status, running));
        updateUi(KeepAliveService.lastStatus, KeepAliveService.isRunning);
    }

    @Override
    protected void onPause() {
        KeepAliveService.setListener(null);
        super.onPause();
    }

    private void updateUi(String status, boolean running) {
        statusText.setText(status);
        toggleBtn.setText(running ? "STOP AUTO-REFRESH" : "START AUTO-REFRESH");
    }
}
