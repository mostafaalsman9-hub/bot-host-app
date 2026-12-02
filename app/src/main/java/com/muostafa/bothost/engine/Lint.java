package com.muostafa.bothost.engine;
import java.util.regex.*;
public class Lint {
    private static final Pattern PY = Pattern.compile("(?m)^\\s*(import\\s+[\\w.]+(\\s*,\\s*[\\w.]+)*\\s*$|from\\s+[\\w.]+\\s+import\\s|def\\s+\\w+\\s*\\(.*\\)\\s*(->.*)?:\\s*$|async\\s+def\\s|print\\s*\\(|if\\s+__name__\\s*==|(elif|else|except|try|finally)\\b.*:\\s*$|class\\s+\\w+(\\(.*\\))?\\s*:\\s*$)");
    public static boolean looksPython(String code) {
        if (code == null) return false;
        if (code.contains("function ") && !code.contains("def ")) return false;
        return PY.matcher(code).find();
    }
    private static String lineOf(String code, int n) {
        if (n <= 0) return ""; String[] ls = code.split("\n", -1);
        return n <= ls.length ? ls[n - 1].trim() : "";
    }
    public static String explainSyntax(String code, String msg, int line) {
        String where = line > 0 ? " (سطر " + line + (lineOf(code, line).isEmpty() ? "" : ": " + cut(lineOf(code, line)) ) + ")" : "";
        if (looksPython(code))
            return "الكود ده بايثون (فيه import/def/print) وأنت مختار نوع \"جافاسكريبت\". افتح البوت وغيّر النوع لـ \"بايثون\" من فوق وبعدين شغّله." + where;
        String l = lineOf(code, line);
        if (Pattern.compile("\\b(import|export)\\b").matcher(l).find())
            return "جافاسكريبت المضيف مفيهوش import/export (مفيش modules). الدوال الجاهزة (http, tg, store...) متاحة مباشرة من غير import." + where;
        if (Pattern.compile("\\b(async|await)\\b").matcher(l).find() || code.matches("(?s).*\\bawait\\s.*"))
            return "مفيش async/await في جافاسكريبت المضيف. الدوال هنا بتستنى النتيجة لوحدها، اكتب الكود عادي من غير await." + where;
        if (Pattern.compile("\\bclass\\s").matcher(l).find())
            return "مفيش class في جافاسكريبت المضيف (Rhino). استخدم دوال وكائنات عادية." + where;
        return "خطأ في كتابة الكود: " + msg + where;
    }
    public static String explainRuntime(String errName, String msg, int line) {
        if (!"ReferenceError".equals(errName)) return null;
        Matcher m = Pattern.compile("\"?(\\w+)\"? is not defined").matcher(msg == null ? "" : msg);
        if (!m.find()) return null;
        String n = m.group(1);
        String w = line > 0 ? " (سطر " + line + ")" : "";
        switch (n) {
            case "require": case "module": case "exports": case "process": case "Buffer": case "__dirname":
                return "\"" + n + "\" مش موجود: ده كود Node.js، والمضيف مش Node. استخدم الدوال الجاهزة (http, tg, store, log...) أو اختار نوع \"بايثون\" لو الكود بايثون." + w;
            case "window": case "document": case "fetch": case "setTimeout": case "setInterval": case "XMLHttpRequest": case "localStorage":
                return "\"" + n + "\" مش موجود (ده كود متصفح). بدائل: http.get/http.post بدل fetch، sleep/loop بدل setTimeout/setInterval، store بدل localStorage." + w;
        }
        return null;
    }
    private static String cut(String s) { return s.length() > 60 ? s.substring(0, 60) + "…" : s; }
}
