package com.example.netkeepalive;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.RadioGroup;
import android.widget.TextView;

public class MainActivity extends Activity {

    private Button toggleBtn;
    private Button boostNowBtn;
    private Button netSettingsBtn;
    private TextView statusText;
    private TextView speedText;
    private TextView netTypeText;
    private RadioGroup intervalGroup;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        toggleBtn = findViewById(R.id.toggleBtn);
        boostNowBtn = findViewById(R.id.boostNowBtn);
        netSettingsBtn = findViewById(R.id.netSettingsBtn);
        statusText = findViewById(R.id.statusText);
        speedText = findViewById(R.id.speedText);
        netTypeText = findViewById(R.id.netTypeText);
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
                updateUi(KeepAliveService.lastStatus, KeepAliveService.lastSpeed, KeepAliveService.lastNetType, false);
            } else {
                long intervalMs = 5000;
                int checked = intervalGroup.getCheckedRadioButtonId();
                if (checked == R.id.rb3s) intervalMs = 3000;
                else if (checked == R.id.rb10s) intervalMs = 10000;
                else if (checked == R.id.rb15s) intervalMs = 15000;

                Intent intent = new Intent(this, KeepAliveService.class);
                intent.putExtra(KeepAliveService.EXTRA_INTERVAL_MS, intervalMs);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(intent);
                } else {
                    startService(intent);
                }
                updateUi("Starting...", KeepAliveService.lastSpeed, KeepAliveService.lastNetType, true);
            }
        });

        boostNowBtn.setOnClickListener(v -> {
            Intent intent = new Intent(this, KeepAliveService.class);
            intent.setAction(KeepAliveService.ACTION_PING_NOW);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent);
            } else {
                startService(intent);
            }
        });

        netSettingsBtn.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        KeepAliveService.setListener((status, speed, netType, running) ->
                updateUi(status, speed, netType, running));
        updateUi(KeepAliveService.lastStatus, KeepAliveService.lastSpeed,
                KeepAliveService.lastNetType, KeepAliveService.isRunning);
    }

    @Override
    protected void onPause() {
        KeepAliveService.setListener(null);
        super.onPause();
    }

    private void updateUi(String status, String speed, String netType, boolean running) {
        statusText.setText(status);
        speedText.setText(speed);
        netTypeText.setText(netType);
        toggleBtn.setText(running ? "STOP AUTO-REFRESH" : "START AUTO-REFRESH");
    }
}
