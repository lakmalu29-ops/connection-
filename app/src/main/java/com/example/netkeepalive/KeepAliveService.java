package com.example.netkeepalive;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class KeepAliveService extends Service {

    public interface StatusListener {
        void onStatusUpdate(String status, boolean running);
    }

    public static final String EXTRA_INTERVAL_MS = "interval_ms";
    private static final String CHANNEL_ID = "net_keep_alive_channel";

    private static volatile StatusListener listener;
    public static volatile boolean isRunning = false;
    public static volatile String lastStatus = "Status: Stopped";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private long intervalMs = 5000;
    private int count = 0;

    public static void setListener(StatusListener l) {
        listener = l;
    }

    private final Runnable pingTask = new Runnable() {
        @Override
        public void run() {
            if (!isRunning) return;
            executor.execute(() -> {
                long start = System.currentTimeMillis();
                String msg;
                try {
                    URL url = new URL("https://www.google.com/generate_204");
                    HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("HEAD");
                    conn.setConnectTimeout(3000);
                    conn.setReadTimeout(3000);
                    conn.setUseCaches(false);
                    int code = conn.getResponseCode();
                    long ms = System.currentTimeMillis() - start;
                    conn.disconnect();
                    count++;
                    msg = "Active (" + count + ") | Ping: " + ms + " ms (HTTP " + code + ")";
                } catch (Exception e) {
                    msg = "Active | Ping failed: " + e.getClass().getSimpleName();
                }
                lastStatus = msg;
                updateNotification(msg);
                handler.post(() -> {
                    if (listener != null) listener.onStatusUpdate(lastStatus, isRunning);
                });
            });
            handler.postDelayed(this, intervalMs);
        }
    };

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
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

        if (!isRunning) {
            isRunning = true;
            count = 0;
            handler.post(pingTask);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        handler.removeCallbacks(pingTask);
        executor.shutdownNow();
        lastStatus = "Status: Stopped";
        if (listener != null) {
            listener.onStatusUpdate(lastStatus, false);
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
                    "Net Keep-Alive Service",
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
                .setContentTitle("Net Keep-Alive Active")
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
