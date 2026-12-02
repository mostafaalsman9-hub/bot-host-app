package com.muostafa.bothost.engine;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import javax.net.ssl.*;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

public class NetUtil {
    public static final SecureRandom RND = new SecureRandom();

    // ---------- IP classification (mirrors Python's ipaddress is_global/is_private closely) ----------
    private static boolean in4(byte[] a, int b0, int b1, int mask) { // a in network b0.b1.0.0/mask (mask<=16)
        int ip = ((a[0] & 255) << 24) | ((a[1] & 255) << 16) | ((a[2] & 255) << 8) | (a[3] & 255);
        int net = (b0 << 24) | (b1 << 16); int m = mask == 0 ? 0 : (-1 << (32 - mask));
        return (ip & m) == (net & m);
    }
    private static boolean in4full(byte[] a, int b0, int b1, int b2, int b3, int mask) {
        int ip = ((a[0] & 255) << 24) | ((a[1] & 255) << 16) | ((a[2] & 255) << 8) | (a[3] & 255);
        int net = (b0 << 24) | (b1 << 16) | (b2 << 8) | b3; int m = mask == 0 ? 0 : (-1 << (32 - mask));
        return (ip & m) == (net & m);
    }
    private static boolean v4NotGlobal(byte[] a) {
        return in4full(a,0,0,0,0,8) || in4full(a,10,0,0,0,8) || in4full(a,100,64,0,0,10) || in4full(a,127,0,0,0,8) || in4full(a,169,254,0,0,16)
            || in4full(a,172,16,0,0,12) || in4full(a,192,0,0,0,24) || in4full(a,192,0,2,0,24) || in4full(a,192,88,99,0,24) || in4full(a,192,168,0,0,16)
            || in4full(a,198,18,0,0,15) || in4full(a,198,51,100,0,24) || in4full(a,203,0,113,0,24) || in4full(a,240,0,0,0,4);
    }
    private static boolean v4Private(byte[] a) {
        return in4full(a,0,0,0,0,8) || in4full(a,10,0,0,0,8) || in4full(a,127,0,0,0,8) || in4full(a,169,254,0,0,16) || in4full(a,172,16,0,0,12)
            || in4full(a,192,0,0,0,24) || in4full(a,192,0,2,0,24) || in4full(a,192,168,0,0,16) || in4full(a,198,18,0,0,15) || in4full(a,198,51,100,0,24)
            || in4full(a,203,0,113,0,24) || in4full(a,240,0,0,0,4) || in4full(a,255,255,255,255,32);
    }
    private static byte[] mapped(byte[] a) { // IPv4-mapped IPv6 -> 4 bytes, else null
        if (a.length != 16) return null; for (int i = 0; i < 10; i++) if (a[i] != 0) return null;
        if ((a[10] & 255) != 255 || (a[11] & 255) != 255) return null; return Arrays.copyOfRange(a, 12, 16);
    }
    public static boolean isGlobal(InetAddress ip) {
        byte[] a = ip.getAddress();
        if (a.length == 4) return !v4NotGlobal(a);
        byte[] m = mapped(a); if (m != null) return !v4NotGlobal(m);
        if (ip.isLoopbackAddress() || ip.isAnyLocalAddress() || ip.isLinkLocalAddress() || ip.isSiteLocalAddress() || ip.isMulticastAddress()) return false;
        int b0 = a[0] & 255, b1 = a[1] & 255;
        if ((b0 & 0xfe) == 0xfc) return false;            // fc00::/7 unique local
        if (b0 == 0x20 && b1 == 0x01 && a[2] == 0x0d && (a[3] & 255) == 0xb8) return false; // 2001:db8::/32
        if (b0 == 0x20 && b1 == 0x01 && a[2] == 0 && a[3] == 0) return false; // 2001::/32 teredo
        if (b0 == 0x01 && b1 == 0 ) return false;         // 100::/64 discard
        if (b0 == 0x20 && b1 == 0x02) return false;       // 2002::/16 6to4
        if (b0 == 0x64 && b1 == 0xff) return false;       // 64:ff9b::/96 NAT64
        // global unicast is 2000::/3
        return (b0 & 0xe0) == 0x20 || (b0 & 0xe0) == 0x30 && false;
    }
    public static String resolve(String host) throws IOException {
        host = cleanHost(host);
        InetAddress[] all = InetAddress.getAllByName(host);
        TreeSet<String> s = new TreeSet<>(); for (InetAddress a : all) s.add(a.getHostAddress().replaceAll("%.*$", ""));
        StringBuilder b = new StringBuilder(); for (String x : s) b.append(x).append('\n'); return b.toString();
    }
    public static String resolvePublic(String host) throws IOException { return resolve(host); }
    static String cleanHost(String host) throws IOException {
        host = host == null ? "" : host.trim();
        if (host.isEmpty()) throw new IOException("الدومين غير صحيح.");
        return host;
    }
    private static final String[] BAD = {"تعذر العثور على عنوان الموقع."};
    public static void checkPublicUrl(String url) throws IOException {
        URL u; try { u = new URL(url); } catch (MalformedURLException e) { throw new IOException("الرابط غير صحيح."); }
        String proto = u.getProtocol();
        if (!proto.equals("http") && !proto.equals("https")) throw new IOException("يسمح فقط بروابط HTTP و HTTPS.");
        if (u.getHost() == null || u.getHost().isEmpty()) throw new IOException("الرابط غير صحيح.");
        if (u.getUserInfo() != null) throw new IOException("الروابط التي تحتوي على بيانات تسجيل دخول غير مسموحة.");
        InetAddress[] all;
        try { all = InetAddress.getAllByName(u.getHost().replaceAll("^\\[|\\]$", "")); } catch (UnknownHostException e) { throw new IOException(BAD[0]); }
        for (InetAddress a : all) if (!isGlobal(a)) throw new IOException("هذا العنوان محلي أو غير عام وغير مسموح بفحصه.");
    }
    public static String sslInfo(String host, int timeoutMs) throws Exception {
        host = cleanHost(host);
        InetAddress[] all;
        try { all = InetAddress.getAllByName(host); } catch (UnknownHostException e) { throw new IOException(BAD[0]); }
        for (InetAddress a : all) if (!isGlobal(a)) throw new IOException("العنوان غير عام.");
        Socket plain = new Socket(); plain.connect(new InetSocketAddress(all[0], 443), timeoutMs); plain.setSoTimeout(timeoutMs);
        SSLSocket ss = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(plain, host, 443, true);
        try {
            ss.startHandshake();
            SSLSession ses = ss.getSession();
            X509Certificate c = (X509Certificate) ses.getPeerCertificates()[0];
            if (!hostMatches(host, c)) throw new IOException("الشهادة لا تطابق الدومين.");
            return ses.getProtocol() + "\n" + c.getIssuerX500Principal().getName() + "\n" + c.getNotBefore() + "\n" + c.getNotAfter() + "\n" + c.getSubjectX500Principal().getName();
        } finally { try { ss.close(); } catch (Exception ignored) {} }
    }
    static boolean hostMatches(String host, X509Certificate c) {
        host = host.toLowerCase(Locale.ROOT); boolean sawDns = false;
        try {
            Collection<List<?>> sans = c.getSubjectAlternativeNames();
            if (sans != null) for (List<?> e : sans) if (((Integer) e.get(0)) == 2) { sawDns = true; if (nameMatch(host, ((String) e.get(1)).toLowerCase(Locale.ROOT))) return true; }
        } catch (Exception ignored) {}
        if (sawDns) return false;
        String dn = c.getSubjectX500Principal().getName(); java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)CN=([^,]+)").matcher(dn);
        return m.find() && nameMatch(host, m.group(1).toLowerCase(Locale.ROOT));
    }
    private static boolean nameMatch(String host, String pat) {
        if (pat.startsWith("*.")) { int i = host.indexOf('.'); return i > 0 && host.substring(i + 1).equals(pat.substring(2)); }
        return host.equals(pat);
    }
    public static String hash(String algo, String text) throws Exception {
        MessageDigest md = MessageDigest.getInstance(algo); byte[] d = md.digest(text.getBytes("UTF-8"));
        StringBuilder b = new StringBuilder(); for (byte x : d) b.append(String.format("%02x", x & 255)); return b.toString();
    }
    // ---------- base64 ----------
    private static final String STD = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    private static final String URL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    public static String b64enc(byte[] d, boolean urlsafe) {
        String al = urlsafe ? URL : STD; StringBuilder b = new StringBuilder();
        for (int i = 0; i < d.length; i += 3) {
            int n = (d[i] & 255) << 16 | (i + 1 < d.length ? (d[i + 1] & 255) << 8 : 0) | (i + 2 < d.length ? d[i + 2] & 255 : 0);
            b.append(al.charAt(n >> 18 & 63)).append(al.charAt(n >> 12 & 63));
            b.append(i + 1 < d.length ? al.charAt(n >> 6 & 63) : '=').append(i + 2 < d.length ? al.charAt(n & 63) : '=');
        }
        return b.toString();
    }
    public static String b64dec(String s, boolean urlsafe) throws Exception {
        String al = urlsafe ? URL : STD; s = s.trim();
        if (s.length() % 4 != 0) throw new IOException("طول Base64 غير صحيح (لازم يكون من مضاعفات 4 مع علامات =).");
        ByteArrayOutputStream o = new ByteArrayOutputStream(); int pad = 0;
        for (int i = 0; i < s.length(); i += 4) {
            int n = 0;
            for (int j = 0; j < 4; j++) { char c = s.charAt(i + j); int v;
                if (c == '=') { if (i + 4 != s.length() || j < 2) throw new IOException("علامات = في مكان غلط."); v = 0; pad++; }
                else { if (pad > 0) throw new IOException("Base64 غير صحيح."); v = al.indexOf(c); if (v < 0) throw new IOException("حرف غير مسموح في Base64."); }
                n = n << 6 | v; }
            o.write(n >> 16 & 255); if (pad < 2) o.write(n >> 8 & 255); if (pad < 1) o.write(n & 255);
        }
        CharsetDecoder dec = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);
        try { return dec.decode(ByteBuffer.wrap(o.toByteArray())).toString(); } catch (CharacterCodingException e) { throw new IOException("النتيجة مش نص UTF-8 (بيانات ثنائية)."); }
    }
    // ---------- ip info ----------
    public static String ipInfo(String v) {
        v = v.trim();
        boolean v4 = v.matches("\\d{1,3}(\\.\\d{1,3}){3}"), v6 = v.contains(":") && v.matches("[0-9a-fA-F:.]+");
        if (!v4 && !v6) return null;
        try {
            if (v4) for (String p : v.split("\\.")) if (Integer.parseInt(p) > 255 || (p.length() > 1 && p.startsWith("0"))) return null;
            InetAddress ip = InetAddress.getByName(v); byte[] a = ip.getAddress();
            boolean priv; if (a.length == 4) priv = v4Private(a); else { byte[] m = mapped(a); priv = m != null ? v4Private(m) : (ip.isLoopbackAddress() || ip.isAnyLocalAddress() || ip.isLinkLocalAddress() || (a[0] & 0xfe) == 0xfc || ((a[0] & 255) == 0x20 && a[1] == 1 && a[2] == 0x0d && (a[3] & 255) == 0xb8)); }
            return ip.getHostAddress() + "\n" + (a.length == 4 ? 4 : 6) + "\n" + isGlobal(ip) + "\n" + priv + "\n" + ip.isLoopbackAddress() + "\n" + ip.isMulticastAddress();
        } catch (Exception e) { return null; }
    }
    // ---------- regex with timeout ----------
    static class TimedSeq implements CharSequence {
        final CharSequence s; final long deadline;
        TimedSeq(CharSequence s, long deadline) { this.s = s; this.deadline = deadline; }
        public int length() { return s.length(); }
        public char charAt(int i) { if (System.currentTimeMillis() > deadline) throw new RuntimeException("TIMEOUT"); return s.charAt(i); }
        public CharSequence subSequence(int a, int b) { return new TimedSeq(s.subSequence(a, b), deadline); }
        public String toString() { return s.toString(); }
    }
    /** returns "total\u0002match\u0001start\u0001end\u0002..." (max 100) or "ERR:msg" */
    public static String regexFind(String pattern, String text, long maxMs) {
        try {
            Pattern p = Pattern.compile(pattern);
            Matcher m = p.matcher(new TimedSeq(text, System.currentTimeMillis() + maxMs));
            StringBuilder b = new StringBuilder(); int n = 0;
            while (m.find()) { n++; if (n <= 100) b.append('\u0002').append(m.group()).append('\u0001').append(m.start()).append('\u0001').append(m.end()); if (m.end() == m.start() && m.end() >= text.length()) break; if (n > 100000) break; }
            return n + b.toString();
        } catch (PatternSyntaxException e) { return "ERR:نمط Regex غير صحيح: " + e.getDescription();
        } catch (RuntimeException e) { return "ERR:" + ("TIMEOUT".equals(e.getMessage()) ? "الـ Regex أخد وقت طويل جدا (ممكن يكون معقد زيادة)." : e.toString()); }
    }
    // ---------- unified diff ----------
    public static String unifiedDiff(String a, String b, String fromName, String toName) {
        String[] A = a.split("\r?\n", -1), B = b.split("\r?\n", -1);
        if (a.isEmpty()) A = new String[0]; if (b.isEmpty()) B = new String[0];
        if (A.length > 2000 || B.length > 2000) return "ERR:النصوص طويلة زيادة للمقارنة (أكثر من 2000 سطر).";
        int n = A.length, m = B.length; int[][] L = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) for (int j = m - 1; j >= 0; j--) L[i][j] = A[i].equals(B[j]) ? L[i + 1][j + 1] + 1 : Math.max(L[i + 1][j], L[i][j + 1]);
        ArrayList<String> ops = new ArrayList<>(); ArrayList<int[]> pos = new ArrayList<>(); int i = 0, j = 0;
        while (i < n || j < m) {
            if (i < n && j < m && A[i].equals(B[j])) { ops.add(" " + A[i]); pos.add(new int[]{i, j}); i++; j++; }
            else if (i < n && (j >= m || L[i + 1][j] >= L[i][j + 1])) { ops.add("-" + A[i]); pos.add(new int[]{i, j}); i++; }
            else { ops.add("+" + B[j]); pos.add(new int[]{i, j}); j++; }
        }
        boolean any = false; for (String o : ops) if (o.charAt(0) != ' ') { any = true; break; }
        if (!any) return "";
        StringBuilder out = new StringBuilder("--- " + fromName + "\n+++ " + toName);
        int k = 0, N = ops.size(), ctx = 3;
        while (k < N) {
            while (k < N && ops.get(k).charAt(0) == ' ') k++;
            if (k >= N) break;
            int start = Math.max(0, k - ctx), end = k;
            while (true) {
                int e = end; while (e < N && ops.get(e).charAt(0) != ' ') e++;
                int ce = e; while (ce < N && ops.get(ce).charAt(0) == ' ' && ce - e < 2 * ctx + 1) ce++;
                // does another change follow within gap?
                int nx = e; while (nx < N && ops.get(nx).charAt(0) == ' ') nx++;
                if (nx < N && nx - e <= 2 * ctx) { end = nx; continue; }
                end = Math.min(N, e + ctx); break;
            }
            int aS = pos.get(start)[0], bS = pos.get(start)[1], aL = 0, bL = 0; StringBuilder h = new StringBuilder();
            for (int x = start; x < end; x++) { char c = ops.get(x).charAt(0); if (c != '+') aL++; if (c != '-') bL++; h.append('\n').append(ops.get(x)); }
            out.append("\n@@ -").append(rng(aS, aL)).append(" +").append(rng(bS, bL)).append(" @@").append(h);
            k = end;
        }
        return out.toString();
    }
    private static String rng(int start, int len) { int b = start + 1; if (len == 1) return "" + b; if (len == 0) b--; return b + "," + len; }
    // ---------- QR PNG ----------
    public static byte[] qrPng(String text) throws Exception {
        Map<EncodeHintType, Object> hints = new HashMap<>(); hints.put(EncodeHintType.CHARACTER_SET, "UTF-8"); hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M); hints.put(EncodeHintType.MARGIN, 0);
        BitMatrix bm = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints);
        int mod = bm.getWidth(), scale = Math.max(4, 480 / (mod + 8)), q = 4, size = (mod + 2 * q) * scale;
        byte[] raw = new byte[(size + 1) * size];
        for (int y = 0; y < size; y++) {
            raw[y * (size + 1)] = 0;
            for (int x = 0; x < size; x++) { int mx = x / scale - q, my = y / scale - q; boolean dark = mx >= 0 && my >= 0 && mx < mod && my < mod && bm.get(mx, my); raw[y * (size + 1) + 1 + x] = (byte) (dark ? 0 : 255); }
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream(); o.write(new byte[]{(byte) 137, 80, 78, 71, 13, 10, 26, 10});
        ByteArrayOutputStream ih = new ByteArrayOutputStream(); DataOutputStream d = new DataOutputStream(ih); d.writeInt(size); d.writeInt(size); d.writeByte(8); d.writeByte(0); d.writeByte(0); d.writeByte(0); d.writeByte(0);
        chunk(o, "IHDR", ih.toByteArray());
        Deflater df = new Deflater(9); df.setInput(raw); df.finish(); ByteArrayOutputStream z = new ByteArrayOutputStream(); byte[] buf = new byte[8192];
        while (!df.finished()) { int c = df.deflate(buf); z.write(buf, 0, c); }
        chunk(o, "IDAT", z.toByteArray()); chunk(o, "IEND", new byte[0]); return o.toByteArray();
    }
    private static void chunk(OutputStream o, String type, byte[] data) throws IOException {
        DataOutputStream d = new DataOutputStream(o); d.writeInt(data.length); byte[] t = type.getBytes("US-ASCII"); d.write(t); d.write(data);
        CRC32 c = new CRC32(); c.update(t); c.update(data); d.writeInt((int) c.getValue());
    }
}
