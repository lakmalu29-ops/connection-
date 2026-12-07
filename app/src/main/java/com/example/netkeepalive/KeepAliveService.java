package com.example.netkeepalive;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.TrafficStats;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.telephony.TelephonyManager;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class KeepAliveService extends Service {

    public interface StatusListener {
        void onUpdate(String status, String speed, String netType, boolean running);
    }

    public static final String EXTRA_INTERVAL_MS = "interval_ms";
    public static final String ACTION_PING_NOW = "com.example.netkeepalive.PING_NOW";
    private static final String CHANNEL_ID = "hutch_net_booster_channel";

    private static final String[] ENDPOINTS = {
            "https://hutch.lk",
            "https://www.google.com/generate_204",
            "https://1.1.1.1/cdn-cgi/trace"
    };

    private static volatile StatusListener listener;
    public static volatile boolean isRunning = false;
    public static volatile String lastStatus = "Status: Stopped";
    public static volatile String lastSpeed = "Download: 0 KB/s  |  Upload: 0 KB/s";
    public static volatile String lastNetType = "Carrier: Checking...";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private PowerManager.WakeLock wakeLock;

    private long intervalMs = 5000;
    private int count = 0;
    private int failStreak = 0;
    private long lastRxBytes = 0;
    private long lastTxBytes = 0;
    private long lastSpeedTime = 0;

    public static void setListener(StatusListener l) {
        listener = l;
    }

    private final Runnable speedTask = new Runnable() {
        @Override
        public void run() {
            if (!isRunning) return;
            long now = System.currentTimeMillis();
            long rx = TrafficStats.getTotalRxBytes();
            long tx = TrafficStats.getTotalTxBytes();
            if (lastSpeedTime > 0 && rx >= lastRxBytes && tx >= lastTxBytes) {
                double sec = (now - lastSpeedTime) / 1000.0;
                if (sec > 0) {
                    long downKbps = (long) (((rx - lastRxBytes) / 1024.0) / sec);
                    long upKbps = (long) (((tx - lastTxBytes) / 1024.0) / sec);
                    lastSpeed = "Download: " + formatSpeed(downKbps) + "  |  Upload: " + formatSpeed(upKbps);
                }
            }
            lastRxBytes = rx;
            lastTxBytes = tx;
            lastSpeedTime = now;
            lastNetType = detectNetworkType();

            handler.post(() -> {
                if (listener != null) {
                    listener.onUpdate(lastStatus, lastSpeed, lastNetType, isRunning);
                }
            });
            handler.postDelayed(this, 1000);
        }
    };

    private final Runnable pingTask = new Runnable() {
        @Override
        public void run() {
            if (!isRunning) return;
            runSinglePing();
            handler.postDelayed(this, intervalMs);
        }
    };

    private void runSinglePing() {
        executor.execute(() -> {
            long start = System.currentTimeMillis();
            String target = ENDPOINTS[count % ENDPOINTS.length];
            String msg;
            try {
                InetAddress.getByName("1.1.1.1");
                URL url = new URL(target);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("HEAD");
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(3000);
                conn.setUseCaches(false);
                int code = conn.getResponseCode();
                long ms = System.currentTimeMillis() - start;
                conn.disconnect();
                count++;
                failStreak = 0;
                msg = "Active (" + count + ") | Ping: " + ms + " ms (HTTP " + code + ")";
            } catch (Exception e) {
                failStreak++;
                if (failStreak >= 2) {
                    msg = "Connection Stalled! Toggle Airplane Mode or DNS";
                } else {
                    msg = "Retrying... (" + e.getClass().getSimpleName() + ")";
                }
            }
            lastStatus = msg;
            updateNotification(msg + " | " + lastSpeed);
            handler.post(() -> {
                if (listener != null) {
                    listener.onUpdate(lastStatus, lastSpeed, lastNetType, isRunning);
                }
            });
        });
    }

    private String formatSpeed(long kbps) {
        if (kbps >= 1024) {
            return String.format("%.1f MB/s", kbps / 1024.0);
        }
        return kbps + " KB/s";
    }

    private String detectNetworkType() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return "Carrier: Unknown";
        Network net = cm.getActiveNetwork();
        if (net == null) return "Carrier: Disconnected";
        NetworkCapabilities caps = cm.getNetworkCapabilities(net);
        if (caps == null) return "Carrier: Offline";
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
            TelephonyManager tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            String op = tm != null ? tm.getNetworkOperatorName() : "";
            if (op != null && !op.trim().isEmpty()) {
                return "Mobile Data: " + op.trim();
            }
            return "Mobile Data (4G/5G)";
        }
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Network: Wi-Fi";
        return "Network: Connected";
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_PING_NOW.equals(intent.getAction())) {
            runSinglePing();
            return START_STICKY;
        }
        if (intent != null) {
            intervalMs = intent.getLongExtra(EXTRA_INTERVAL_MS, 5000);
        }
        createNotificationChannel();
        Notification notification = buildNotification("Auto-refreshing every " + (intervalMs / 1000) + "s");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(1, notification);
        }

        if (wakeLock == null) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NetKeepAlive::HutchLock");
                wakeLock.acquire();
            }
        }

        if (!isRunning) {
            isRunning = true;
            count = 0;
            failStreak = 0;
            lastRxBytes = TrafficStats.getTotalRxBytes();
            lastTxBytes = TrafficStats.getTotalTxBytes();
            lastSpeedTime = System.currentTimeMillis();
            handler.post(speedTask);
            handler.post(pingTask);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        handler.removeCallbacks(pingTask);
        handler.removeCallbacks(speedTask);
        executor.shutdownNow();
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        lastStatus = "Status: Stopped";
        if (listener != null) {
            listener.onUpdate(lastStatus, lastSpeed, lastNetType, false);
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Hutch Net Booster",
                    NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification(String text) {
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return builder
                .setContentTitle("Hutch Net Booster Active")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setOngoing(true)
                .build();
    }

    private void updateNotification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(1, buildNotification(text));
        }
    }
}
