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
    public HttpResult http(String method, String url, String headers, String body, double timeoutMs, boolean followRedirects, boolean publicOnly) throws IOException {
        if (runner.stopRequested()) throw new StopException();
        if (publicOnly) NetUtil.checkPublicUrl(url);
        long t0 = System.currentTimeMillis();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        runner.setConn(c);
        try {
            c.setRequestMethod(method);
            c.setInstanceFollowRedirects(followRedirects);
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
                in.close(); r.body = o.toString("UTF-8"); r.length = o.size();
            }
            StringBuilder hs = new StringBuilder();
            for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet()) if (e.getKey() != null) hs.append(e.getKey()).append(": ").append(e.getValue().get(e.getValue().size() - 1)).append('\n');
            r.headers = hs.toString();
            r.elapsedMs = System.currentTimeMillis() - t0;
            return r;
        } catch (IOException e) {
            if (runner.stopRequested()) throw new StopException();
            throw e;
        } finally { runner.setConn(null); c.disconnect(); }
    }

    // ---- utilities for bots (all pure Java) ----
    private final Map<String, byte[]> blobs = new HashMap<>();
    private int blobSeq = 0;
    private String putBlob(byte[] b) { if (blobs.size() > 20) blobs.clear(); String id = "blob" + (++blobSeq); blobs.put(id, b); return id; }
    public String blobFromText(String text) throws IOException { return putBlob(text.getBytes("UTF-8")); }
    public String qrPng(String text) throws Exception { return putBlob(NetUtil.qrPng(text)); }
    public String resolve(String host) throws IOException { return NetUtil.resolve(host); }
    public String resolvePublic(String host) throws IOException { return NetUtil.resolvePublic(host); }
    public String sslInfo(String host, double timeoutMs) throws Exception { return NetUtil.sslInfo(host, (int) timeoutMs); }
    public String hash(String algo, String text) throws Exception { return NetUtil.hash(algo, text); }
    public String b64enc(String text, boolean urlsafe) throws IOException { return NetUtil.b64enc(text.getBytes("UTF-8"), urlsafe); }
    public String b64dec(String text, boolean urlsafe) throws Exception { return NetUtil.b64dec(text, urlsafe); }
    public double randInt(double n) { return NetUtil.RND.nextInt((int) n); }
    public String ipInfo(String v) { return NetUtil.ipInfo(v); }
    public String regexFind(String pattern, String text, double maxMs) { return NetUtil.regexFind(pattern, text, (long) maxMs); }
    public String unifiedDiff(String a, String b, String fromName, String toName) { return NetUtil.unifiedDiff(a, b, fromName, toName); }
    /** multipart/form-data upload of a blob; fields = "k\u0001v\u0002k\u0001v". Returns response body. */
    public HttpResult upload(String url, String fields, String fileField, String filename, String mime, String blobId, double timeoutMs) throws IOException {
        if (runner.stopRequested()) throw new StopException();
        byte[] data = blobs.get(blobId); if (data == null) throw new IOException("blob غير موجود");
        String bd = "----BotHost" + System.nanoTime();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        if (fields != null && !fields.isEmpty()) for (String f : fields.split("\u0002")) { int i = f.indexOf('\u0001'); if (i < 0) continue;
            o.write(("--" + bd + "\r\nContent-Disposition: form-data; name=\"" + f.substring(0, i) + "\"\r\n\r\n" + f.substring(i + 1) + "\r\n").getBytes("UTF-8")); }
        o.write(("--" + bd + "\r\nContent-Disposition: form-data; name=\"" + fileField + "\"; filename=\"" + filename + "\"\r\nContent-Type: " + mime + "\r\n\r\n").getBytes("UTF-8"));
        o.write(data); o.write(("\r\n--" + bd + "--\r\n").getBytes("UTF-8"));
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(); runner.setConn(c);
        try {
            c.setRequestMethod("POST"); c.setConnectTimeout(8000); c.setReadTimeout((int) Math.max(1000, timeoutMs)); c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + bd);
            byte[] b = o.toByteArray(); c.setFixedLengthStreamingMode(b.length); OutputStream os = c.getOutputStream(); os.write(b); os.close();
            HttpResult r = new HttpResult(); r.status = c.getResponseCode();
            InputStream in; try { in = c.getInputStream(); } catch (IOException e) { in = c.getErrorStream(); }
            if (in != null) { ByteArrayOutputStream bo = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) bo.write(buf, 0, n); in.close(); r.body = bo.toString("UTF-8"); r.length = bo.size(); }
            return r;
        } catch (IOException e) { if (runner.stopRequested()) throw new StopException(); throw e; }
        finally { runner.setConn(null); c.disconnect(); }
    }
}
