package com.muostafa.bothost.engine;
import java.io.*;
import java.net.*;
import java.util.*;
/** Object exposed to bot scripts as __h. Public methods are callable from JS. */
public class Host {
    public interface Callbacks { void notify(String botName, String title, String text); }
    private final BotRunner runner; private final LogBuffer log; private final File storeFile; private final Callbacks cb;
    private final Map<String, String> kv = new HashMap<>();
    public Host(BotRunner runner, LogBuffer log, File dir, Callbacks cb) {
        this.runner = runner; this.log = log; this.cb = cb; this.storeFile = new File(dir, "store.tsv");
        String s = BotStore.read(storeFile, "");
        for (String line : s.split("\n")) { int i = line.indexOf('\t'); if (i > 0) kv.put(unesc(line.substring(0, i)), unesc(line.substring(i + 1))); }
    }
    private static String esc(String s) { return s.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t"); }
    private static String unesc(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) { char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) { char n = s.charAt(++i); b.append(n == 'n' ? '\n' : n == 't' ? '\t' : n); } else b.append(c); }
        return b.toString();
    }
    public void log(String msg) { log.add(msg); }
    public void notify(String title, String text) { if (cb != null) cb.notify(runner.name, title, text); }
    public void sleep(double ms) {
        long end = System.currentTimeMillis() + (long) ms;
        while (true) {
            if (runner.stopRequested()) throw new StopException();
            long left = end - System.currentTimeMillis();
            if (left <= 0) return;
            try { Thread.sleep(Math.min(left, 500)); } catch (InterruptedException e) { throw new StopException(); }
        }
    }
    public synchronized String kvGet(String k) { return kv.get(k); }
    public synchronized void kvSet(String k, String v) { if (v == null) kv.remove(k); else kv.put(k, v); flush(); }
    public synchronized String kvKeys() { StringBuilder b = new StringBuilder(); for (String k : kv.keySet()) b.append(k).append('\n'); return b.toString(); }
    private void flush() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : kv.entrySet()) b.append(esc(e.getKey())).append('\t').append(esc(e.getValue())).append('\n');
        BotStore.write(storeFile, b.toString());
    }
    public HttpResult http(String method, String url, String headers, String body, double timeoutMs) throws IOException {
        if (runner.stopRequested()) throw new StopException();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        runner.setConn(c);
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(8000);
            c.setReadTimeout((int) Math.max(1000, timeoutMs));
            c.setRequestProperty("User-Agent", "BotHost/1.0");
            if (headers != null) for (String h : headers.split("\n")) { int i = h.indexOf(':'); if (i > 0) c.setRequestProperty(h.substring(0, i).trim(), h.substring(i + 1).trim()); }
            if (body != null) { c.setDoOutput(true); byte[] b = body.getBytes("UTF-8"); c.setFixedLengthStreamingMode(b.length); OutputStream o = c.getOutputStream(); o.write(b); o.close(); }
            HttpResult r = new HttpResult();
            r.status = c.getResponseCode();
            InputStream in; try { in = c.getInputStream(); } catch (IOException e) { in = c.getErrorStream(); }
            if (in != null) {
                ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) { o.write(buf, 0, n); if (o.size() > 5_000_000) break; }
                in.close(); r.body = o.toString("UTF-8");
            }
            StringBuilder hs = new StringBuilder();
            for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet()) if (e.getKey() != null) hs.append(e.getKey()).append(": ").append(e.getValue().get(e.getValue().size() - 1)).append('\n');
            r.headers = hs.toString();
            return r;
        } catch (IOException e) {
            if (runner.stopRequested()) throw new StopException();
            throw e;
        } finally { runner.setConn(null); c.disconnect(); }
    }
}
