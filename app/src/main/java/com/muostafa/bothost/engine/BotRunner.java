package com.muostafa.bothost.engine;
import org.mozilla.javascript.*;
import java.io.File;
import java.net.HttpURLConnection;

public class BotRunner implements Runnable {
    static class FatalScript extends RuntimeException { FatalScript(String m) { super(m); } }
    /** Returns an Arabic explanation if the JS code has a syntax error, else null. */
    public static String checkSyntax(String code) {
        try { new ContextFactory().call(cx -> { cx.setOptimizationLevel(-1); cx.setLanguageVersion(Context.VERSION_ES6); cx.compileString(code, "main.js", 1, null); return null; }); return null; }
        catch (EvaluatorException ee) { return Lint.explainSyntax(code, ee.getMessage(), ee.lineNumber()); }
        catch (Throwable t) { return null; }
    }
    public enum Status { STOPPED, RUNNING, WAITING_RESTART, FINISHED, ERROR }
    public interface Listener { void onChange(BotRunner r); }

    public final String id; public volatile String name;
    public final LogBuffer log;
    public volatile Status status = Status.STOPPED;
    public volatile long startedAt = 0;
    public volatile int restarts = 0;
    public volatile String lastError = "";
    private final String code, cfg, prelude; private final File dir;
    private final Host.Callbacks cb; private final Listener listener;
    private volatile boolean stop = false;
    private volatile Thread thread;
    private volatile HttpURLConnection conn;

    public BotRunner(String id, String name, String code, String cfg, String prelude, File dir, Host.Callbacks cb, Listener l) {
        this.id = id; this.name = name; this.code = code; this.cfg = cfg; this.prelude = prelude; this.dir = dir; this.cb = cb; this.listener = l;
        dir.mkdirs();
        this.log = new LogBuffer(new File(dir, "log.txt"));
    }
    public boolean stopRequested() { return stop; }
    void setConn(HttpURLConnection c) { conn = c; }
    public boolean isAlive() { Thread t = thread; return t != null && t.isAlive(); }

    public synchronized void start() {
        Thread old = thread;
        if (old != null && old.isAlive() && stop) { try { old.join(10000); } catch (InterruptedException ignored) {} }
        if (isAlive()) return;
        stop = false;
        Thread t = new Thread(this, "bot-" + id);
        t.setDaemon(true);
        thread = t; status = Status.RUNNING; startedAt = System.currentTimeMillis();
        t.start();
    }
    public void stop() {
        stop = true;
        Thread t = thread; HttpURLConnection c = conn;
        if (c != null) { try { c.disconnect(); } catch (Exception ignored) {} }
        if (t != null) t.interrupt();
    }
    private void changed(Status s) { status = s; if (listener != null) listener.onChange(this); }

    @Override public void run() {
        log.add("▶ بدأ التشغيل");
        if (listener != null) listener.onChange(this);
        int attempts = 0;
        while (!stop) {
            long t0 = System.currentTimeMillis();
            startedAt = t0;
            changed(Status.RUNNING);
            try {
                execOnce();
                if (stop) break;
                log.add("■ السكريبت خلص (مفيش حلقة شغالة)");
                changed(Status.FINISHED);
                return;
            } catch (StopException e) {
                break;
            } catch (FatalScript f) {
                lastError = f.getMessage();
                log.add("✖ " + lastError);
                log.add("⛔ البوت وقف ومش هيعيد التشغيل لوحده. صلّح الكود واضغط تشغيل.");
                changed(Status.ERROR);
                return;
            } catch (Throwable t) {
                if (stop) break;
                lastError = String.valueOf(t.getMessage() != null ? t.getMessage() : t);
                log.add("✖ خطأ: " + lastError);
                if (System.currentTimeMillis() - t0 > 60_000) attempts = 0;
                attempts++; restarts++;
                long wait = Math.min(60_000, 3_000L * attempts);
                log.add("↻ إعادة تشغيل بعد " + (wait / 1000) + " ثانية");
                changed(Status.WAITING_RESTART);
                long end = System.currentTimeMillis() + wait;
                while (!stop && System.currentTimeMillis() < end) {
                    try { Thread.sleep(250); } catch (InterruptedException ie) { break; }
                }
            }
        }
        log.add("■ اتوقف");
        changed(Status.STOPPED);
    }

    private class CF extends ContextFactory {
        @Override protected Context makeContext() {
            Context c = super.makeContext();
            c.setOptimizationLevel(-1);
            c.setLanguageVersion(Context.VERSION_ES6);
            c.setInstructionObserverThreshold(20000);
            return c;
        }
        @Override protected void observeInstructionCount(Context cx, int n) { if (stop) throw new StopException(); }
    }

    private void execOnce() {
        new CF().call(new ContextAction<Object>() {
            @Override public Object run(Context cx) {
                Scriptable scope = cx.initStandardObjects();
                Host h = new Host(BotRunner.this, log, dir, cb);
                ScriptableObject.putProperty(scope, "__h", Context.javaToJS(h, scope));
                ScriptableObject.putProperty(scope, "__cfg", cfg == null || cfg.trim().isEmpty() ? "{}" : cfg);
                ScriptableObject.putProperty(scope, "__botName", name);
                cx.evaluateString(scope, prelude, "prelude.js", 1, null);
                Script sc;
                try { sc = cx.compileString(code, "main.js", 1, null); }
                catch (EvaluatorException ee) { throw new FatalScript(Lint.explainSyntax(code, ee.getMessage(), ee.lineNumber())); }
                try { sc.exec(cx, scope); }
                catch (EcmaError ee) {
                    String f = Lint.explainRuntime(ee.getName(), ee.getErrorMessage(), ee.lineNumber());
                    if (f != null) throw new FatalScript(f);
                    throw ee;
                }
                return null;
            }
        });
    }
}
