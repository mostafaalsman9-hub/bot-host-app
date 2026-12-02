package com.muostafa.bothost;
import android.app.*;
import android.content.*;
import android.os.*;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import com.muostafa.bothost.engine.BotStore;
import java.io.File;

/** Runs ONE Python bot in its own Android process (":pyN"), so it can be stopped by killing the process. */
public abstract class PyService extends Service {
    abstract int slot();
    static final String ACT_STOP = "com.muostafa.bothost.PY_STOP";
    private Thread thread;

    @Override public IBinder onBind(Intent i) { return null; }

    static File slotFile(Context c, int slot) { return new File(c.getFilesDir(), "pyslot" + slot); }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACT_STOP.equals(intent.getAction())) {
            stopForeground(true); stopSelf(); return START_NOT_STICKY;
        }
        String botId = intent != null ? intent.getStringExtra("bot") : null;
        if (botId == null) botId = BotStore.read(slotFile(this, slot()), "").trim();   // restarted by the system
        if (botId.isEmpty()) { stopSelf(); return START_NOT_STICKY; }
        BotStore store = new BotStore(new File(getFilesDir(), "bots"));
        BotStore.Bot b = store.load(botId);
        if (b == null || !"py".equals(b.type)) { stopSelf(); return START_NOT_STICKY; }
        startForeground(100 + slot(), notification(b.name));
        if (thread == null) {
            final File dir = store.dir(botId); final String cfg = b.config;
            thread = new Thread(() -> {
                try {
                    if (!Python.isStarted()) Python.start(new AndroidPlatform(PyService.this));
                    Python.getInstance().getModule("bothost_py").callAttr("run_forever", dir.getPath(), cfg);
                    // script ended (finished or fatal error): release the process and notification
                    new Handler(Looper.getMainLooper()).post(() -> { slotFile(PyService.this, slot()).delete(); stopSelf(); });
                } catch (Throwable t) {
                    BotStore.write(new File(dir, "status.txt"), "ERROR\t0\t0\tتعذر تشغيل بايثون: " + String.valueOf(t.getMessage()).replace('\n', ' ') + "\n");
                }
            }, "py-bot");
            thread.setDaemon(true); thread.start();
        }
        return START_STICKY;
    }

    private Notification notification(String name) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) { NotificationChannel c = new NotificationChannel("pybots", "بوتات بايثون", NotificationManager.IMPORTANCE_LOW); c.setShowBadge(false); nm.createNotificationChannel(c); }
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "pybots") : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("بوت بايثون شغال").setContentText(name).setOngoing(true)
         .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), fl));
        return b.build();
    }

    @Override public void onDestroy() {
        super.onDestroy();
        android.os.Process.killProcess(android.os.Process.myPid());   // the only reliable way to stop a running Python interpreter
    }
}
