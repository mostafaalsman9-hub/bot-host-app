package com.muostafa.bothost;
import android.app.*;
import android.content.*;
import android.net.wifi.WifiManager;
import android.os.*;

public class BotService extends Service {
    static final String CH = "host", ACT_STOP_ALL = "com.muostafa.bothost.STOP_ALL";
    private PowerManager.WakeLock wl; private WifiManager.WifiLock wifi;
    private static volatile boolean running = false;
    public static boolean isRunning() { return running; }

    public static void ensure(Context c) {
        Intent i = new Intent(c, BotService.class);
        try { if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i); } catch (Exception ignored) {}
    }
    public static void refresh(Context c) { if (running) ensure(c); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        BotManager m = BotManager.get(this);
        if (intent != null && ACT_STOP_ALL.equals(intent.getAction())) {
            m.stopAll();
            running = false;
            stopForeground(true); stopSelf();
            return START_NOT_STICKY;
        }
        running = true;
        startForeground(1, buildNotification(m));
        if (wl == null) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bothost:run"); wl.setReferenceCounted(false); wl.acquire();
            try { WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE); wifi = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "bothost:wifi"); wifi.setReferenceCounted(false); wifi.acquire(); } catch (Exception ignored) {}
        }
        m.startEnabled();
        scheduleWatchdog(this);
        if (m.runningCount() == 0 && !m.anyEnabled()) { // nothing to host: free the wake lock and leave
            running = false; stopForeground(true); stopSelf(); return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    private Notification buildNotification(BotManager m) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) { NotificationChannel c = new NotificationChannel(CH, "تشغيل البوتات", NotificationManager.IMPORTANCE_LOW); c.setShowBadge(false); nm.createNotificationChannel(c); }
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), fl);
        Intent s = new Intent(this, BotService.class).setAction(ACT_STOP_ALL);
        PendingIntent stop = PendingIntent.getService(this, 1, s, fl);
        int n = m.runningCount();
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("مضيف البوتات شغال")
         .setContentText(n + " بوت شغال في الخلفية").setOngoing(true).setContentIntent(open)
         .addAction(new Notification.Action.Builder(null, "إيقاف الكل", stop).build());
        return b.build();
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        // swiped from recents: make sure we come back
        if (BotManager.get(this).anyEnabled()) scheduleRestart(this, 2000);
        super.onTaskRemoved(rootIntent);
    }
    @Override public void onDestroy() {
        running = false;
        if (wl != null && wl.isHeld()) wl.release();
        if (wifi != null && wifi.isHeld()) wifi.release();
        super.onDestroy();
    }

    static void scheduleWatchdog(Context c) { scheduleRestart(c, 10 * 60 * 1000); }
    static void scheduleRestart(Context c, long delayMs) {
        AlarmManager am = (AlarmManager) c.getSystemService(ALARM_SERVICE);
        PendingIntent pi = PendingIntent.getBroadcast(c, 7, new Intent(c, WatchdogReceiver.class), PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        long at = SystemClock.elapsedRealtime() + delayMs;
        try {
            if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
            else am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
        } catch (Exception ignored) {}
    }
}
