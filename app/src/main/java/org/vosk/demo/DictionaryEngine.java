package org.vosk.demo;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;

public class DictionaryEngine {
    private static final String DICT_URL = "https://raw.githubusercontent.com/dwyl/english-words/master/words_alpha.txt";
    private final Set<String> wordSet = new HashSet<>(480000);
    private final File localFile;
    private final SharedPreferences prefs;
    private volatile boolean isReady = false;

    private static final Map<String, String> TECH_PACK = new LinkedHashMap<>();
    private static final Map<String, String> AUTHOR_PACK = new LinkedHashMap<>();
    private static final Map<String, String> ENG_PACK = new LinkedHashMap<>();

    static {
        TECH_PACK.put("turmux", "Termux"); TECH_PACK.put("termux", "Termux");
        TECH_PACK.put("sinnis", "SELinux"); TECH_PACK.put("selinux", "SELinux");
        TECH_PACK.put("github", "GitHub"); TECH_PACK.put("amoled", "AMOLED");
        TECH_PACK.put("nvidia", "NVIDIA"); TECH_PACK.put("onnx", "ONNX");
        TECH_PACK.put("ios", "iOS"); TECH_PACK.put("macos", "macOS");
        TECH_PACK.put("apk", "APK"); TECH_PACK.put("adb", "ADB");
        TECH_PACK.put("gpu", "GPU"); TECH_PACK.put("vram", "VRAM");
        TECH_PACK.put("cpu", "CPU"); TECH_PACK.put("ram", "RAM");
        TECH_PACK.put("ssd", "SSD"); TECH_PACK.put("fps", "FPS");
        TECH_PACK.put("rtx", "RTX"); TECH_PACK.put("cuda", "CUDA");
        TECH_PACK.put("api", "API"); TECH_PACK.put("linux", "Linux");
        TECH_PACK.put("gradle", "Gradle"); TECH_PACK.put("kotlin", "Kotlin");
        TECH_PACK.put("android", "Android"); TECH_PACK.put("framerate", "frame rate");

        AUTHOR_PACK.put("alot", "a lot"); AUTHOR_PACK.put("definately", "definitely");
        AUTHOR_PACK.put("seperate", "separate"); AUTHOR_PACK.put("recieve", "receive");
        AUTHOR_PACK.put("occured", "occurred"); AUTHOR_PACK.put("protagonist", "protagonist");
        AUTHOR_PACK.put("antagonist", "antagonist"); AUTHOR_PACK.put("prologue", "prologue");
        AUTHOR_PACK.put("epilogue", "epilogue"); AUTHOR_PACK.put("manuscript", "manuscript");

        ENG_PACK.put("sha256", "SHA-256"); ENG_PACK.put("deg c", "°C");
        ENG_PACK.put("degree celsius", "°C"); ENG_PACK.put("microcontroller", "microcontroller");
        ENG_PACK.put("thermodynamics", "thermodynamics"); ENG_PACK.put("quantization", "quantization");
        ENG_PACK.put("cryptography", "cryptography"); ENG_PACK.put("bandwidth", "bandwidth");
        ENG_PACK.put("latency", "latency"); ENG_PACK.put("throughput", "throughput");
    }

    public DictionaryEngine(Context ctx) {
        localFile = new File(ctx.getFilesDir(), "words_alpha.txt");
        prefs = ctx.getSharedPreferences("vv_prefs", Context.MODE_PRIVATE);
    }

    public boolean isLoaded() { return isReady; }
    public boolean isPackEnabled(String key) { return prefs.getBoolean("pack_" + key, key.equals("tech")); }
    public void setPackEnabled(String key, boolean on) { prefs.edit().putBoolean("pack_" + key, on).apply(); }

    public void initAsync(Runnable onLoaded) {
        new Thread(() -> {
            try {
                if (!localFile.exists() || localFile.length() < 1000000) downloadDict();
                try (BufferedReader br = new BufferedReader(new FileReader(localFile), 32768)) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        String w = line.trim().toLowerCase();
                        if (!w.isEmpty()) wordSet.add(w);
                    }
                }
                isReady = true;
                if (onLoaded != null) onLoaded.run();
            } catch (Exception ignored) {}
        }).start();
    }

    private void downloadDict() throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(DICT_URL).openConnection();
        conn.setConnectTimeout(15000); conn.setReadTimeout(30000);
        try (InputStream is = conn.getInputStream(); FileOutputStream fos = new FileOutputStream(localFile)) {
            byte[] buf = new byte[8192]; int n;
            while ((n = is.read(buf)) > 0) fos.write(buf, 0, n);
        } finally { conn.disconnect(); }
    }

    public String cleanSentence(String sentence) {
        if (sentence == null || sentence.isEmpty()) return sentence;
        String s = sentence;
        if (isPackEnabled("tech")) s = applyPack(s, TECH_PACK);
        if (isPackEnabled("author")) s = applyPack(s, AUTHOR_PACK);
        if (isPackEnabled("eng")) s = applyPack(s, ENG_PACK);
        if (!isReady) return s;

        String[] tokens = s.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String t : tokens) {
            String punc = "";
            while (!t.isEmpty() && ",.?!;:".indexOf(t.charAt(t.length() - 1)) != -1) {
                punc = t.charAt(t.length() - 1) + punc;
                t = t.substring(0, t.length() - 1);
            }
            String low = t.toLowerCase();
            if (!isProtected(low) && t.length() >= 3 && t.matches("[a-zA-Z]+") && !wordSet.contains(low)) {
                String fix = findCloseWord(low);
                if (fix != null) t = Character.isUpperCase(t.charAt(0)) ? Character.toUpperCase(fix.charAt(0)) + fix.substring(1) : fix;
            }
            if (sb.length() > 0) sb.append(" ");
            sb.append(t).append(punc);
        }
        return sb.toString();
    }

    private String applyPack(String s, Map<String, String> pack) {
        for (Map.Entry<String, String> e : pack.entrySet()) {
            s = s.replaceAll("(?i)\\b" + Pattern.quote(e.getKey()) + "\\b", Matcher.quoteReplacement(e.getValue()));
        }
        return s;
    }

    private boolean isProtected(String low) {
        return (isPackEnabled("tech") && TECH_PACK.containsKey(low))
            || (isPackEnabled("author") && AUTHOR_PACK.containsKey(low))
            || (isPackEnabled("eng") && ENG_PACK.containsKey(low));
    }

    private String findCloseWord(String w) {
        for (int i = 0; i < w.length(); i++) {
            String del = w.substring(0, i) + w.substring(i + 1);
            if (wordSet.contains(del)) return del;
            for (char c : new char[]{'a','e','i','o','u','y','t','r','n','s'}) {
                String rep = w.substring(0, i) + c + w.substring(i + 1);
                if (wordSet.contains(rep)) return rep;
            }
        }
        return null;
    }
}
