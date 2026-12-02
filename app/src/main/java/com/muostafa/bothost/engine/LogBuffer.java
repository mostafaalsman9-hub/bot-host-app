package com.muostafa.bothost.engine;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
public class LogBuffer {
    private final ArrayList<String> lines = new ArrayList<>();
    private long seq = 0; // total lines ever appended
    private final File file;
    private final SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss", Locale.US);
    public LogBuffer(File file) {
        this.file = file;
        try {
            if (file != null && file.exists()) {
                if (file.length() > 300_000) trim();
                BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"));
                String l; ArrayList<String> all = new ArrayList<>();
                while ((l = r.readLine()) != null) all.add(l);
                r.close();
                int from = Math.max(0, all.size() - 300);
                for (int i = from; i < all.size(); i++) { lines.add(all.get(i)); seq++; }
            }
        } catch (Exception ignored) {}
    }
    private void trim() throws IOException {
        byte[] b = new byte[150_000];
        RandomAccessFile f = new RandomAccessFile(file, "r");
        f.seek(f.length() - b.length); f.readFully(b); f.close();
        FileOutputStream o = new FileOutputStream(file); o.write(b); o.close();
    }
    public synchronized void add(String msg) {
        String line;
        synchronized (fmt) { line = fmt.format(new Date()) + "  " + msg; }
        for (String part : line.split("\n")) {
            lines.add(part); seq++;
            if (lines.size() > 500) lines.remove(0);
            if (file != null) {
                try { FileOutputStream o = new FileOutputStream(file, true); o.write((part + "\n").getBytes("UTF-8")); o.close(); } catch (Exception ignored) {}
            }
        }
    }
    public synchronized long seq() { return seq; }
    /** Lines with index >= since (since = a previous seq()). */
    public synchronized List<String> since(long since) {
        long first = seq - lines.size();
        int from = (int) Math.max(0, since - first);
        return new ArrayList<>(lines.subList(Math.min(from, lines.size()), lines.size()));
    }
    public synchronized void clear() { lines.clear(); if (file != null) file.delete(); }
}
