package com.muostafa.bothost.engine;
import java.io.*;
import java.util.*;
/** File-based storage: root/<id>/{name.txt, config.json, main.js, enabled, store.json, log.txt} */
public class BotStore {
    public final File root;
    public BotStore(File root) { this.root = root; root.mkdirs(); }
    public static class Bot { public String id, name, config, code; public boolean enabled; }
    public List<String> ids() {
        ArrayList<String> r = new ArrayList<>();
        File[] fs = root.listFiles();
        if (fs != null) { Arrays.sort(fs); for (File f : fs) if (f.isDirectory() && new File(f, "main.js").exists()) r.add(f.getName()); }
        return r;
    }
    public File dir(String id) { return new File(root, id); }
    public Bot load(String id) {
        File d = dir(id);
        if (!new File(d, "main.js").exists()) return null;
        Bot b = new Bot(); b.id = id;
        b.name = read(new File(d, "name.txt"), id);
        b.config = read(new File(d, "config.json"), "{}");
        b.code = read(new File(d, "main.js"), "");
        b.enabled = new File(d, "enabled").exists();
        return b;
    }
    public String newId() { return "bot" + Long.toString(System.currentTimeMillis(), 36) + Integer.toString(new Random().nextInt(1296), 36); }
    public void save(String id, String name, String config, String code) {
        File d = dir(id); d.mkdirs();
        write(new File(d, "name.txt"), name); write(new File(d, "config.json"), config); write(new File(d, "main.js"), code);
    }
    public void setEnabled(String id, boolean on) {
        File f = new File(dir(id), "enabled");
        try { if (on) { dir(id).mkdirs(); f.createNewFile(); } else f.delete(); } catch (IOException ignored) {}
    }
    public void delete(String id) { deleteRec(dir(id)); }
    private static void deleteRec(File f) { File[] c = f.listFiles(); if (c != null) for (File x : c) deleteRec(x); f.delete(); }
    public static String read(File f, String def) {
        try {
            if (!f.exists()) return def;
            ByteArrayOutputStream o = new ByteArrayOutputStream(); InputStream in = new FileInputStream(f);
            byte[] b = new byte[8192]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n); in.close();
            return o.toString("UTF-8");
        } catch (Exception e) { return def; }
    }
    public static void write(File f, String s) {
        try {
            File tmp = new File(f.getPath() + ".tmp");
            FileOutputStream o = new FileOutputStream(tmp); o.write(s.getBytes("UTF-8")); o.getFD().sync(); o.close();
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f); }
        } catch (Exception ignored) {}
    }
}
