package com.muostafa.bothost;
import android.app.*;
import android.content.*;
import android.os.Build;
import com.muostafa.bothost.engine.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.*;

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
    public synchronized int runningCount() { int n = 0; for (BotRunner r : runners.values()) if (r.isAlive()) n++; for (String id : store.ids()) { PyInfo p = pyInfo(id); if (p != null && p.alive && (p.state.equals("RUNNING") || p.state.equals("WAITING_RESTART"))) n++; } return n; }
    public synchronized boolean anyEnabled() { for (String id : store.ids()) if (store.load(id).enabled) return true; return false; }

    public synchronized void startBot(String id) {
        BotStore.Bot b = store.load(id); if (b == null) return;
        store.setEnabled(id, true);
        if ("py".equals(b.type)) { startPy(id); BotService.ensure(ctx); return; }
        BotRunner r = runners.get(id);
        if (r != null && r.isAlive()) { return; }
        r = new BotRunner(id, b.name, b.code, b.config, prelude, store.dir(id), this, this);
        runners.put(id, r); r.start();
        BotService.ensure(ctx);
    }
    public synchronized void stopBot(String id) {
        store.setEnabled(id, false);
        stopPy(id);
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
    public synchronized void deleteBot(String id) { stopPy(id); BotRunner r = runners.remove(id); if (r != null) r.stop(); store.delete(id); }
    public synchronized void stopAllKeepEnabled() { for (BotRunner r : runners.values()) r.stop(); }

    @Override public void onChange(BotRunner r) { if (r.status == BotRunner.Status.ERROR || r.status == BotRunner.Status.FINISHED) store.setEnabled(r.id, false); BotService.refresh(ctx); }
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

    // ---------------- Python bots (one Android process each) ----------------
    static final Class<?>[] SLOTS = { PyService0.class, PyService1.class, PyService2.class, PyService3.class, PyService4.class, PyService5.class };
    public static class PyInfo { public String state = "STOPPED"; public long startedAt; public int restarts; public String error = ""; public boolean alive; }
    private Set<Integer> aliveSlots() {
        Set<Integer> r = new HashSet<>();
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            for (ActivityManager.RunningAppProcessInfo p : am.getRunningAppProcesses()) {
                int i = p.processName.lastIndexOf(":py");
                if (i >= 0) try { r.add(Integer.parseInt(p.processName.substring(i + 3))); } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return r;
    }
    private int slotOf(String id) {
        for (int i = 0; i < SLOTS.length; i++) if (id.equals(BotStore.read(PyService.slotFile(ctx, i), "").trim())) return i;
        return -1;
    }
    public synchronized PyInfo pyInfo(String id) {
        BotStore.Bot b = null; PyInfo p = new PyInfo();
        String st = BotStore.read(new File(store.dir(id), "status.txt"), "");
        if (!st.isEmpty()) { String[] f = st.trim().split("\t", 4); p.state = f[0]; try { p.startedAt = Long.parseLong(f[1]); p.restarts = Integer.parseInt(f[2]); } catch (Exception ignored) {} if (f.length > 3) p.error = f[3]; }
        int slot = slotOf(id); p.alive = slot >= 0 && aliveSlots().contains(slot);
        if (!p.alive && (p.state.equals("RUNNING") || p.state.equals("WAITING_RESTART"))) p.state = "STOPPED";
        if (p.state.equals("ERROR") || p.state.equals("FINISHED")) { store.setEnabled(id, false); }
        return p;
    }
    private void startPy(String id) {
        int cur = slotOf(id); Set<Integer> alive = aliveSlots();
        if (cur >= 0 && alive.contains(cur)) return;
        int slot = -1;
        for (int i = 0; i < SLOTS.length; i++) { String owner = BotStore.read(PyService.slotFile(ctx, i), "").trim(); if (!alive.contains(i) && (owner.isEmpty() || owner.equals(id) || !store.ids().contains(owner) || !store.load(owner).enabled)) { slot = i; break; } }
        if (slot < 0) { new LogBuffer(new File(store.dir(id), "log.txt")).add("✖ وصلت للحد الأقصى: 6 بوتات بايثون في نفس الوقت. أوقف واحد."); return; }
        if (cur >= 0 && cur != slot) PyService.slotFile(ctx, cur).delete();
        new File(store.dir(id), "status.txt").delete();
        BotStore.write(PyService.slotFile(ctx, slot), id);
        Intent i = new Intent(ctx, SLOTS[slot]).putExtra("bot", id);
        try { if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i); else ctx.startService(i); } catch (Exception e) { new LogBuffer(new File(store.dir(id), "log.txt")).add("✖ تعذر تشغيل بايثون: " + e); }
    }
    private void stopPy(String id) {
        int slot = slotOf(id); if (slot < 0) return;
        PyService.slotFile(ctx, slot).delete();
        try { ctx.stopService(new Intent(ctx, SLOTS[slot])); } catch (Exception ignored) {}
        File st = new File(store.dir(id), "status.txt"); String s = BotStore.read(st, "");
        if (s.startsWith("RUNNING") || s.startsWith("WAITING")) st.delete();
    }
}
