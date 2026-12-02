package com.muostafa.bothost;
import android.app.*;
import android.content.*;
import android.os.Build;
import com.muostafa.bothost.engine.*;
import java.io.*;
import java.util.*;

public class BotManager implements BotRunner.Listener, Host.Callbacks {
    private static BotManager inst;
    public static synchronized BotManager get(Context c) { if (inst == null) inst = new BotManager(c.getApplicationContext()); return inst; }
    public final Context ctx; public final BotStore store; private final String prelude;
    private final Map<String, BotRunner> runners = new LinkedHashMap<>();
    private int notifId = 2000;
    private BotManager(Context c) {
        ctx = c; store = new BotStore(new File(c.getFilesDir(), "bots"));
        String p = "";
        try { InputStream in = c.getAssets().open("prelude.js"); ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n); in.close(); p = o.toString("UTF-8"); } catch (Exception ignored) {}
        prelude = p;
    }
    public synchronized BotRunner runner(String id) { return runners.get(id); }
    public synchronized int runningCount() { int n = 0; for (BotRunner r : runners.values()) if (r.isAlive()) n++; return n; }
    public synchronized boolean anyEnabled() { for (String id : store.ids()) if (store.load(id).enabled) return true; return false; }

    public synchronized void startBot(String id) {
        BotStore.Bot b = store.load(id); if (b == null) return;
        store.setEnabled(id, true);
        BotRunner r = runners.get(id);
        if (r != null && r.isAlive()) { return; }
        r = new BotRunner(id, b.name, b.code, b.config, prelude, store.dir(id), this, this);
        runners.put(id, r); r.start();
        BotService.ensure(ctx);
    }
    public synchronized void stopBot(String id) {
        store.setEnabled(id, false);
        BotRunner r = runners.get(id); if (r != null) r.stop();
        BotService.refresh(ctx);
    }
    public synchronized void restartBot(String id) {
        BotRunner r = runners.get(id); if (r != null) { r.stop(); }
        startBot(id);
    }
    public synchronized void startEnabled() {
        for (String id : store.ids()) { BotStore.Bot b = store.load(id); if (b != null && b.enabled) { BotRunner r = runners.get(id); if (r == null || !r.isAlive()) startBot(id); } }
    }
    public synchronized void stopAll() { for (String id : store.ids()) stopBot(id); }
    public synchronized void deleteBot(String id) { BotRunner r = runners.remove(id); if (r != null) r.stop(); store.delete(id); }
    public synchronized void stopAllKeepEnabled() { for (BotRunner r : runners.values()) r.stop(); }

    @Override public void onChange(BotRunner r) { BotService.refresh(ctx); }
    @Override public void notify(String botName, String title, String text) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("alerts", "تنبيهات البوتات", NotificationManager.IMPORTANCE_DEFAULT));
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(ctx, "alerts") : new Notification.Builder(ctx);
            b.setSmallIcon(android.R.drawable.stat_notify_chat).setContentTitle(title + " (" + botName + ")").setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
              .setContentIntent(PendingIntent.getActivity(ctx, 0, new Intent(ctx, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0)));
            nm.notify(notifId++ % 50 + 2000, b.build());
        } catch (Exception ignored) {}
    }
}
