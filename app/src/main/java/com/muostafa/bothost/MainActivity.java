package com.muostafa.bothost;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.KeyEvent;
import android.webkit.*;
import android.widget.Toast;
import com.muostafa.bothost.engine.*;
import org.json.*;
import java.util.*;

public class MainActivity extends Activity {
    WebView web;
    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 33) { try { requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1); } catch (Exception ignored) {} }
        web = new WebView(this);
        WebSettings s = web.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setAllowFileAccess(true);
        web.setWebViewClient(new WebViewClient()); web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "Android");
        setContentView(web);
        web.loadUrl("file:///android_asset/ui/index.html");
        if (BotManager.get(this).anyEnabled()) BotService.ensure(this);
    }
    @Override public boolean onKeyDown(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_BACK) { web.evaluateJavascript("window.onBack && window.onBack()", v -> { if (!"true".equals(v)) moveTaskToBack(true); }); return true; }
        return super.onKeyDown(k, e);
    }

    class Bridge {
        BotManager m() { return BotManager.get(MainActivity.this); }
        @JavascriptInterface public String state() {
            try {
                JSONObject o = new JSONObject(); JSONArray arr = new JSONArray();
                for (String id : m().store.ids()) {
                    BotStore.Bot b = m().store.load(id); BotRunner r = m().runner(id);
                    JSONObject j = new JSONObject(); j.put("id", id); j.put("name", b.name); j.put("type", b.type);
                    if ("py".equals(b.type)) {
                        BotManager.PyInfo p = m().pyInfo(id); b = m().store.load(id);
                        j.put("status", p.state); j.put("alive", p.alive && (p.state.equals("RUNNING") || p.state.equals("WAITING_RESTART")));
                        j.put("startedAt", p.startedAt); j.put("restarts", p.restarts); j.put("lastError", p.error);
                    } else {
                        j.put("status", r == null ? "STOPPED" : r.status.name()); j.put("alive", r != null && r.isAlive());
                        j.put("startedAt", r == null ? 0 : r.startedAt); j.put("restarts", r == null ? 0 : r.restarts); j.put("lastError", r == null ? "" : r.lastError);
                    }
                    j.put("enabled", b.enabled);
                    arr.put(j);
                }
                o.put("bots", arr); o.put("service", BotService.isRunning()); o.put("running", m().runningCount());
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                o.put("batteryOk", Build.VERSION.SDK_INT < 23 || pm.isIgnoringBatteryOptimizations(getPackageName()));
                o.put("maker", Build.MANUFACTURER.toLowerCase()); o.put("now", System.currentTimeMillis());
                return o.toString();
            } catch (Exception e) { return "{\"bots\":[],\"error\":\"" + e + "\"}"; }
        }
        @JavascriptInterface public String getBot(String id) {
            try { BotStore.Bot b = m().store.load(id); if (b == null) return "null"; JSONObject j = new JSONObject(); j.put("id", id); j.put("name", b.name); j.put("type", b.type); j.put("config", b.config); j.put("code", b.code); return j.toString(); } catch (Exception e) { return "null"; }
        }
        @JavascriptInterface public String check(String code, String type) {
            if ("py".equals(type)) return "";
            String r = BotRunner.checkSyntax(code); return r == null ? "" : r;
        }
        @JavascriptInterface public String saveBot(String id, String name, String config, String code, String type) {
            if (id == null || id.isEmpty()) id = m().store.newId();
            if (name == null || name.trim().isEmpty()) name = "بوت جديد";
            if ("py".equals(type)) { m().stopBot(id); } // python bots restart from scratch
            m().store.save(id, name.trim(), config == null ? "{}" : config, code == null ? "" : code, "py".equals(type) ? "py" : "js");
            BotRunner r = m().runner(id); if (r != null) r.name = name.trim();
            return id;
        }
        @JavascriptInterface public void deleteBot(String id) { m().deleteBot(id); }
        @JavascriptInterface public void start(String id) { m().startBot(id); }
        @JavascriptInterface public void stop(String id) { m().stopBot(id); }
        @JavascriptInterface public void restart(String id) { m().restartBot(id); }
        @JavascriptInterface public void startAll() { for (String id : m().store.ids()) m().startBot(id); }
        @JavascriptInterface public void stopAll() { m().stopAll(); }
        @JavascriptInterface public String logs(String id, double since) {
            try {
                JSONObject o = new JSONObject(); JSONArray a = new JSONArray();
                BotStore.Bot bt = m().store.load(id);
                if (bt != null && "py".equals(bt.type)) {   // python bots write log.txt; seq = byte offset
                    java.io.File f = new java.io.File(m().store.dir(id), "log.txt"); long len = f.length(); long from = (long) since;
                    if (from > len || from < 0) from = 0; if (from == 0 && len > 20000) from = len - 20000;
                    java.io.RandomAccessFile raf = new java.io.RandomAccessFile(f, "r"); byte[] buf = new byte[(int) Math.min(100000, len - from)]; raf.seek(from); raf.readFully(buf); raf.close();
                    String txt = new String(buf, "UTF-8"); if (!txt.isEmpty()) for (String l : txt.split("\n")) a.put(l);
                    o.put("lines", a); o.put("seq", from + buf.length); return o.toString();
                }
                BotRunner r = m().runner(id);
                LogBuffer lb = r != null ? r.log : new LogBuffer(new java.io.File(m().store.dir(id), "log.txt"));
                long seq = lb.seq(); long from = (long) since; if (from > seq || from < 0) from = 0;
                for (String l : lb.since(from)) a.put(l);
                o.put("lines", a); o.put("seq", seq); return o.toString();
            } catch (Exception e) { return "{\"lines\":[],\"seq\":0}"; }
        }
        @JavascriptInterface public void clearLogs(String id) { BotRunner r = m().runner(id); if (r != null) r.log.clear(); else new java.io.File(m().store.dir(id), "log.txt").delete(); }
        @JavascriptInterface public void batteryExemption() {
            runOnUiThread(() -> { try {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())); startActivity(i);
            } catch (Exception e) { try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); } catch (Exception ignored) {} } });
        }
        @JavascriptInterface public void appSettings() {
            runOnUiThread(() -> { try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) {} });
        }
        @JavascriptInterface public void share(String text) {
            runOnUiThread(() -> { Intent i = new Intent(Intent.ACTION_SEND); i.setType("text/plain"); i.putExtra(Intent.EXTRA_TEXT, text); startActivity(Intent.createChooser(i, "مشاركة")); });
        }
        @JavascriptInterface public void copy(String text) {
            runOnUiThread(() -> { ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("bot", text)); Toast.makeText(MainActivity.this, "تم النسخ", Toast.LENGTH_SHORT).show(); });
        }
        @JavascriptInterface public void toast(String t) { runOnUiThread(() -> Toast.makeText(MainActivity.this, t, Toast.LENGTH_SHORT).show()); }
        private void withPython(String fn, Object... args) {
            new Thread(() -> {
                try {
                    if (!com.chaquo.python.Python.isStarted()) com.chaquo.python.Python.start(new com.chaquo.python.android.AndroidPlatform(MainActivity.this));
                    com.chaquo.python.Python.getInstance().getModule("bothost_pip").callAttr(fn, args);
                } catch (Throwable t) { BotStore.write(new java.io.File(getFilesDir(), "pip.log"), "✖ تعذر تشغيل بايثون: " + t + "\n"); }
            }, "pip-job").start();
        }
        @JavascriptInterface public void pipInstall(String names) {
            java.io.File libs = new java.io.File(getFilesDir(), "pylibs"); libs.mkdirs();
            BotStore.write(new java.io.File(getFilesDir(), "pip.log"), "بدأ التثبيت...\n");
            withPython("install", names, libs.getPath(), new java.io.File(getFilesDir(), "pip.log").getPath());
            new Thread(() -> { try { Thread.sleep(500); } catch (Exception ignored) {} }).start();
        }
        @JavascriptInterface public String pipLog() { return BotStore.read(new java.io.File(getFilesDir(), "pip.log"), ""); }
        @JavascriptInterface public void libsRefresh() {
            java.io.File libs = new java.io.File(getFilesDir(), "pylibs"); libs.mkdirs();
            withPython("list_libs", libs.getPath(), new java.io.File(getFilesDir(), "libs.txt").getPath());
        }
        @JavascriptInterface public String libsText() { return BotStore.read(new java.io.File(getFilesDir(), "libs.txt"), ""); }
        @JavascriptInterface public void moveBack() { runOnUiThread(() -> moveTaskToBack(true)); }
    }
}
