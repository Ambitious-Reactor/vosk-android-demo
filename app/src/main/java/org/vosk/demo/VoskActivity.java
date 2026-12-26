package org.vosk.demo;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.animation.*;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import ai.moonshine.voice.MicTranscriber;
import org.json.*;
import org.vosk.*;
import org.vosk.android.*;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;

public class VoskActivity extends Activity {
    private static final String REPO_API = "https://api.github.com/repos/Ambitious-Reactor/X-Talk/releases/latest";
    private static final int PERM_REQ = 1, OVERLAY_REQ = 2, EXPORT_REQ = 3;

    public interface EngineListener { void onStateChanged(boolean isListening); void onPartialText(String liveText); }
    private static VoskActivity instance;
    private static EngineListener engineListener;
    public static boolean isRecording() { return instance != null && instance.isListening; }
    public static void setEngineListener(EngineListener l) {
        engineListener = l;
        if (engineListener != null && instance != null) engineListener.onStateChanged(instance.isListening);
    }
    public static void triggerGlobalToggle(Context ctx) {
        if (instance != null) instance.runOnUiThread(() -> instance.toggleListening());
        else Toast.makeText(ctx, "Open HexTalk first", Toast.LENGTH_SHORT).show();
    }

    private static final String[] LANG_NAMES = {
        "⚡ Ultimate Power-Creep (Parakeet FP32 • ~2.4 GB / 5GB RAM)",
        "👑 Legendary Tier (Parakeet INT8 • ~661 MB / 2GB RAM)",
        "English (Moonshine • High Accuracy ~245 MB)",
        "Hindi / हिन्दी (Vosk • ~42 MB)", "Spanish / Español (Vosk • ~39 MB)",
        "French / Français (Vosk • ~41 MB)", "German / Deutsch (Vosk • ~45 MB)", "Japanese / 日本語 (Vosk • ~48 MB)"
    };
    private static final String[] LANG_CODES = {"ultimate", "legendary", "en", "hi", "es", "fr", "de", "ja"};
    private static final String[] VOSK_URLS = {
        "", "", "", "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip",
        "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip",
        "https://alphacephei.com/vosk/models/vosk-model-small-fr-0.22.zip",
        "https://alphacephei.com/vosk/models/vosk-model-small-de-0.15.zip",
        "https://alphacephei.com/vosk/models/vosk-model-small-ja-0.22.zip"
    };

    private MicTranscriber moonshineMic;
    private Model voskModel;
    private SpeechService voskService;
    private Object studioEngineObj;
    private TextView resultView, decodeBanner;
    private Button micButton, saveClearBtn, historyBtn, menuBtn, langBtn, macroBtn, shareBtn, floatBtn;
    private ProgressBar loaderBar;
    private volatile boolean isListening = false, isModelLoading = false, isDecoding = false;
    private String activeLang = "", appVersion = "v?";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final StringBuilder committedText = new StringBuilder();
    private File draftFile, logsFile, macrosFile, voskRootDir;
    private SharedPreferences prefs;
    private JSONArray logsArray = new JSONArray();
    private JSONObject macrosObj = new JSONObject();
    private DictionaryEngine dictEngine;
    private ValueAnimator neonAnim;
    private final float[] neonAngle = {0f};
    private final List<View> neonViews = new ArrayList<>();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        instance = this;
        try { appVersion = "v" + getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) {}
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (getActionBar() != null) getActionBar().hide();
        setContentView(R.layout.main);
        prefs = getSharedPreferences("vv_prefs", MODE_PRIVATE);
        draftFile = new File(getFilesDir(), "voicevault_draft.txt");
        logsFile = new File(getFilesDir(), "voicevault_logs.json");
        macrosFile = new File(getFilesDir(), "voicevault_macros.json");
        voskRootDir = new File(getFilesDir(), "vosk_models");
        committedText.append(readFile(draftFile));
        try { logsArray = new JSONArray(readFile(logsFile)); } catch (Exception e) { logsArray = new JSONArray(); }
        loadMacros();
        dictEngine = new DictionaryEngine(this);
        dictEngine.initAsync(null);

        resultView = findViewById(R.id.result_text);
        resultView.setTextIsSelectable(true);
        micButton = findViewById(R.id.recognize_mic);
        saveClearBtn = findViewById(R.id.recognize_file);
        historyBtn = findViewById(R.id.pause);

        menuBtn = mkTopBtn("☰", v -> showMainMenu());
        langBtn = mkTopBtn("Lang", v -> showLanguageMenu(false));
        macroBtn = mkTopBtn("Macro", v -> showMacrosDialog());
        shareBtn = mkTopBtn("Share", v -> shareText(committedText.toString().trim()));
        floatBtn = mkTopBtn("Float", v -> toggleFloatingMic());
        loaderBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        loaderBar.setIndeterminate(true); loaderBar.setVisibility(View.GONE);

        decodeBanner = new TextView(this);
        decodeBanner.setGravity(Gravity.CENTER); decodeBanner.setTextColor(Color.parseColor("#00F0FF"));
        decodeBanner.setTypeface(Typeface.MONOSPACE, Typeface.BOLD); decodeBanner.setTextSize(13);
        decodeBanner.setPadding(16, 14, 16, 14); decodeBanner.setVisibility(View.GONE);

        ViewGroup root = null;
        if (micButton.getParent() instanceof ViewGroup) {
            root = (ViewGroup) micButton.getParent(); root.setPadding(16, 16, 16, 16);
            LinearLayout hdr = new LinearLayout(this); hdr.setOrientation(0); hdr.setGravity(Gravity.CENTER_VERTICAL); hdr.setPadding(8, 12, 8, 12);
            TextView l = new TextView(this); l.setText(" ⬡ "); l.setTextColor(Color.parseColor("#00F0FF"));
            TextView t = new TextView(this); t.setText("H E X T A L K  //  " + appVersion); t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD); t.setTextColor(Color.WHITE); t.setGravity(Gravity.CENTER);
            TextView r = new TextView(this); r.setText(" ⬡ "); r.setTextColor(Color.parseColor("#FF003C"));
            hdr.addView(l); hdr.addView(t, new LinearLayout.LayoutParams(0, -2, 1f)); hdr.addView(r);
            LinearLayout topRow = new LinearLayout(this); topRow.setOrientation(0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f); lp.setMargins(3, 4, 3, 4);
            topRow.addView(menuBtn, lp); topRow.addView(langBtn, lp); topRow.addView(macroBtn, lp); topRow.addView(shareBtn, lp); topRow.addView(floatBtn, lp);
            root.addView(hdr, 0); root.addView(topRow, 1); root.addView(loaderBar, 2); root.addView(decodeBanner, 3);
        }
        applyAmoledTheme(root); showSplashOverlay();
        micButton.setText("Select a language first..."); micButton.setEnabled(false);
        if (saveClearBtn != null) { saveClearBtn.setEnabled(true); saveClearBtn.setText("Save & Clear"); saveClearBtn.setOnClickListener(v -> saveAndClear()); }
        if (historyBtn != null) { historyBtn.setEnabled(true); updateHistoryBtn(); historyBtn.setOnClickListener(v -> showHistoryDialog()); }
        resultView.setOnClickListener(v -> copyText(committedText.toString().trim(), "Copied draft!"));
        updateDisplay();
        micButton.setOnClickListener(v -> toggleListening());
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, PERM_REQ);
        else bootOrPickLanguage();
    }

    private Button mkTopBtn(String s, View.OnClickListener oc) {
        Button b = new Button(this); b.setText(s); b.setTextSize(11); b.setPadding(2, 12, 2, 12); b.setSingleLine(true); b.setOnClickListener(oc); return b;
    }
    private EditText mkDarkInput(String hint) {
        EditText e = new EditText(this); e.setHint(hint);
        e.setTextColor(Color.WHITE); e.setHintTextColor(Color.parseColor("#94A3B8"));
        e.setPadding(24, 20, 24, 20);
        GradientDrawable g = new GradientDrawable(); g.setColor(Color.parseColor("#0D1117")); g.setCornerRadius(14f); g.setStroke(2, Color.parseColor("#00F0FF"));
        e.setBackground(g);
        return e;
    }
    private void showDecodePulse(String msg) {
        runOnUiThread(() -> {
            if (decodeBanner == null) return;
            if (msg == null) { decodeBanner.clearAnimation(); decodeBanner.setVisibility(View.GONE); return; }
            decodeBanner.setText("⬡ " + msg + " ⬡");
            if (decodeBanner.getVisibility() != View.VISIBLE) {
                decodeBanner.setVisibility(View.VISIBLE);
                AlphaAnimation p = new AlphaAnimation(0.45f, 1f); p.setDuration(420); p.setRepeatMode(Animation.REVERSE); p.setRepeatCount(-1);
                decodeBanner.startAnimation(p);
            }
            if (engineListener != null) engineListener.onPartialText("⬡ " + msg);
        });
    }
    private double getDeviceRamGb() {
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo(); am.getMemoryInfo(mi);
        return mi.totalMem / (1024.0 * 1024.0 * 1024.0);
    }
    private boolean isDevOverride() { return prefs.getBoolean("dev_override", false); }
    private boolean useRamDecode() { return (getDeviceRamGb() >= 9.2 || isDevOverride()) && prefs.getString("studio_mode", "disk").equals("ram"); }
    private boolean isStudioReady() { try { return studioEngineObj != null && ((StudioEngine) studioEngineObj).isReady(); } catch (Throwable t) { return false; } }

    private void showMainMenu() {
        String[] opts = {"⚙ Setup & Permissions (1-Tap)", "📚 Specialized Dictionaries", "🧠 Parakeet Mode [" + (useRamDecode() ? "RAM" : "DISK") + "]", "🌐 Switch / Delete Models", "🔄 Check for Updates (" + appVersion + ")"};
        showNeon(darkBuilder().setTitle("☰ HexTalk Menu").setItems(opts, (d, i) -> {
            if (i == 0) showSetupShortcutsDialog();
            else if (i == 1) showDictPacksDialog();
            else if (i == 2) showDecodeModePicker(activeLang.isEmpty() ? "legendary" : activeLang, false);
            else if (i == 3) showLanguageMenu(false);
            else checkForUpdates();
        }).setNegativeButton("Close", null).create(), "#00F0FF");
    }

    private void checkForUpdates() {
        Toast.makeText(this, "Checking GitHub Releases...", Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(REPO_API).openConnection();
                c.setRequestProperty("User-Agent", "HexTalk-App"); c.setConnectTimeout(10000); c.setReadTimeout(10000);
                if (c.getResponseCode() == 404) { runOnUiThread(() -> Toast.makeText(this, "On " + appVersion + " (no releases published yet).", Toast.LENGTH_LONG).show()); return; }
                BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream())); StringBuilder sb = new StringBuilder(); String ln;
                while ((ln = br.readLine()) != null) sb.append(ln); br.close();
                JSONObject o = new JSONObject(sb.toString()); String tag = o.optString("tag_name", appVersion), url = o.optString("html_url", "https://github.com/Ambitious-Reactor/X-Talk/releases");
                runOnUiThread(() -> showNeon(darkBuilder().setTitle(tag.equalsIgnoreCase(appVersion) ? "✓ Up to Date" : "🆕 Update: " + tag).setMessage("Installed: " + appVersion + "\nLatest: " + tag + "\n\nUse F-Droid or Obtainium for auto-updates.").setPositiveButton("Open Releases", (d, w) -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)))).setNegativeButton("Close", null).create(), "#00FF66"));
            } catch (Exception e) { runOnUiThread(() -> Toast.makeText(this, "Update check failed: " + e.getMessage(), Toast.LENGTH_SHORT).show()); }
            finally { if (c != null) c.disconnect(); }
        });
    }

    private void showDecodeModePicker(String tier, boolean launch) {
        double ramGb = getDeviceRamGb();
        boolean ramOk = (ramGb >= 9.2 || isDevOverride()), diskOk = (ramGb >= 5.3 || isDevOverride());
        String rLbl = ramOk ? "1. Completely on RAM (10 GB+ RAM • Max Speed)" : String.format(Locale.US, "1. Completely on RAM [Needs 10 GB+ — %.1f GB]", ramGb);
        String dLbl = "2. Disk-Chunk Mode (6 GB bare min, 8 GB+ ok • Short safe; long may cut off)";
        showNeon(darkBuilder().setTitle("🧠 Parakeet Decode Mode").setItems(new String[]{rLbl, dLbl}, (d, w) -> {
            if (w == 0) {
                if (!ramOk) {
                    showBlockedDialog("🔒 RAM Mode Needs 10 GB+ RAM", String.format(Locale.US, "Completely on RAM requires 10 GB min (10-12 GB+ rec).\n\nDetected: %.1f GB RAM.\nShort sentences work easily; long clips will cut off/crash. Use Disk-Chunk Mode.", ramGb), tier, "#FF003C");
                    return;
                }
                prefs.edit().putString("studio_mode", "ram").apply();
            } else {
                if (!diskOk) {
                    showBlockedDialog("👑 Disk-Chunk Needs 6 GB+ RAM", String.format(Locale.US, "Disk-Chunk Mode requires 6 GB bare min (8 GB+ ok with other apps).\n\nShort sentences safe; long may cut off/lose data.\nDetected: %.1f GB RAM.", ramGb), tier, "#FFE600");
                    return;
                }
                prefs.edit().putString("studio_mode", "disk").apply();
            }
            if (launch) { prefs.edit().putString("selected_lang", tier).apply(); initLanguage(tier); }
        }).setNegativeButton("Cancel", null).create(), "#FFE600");
    }

    private void showBlockedDialog(String title, String body, String tier, String hex) {
        TextView msg = new TextView(this); msg.setText(body); msg.setTextColor(Color.WHITE); msg.setPadding(55, 30, 55, 10); msg.setTextSize(14);
        final int[] taps = {0};
        AlertDialog d = darkBuilder().setTitle(title).setView(msg).setPositiveButton("Use Moonshine (EN)", (dlg, w) -> { prefs.edit().putString("selected_lang", "en").apply(); initLanguage("en"); }).create();
        msg.setOnClickListener(v -> { if (++taps[0] >= 5) { d.dismiss(); showDevCodePrompt(tier); } });
        showNeon(d, hex);
    }

    private void showSetupShortcutsDialog() {
        String[] items = {"1. App Info (Tap ⋮ -> Allow Restricted Settings)", "2. Accessibility Settings (Enable HexTalk)", "3. Display Over Other Apps (Floating Pill)"};
        showNeon(darkBuilder().setTitle("⚙ Permission Setup (Do in Order)").setItems(items, (d, i) -> {
            if (i == 0) startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            else if (i == 1) startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            else startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())), OVERLAY_REQ);
        }).setNegativeButton("Close", null).create(), "#00FF66");
    }

    private void showDictPacksDialog() {
        String[] names = {"Tech (Android, iOS, PC, Gaming, Linux)", "Author (Writing, Publishing, Spelling)", "Engineering (Hardware, Math, Systems)"};
        String[] keys = {"tech", "author", "eng"};
        boolean[] chk = {dictEngine.isPackEnabled("tech"), dictEngine.isPackEnabled("author"), dictEngine.isPackEnabled("eng")};
        showNeon(darkBuilder().setTitle("📚 Specialized Dictionaries").setMultiChoiceItems(names, chk, (d, w, c) -> dictEngine.setPackEnabled(keys[w], c)).setPositiveButton("Done", (d, w) -> prefs.edit().putBoolean("dict_onboarded", true).apply()).create(), "#FFE600");
    }

    private void showSplashOverlay() {
        final TextView sp = new TextView(this);
        sp.setText("⬡\n\n∿  H E X T A L K  ∿\n" + appVersion);
        sp.setTextSize(30); sp.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        sp.setTextColor(Color.parseColor("#00F0FF")); sp.setBackgroundColor(Color.BLACK); sp.setGravity(Gravity.CENTER);
        addContentView(sp, new ViewGroup.LayoutParams(-1, -1));
        AlphaAnimation f = new AlphaAnimation(1f, 0f); f.setStartOffset(700); f.setDuration(420);
        f.setAnimationListener(new Animation.AnimationListener() {
            @Override public void onAnimationStart(Animation a) {}
            @Override public void onAnimationRepeat(Animation a) {}
            @Override public void onAnimationEnd(Animation a) { if (sp.getParent() instanceof ViewGroup) ((ViewGroup) sp.getParent()).removeView(sp); }
        });
        sp.startAnimation(f);
    }

    private void applyAmoledTheme(ViewGroup root) {
        Window w = getWindow(); w.setStatusBarColor(Color.BLACK); w.setNavigationBarColor(Color.BLACK);
        if (Build.VERSION.SDK_INT >= 30 && w.getInsetsController() != null) w.getInsetsController().setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
        resultView.setBackgroundColor(Color.BLACK); resultView.setTextColor(Color.parseColor("#E2E8F0"));
        if (root != null) styleNeon(root, null, 0f, 6f, 28f);
        styleNeon(menuBtn, "#FFE600", 0f, 4f, 18f); styleNeon(langBtn, "#00F0FF", 50f, 4f, 18f);
        styleNeon(macroBtn, "#FF003C", 100f, 4f, 18f); styleNeon(shareBtn, "#00FF66", 150f, 4f, 18f);
        styleNeon(floatBtn, "#FF6B00", 200f, 4f, 18f); styleNeon(micButton, "#00F0FF", 240f, 4f, 20f);
        if (saveClearBtn != null) styleNeon(saveClearBtn, "#00FF66", 90f, 4f, 20f);
        if (historyBtn != null) styleNeon(historyBtn, "#FFE600", 270f, 4f, 20f);
        styleNeon(decodeBanner, "#00F0FF", 120f, 3f, 18f);
        neonAnim = ValueAnimator.ofFloat(0f, 360f); neonAnim.setDuration(2600); neonAnim.setRepeatCount(-1); neonAnim.setInterpolator(new LinearInterpolator());
        neonAnim.addUpdateListener(a -> { neonAngle[0] = (float) a.getAnimatedValue(); for (View v : neonViews) v.invalidate(); });
        neonAnim.start();
    }

    private void styleNeon(View v, String hex, final float off, final float sw, final float rad) {
        final int[] cols = {Color.parseColor("#00F0FF"), Color.parseColor("#FF003C"), Color.parseColor("#FFE600"), Color.parseColor("#FF6B00"), Color.parseColor("#00FF66"), Color.parseColor("#00F0FF")};
        Drawable d = new Drawable() {
            final Paint f = new Paint(1), s = new Paint(1); final Matrix m = new Matrix();
            @Override public void draw(Canvas c) {
                Rect r = getBounds(); RectF rf = new RectF(r.left + sw, r.top + sw, r.right - sw, r.bottom - sw);
                f.setColor(Color.BLACK); c.drawRoundRect(rf, rad, rad, f);
                SweepGradient sg = new SweepGradient(rf.centerX(), rf.centerY(), cols, null);
                m.setRotate((neonAngle[0] + off) % 360f, rf.centerX(), rf.centerY()); sg.setLocalMatrix(m);
                s.setShader(sg); s.setStyle(Paint.Style.STROKE); s.setStrokeWidth(sw); c.drawRoundRect(rf, rad, rad, s);
            }
            @Override public void setAlpha(int a) {} @Override public void setColorFilter(ColorFilter cf) {} @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
        v.setBackground(d); if (v instanceof Button && hex != null) ((Button) v).setTextColor(Color.parseColor(hex)); if (!neonViews.contains(v)) neonViews.add(v);
    }

    private AlertDialog.Builder darkBuilder() { return new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert); }
    private AlertDialog showNeon(AlertDialog d, String hex) {
        d.show(); if (d.getWindow() != null) { GradientDrawable g = new GradientDrawable(); g.setColor(Color.BLACK); g.setCornerRadius(24f); g.setStroke(3, Color.parseColor(hex)); d.getWindow().setBackgroundDrawable(g); } return d;
    }
    private void setLoadingAnim(boolean show) {
        runOnUiThread(() -> { if (loaderBar == null) return; AlphaAnimation a = new AlphaAnimation(show ? 0f : 1f, show ? 1f : 0f); a.setDuration(250); loaderBar.startAnimation(a); loaderBar.setVisibility(show ? 0 : 8); });
    }
    private void toggleFloatingMic() {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Enable 'Display over other apps' for HexTalk", Toast.LENGTH_LONG).show();
            startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())), OVERLAY_REQ);
        } else {
            Intent s = new Intent(this, FloatingMicService.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(s); else startService(s);
            Toast.makeText(this, "Floating Mic Active! Tap × to close.", Toast.LENGTH_SHORT).show();
        }
    }
    private void loadMacros() {
        try { macrosObj = new JSONObject(readFile(macrosFile)); } catch (Exception e) { macrosObj = new JSONObject(); }
        if (macrosObj.length() == 0) try { macrosObj.put("you dead", "uDED"); macrosObj.put("rupee sign", "₹"); macrosObj.put("arrow right", "->"); writeFile(macrosFile, macrosObj.toString()); } catch (Exception ignored) {}
    }
    private void showMacrosDialog() {
        List<String> keys = new ArrayList<>(); Iterator<String> it = macrosObj.keys(); while (it.hasNext()) keys.add(it.next());
        String[] items = new String[keys.size()]; for (int i = 0; i < keys.size(); i++) items[i] = keys.get(i) + "  ->  " + macrosObj.optString(keys.get(i));
        showNeon(darkBuilder().setTitle("Custom Macros (" + keys.size() + ")").setItems(items, (d, i) -> {
            String k = keys.get(i);
            showNeon(darkBuilder().setMessage("Delete '" + k + "'?").setPositiveButton("Delete", (d2, w) -> { macrosObj.remove(k); writeFile(macrosFile, macrosObj.toString()); showMacrosDialog(); }).setNegativeButton("Cancel", null).create(), "#FF003C");
        }).setPositiveButton("+ Add Macro", (d, w) -> showAddMacroDialog()).setNegativeButton("Close", null).create(), "#FFE600");
    }
    private void showAddMacroDialog() {
        LinearLayout b = new LinearLayout(this); b.setOrientation(1); b.setPadding(40, 24, 40, 12);
        EditText f = mkDarkInput("Spoken phrase (e.g. my email)");
        EditText t = mkDarkInput("Replace with (e.g. me@site.com)");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, 0, 0, 18);
        b.addView(f, lp); b.addView(t, new LinearLayout.LayoutParams(-1, -2));
        showNeon(darkBuilder().setTitle("New Voice Macro").setView(b).setPositiveButton("Save", (d, w) -> {
            String k = f.getText().toString().trim().toLowerCase(), v = t.getText().toString();
            if (!k.isEmpty() && !v.isEmpty()) try { macrosObj.put(k, v); writeFile(macrosFile, macrosObj.toString()); Toast.makeText(this, "Macro saved!", Toast.LENGTH_SHORT).show(); } catch (Exception ignored) {}
        }).setNegativeButton("Cancel", null).create(), "#00FF66");
    }
    private void bootOrPickLanguage() {
        String s = prefs.getString("selected_lang", "");
        if (s.isEmpty()) showLanguageMenu(true);
        else { initLanguage(s); if (!prefs.getBoolean("dict_onboarded", false)) showDictPacksDialog(); }
    }
    private void showLanguageMenu(boolean first) {
        String[] opts = new String[LANG_NAMES.length + 1]; System.arraycopy(LANG_NAMES, 0, opts, 0, LANG_NAMES.length); opts[LANG_NAMES.length] = "Manage / Delete Downloaded Languages";
        AlertDialog.Builder b = darkBuilder().setTitle(first ? "HexTalk — Select Engine" : "Switch Engine / Models").setItems(opts, (d, i) -> {
            if (i == LANG_NAMES.length) { showDeleteModelsDialog(); return; }
            String c = LANG_CODES[i];
            if (isParakeet(c)) { checkParakeetGate(c); return; }
            if (c.equals("en")) { prefs.edit().putString("selected_lang", "en").apply(); initLanguage("en"); } else showAccuracyWarning(i);
        });
        if (!first) b.setNegativeButton("Cancel", null); else b.setCancelable(false);
        showNeon(b.create(), "#00F0FF");
    }
    private void checkParakeetGate(String tier) {
        double ramGb = getDeviceRamGb();
        if (isDevOverride()) { showDecodeModePicker(tier, true); return; }
        if (tier.equals("ultimate") && ramGb < 15.0) {
            showBlockedDialog("⚡ EXTREME HARDWARE REQUIRED", String.format(Locale.US, "Ultimate (FP32, ~2.4 GB / 4-5 GB RAM) needs 16-24 GB gaming phone (ROG/RedMagic) or PC.\nDetected: %.1f GB.\nShort sentences may pass; long will cut off/crash.", ramGb), tier, "#FF003C");
            return;
        }
        if (ramGb < 5.3) {
            showBlockedDialog("👑 Legendary Hardware Check", String.format(Locale.US, "Legendary (INT8, ~661 MB) uses Disk-Chunk Mode.\n6 GB bare min (8 GB+ smooth).\nShort safe; long may cut off/lose data.\nDetected: %.1f GB.", ramGb), tier, "#FFE600");
            return;
        }
        showDecodeModePicker(tier, true);
    }
    private void showDevCodePrompt(String tier) {
        LinearLayout b = new LinearLayout(this); b.setOrientation(1); b.setPadding(40, 20, 40, 10);
        EditText in = mkDarkInput("Enter Creator Code"); b.addView(in);
        showNeon(darkBuilder().setTitle("🔐 Developer Override").setView(b).setPositiveButton("Unlock", (d, w) -> {
            if (in.getText().toString().trim().equals("XTALK-888")) {
                prefs.edit().putBoolean("dev_override", true).apply();
                Toast.makeText(this, "Hello Creator! RAM + Disk Overdrive Unlocked 👑", Toast.LENGTH_LONG).show();
                showDecodeModePicker(tier, true);
            } else Toast.makeText(this, "Invalid Code", Toast.LENGTH_SHORT).show();
        }).setNegativeButton("Cancel", null).create(), "#FFE600");
    }
    private void showAccuracyWarning(int idx) {
        String code = LANG_CODES[idx];
        showNeon(darkBuilder().setTitle("Accuracy Warning").setMessage("Choosing " + LANG_NAMES[idx] + " switches to lightweight Vosk (lower accuracy).\n\nInstall " + code.toUpperCase() + "?").setPositiveButton("Install & Switch", (d, w) -> { prefs.edit().putString("selected_lang", code).apply(); initLanguage(code); }).setNegativeButton("Back", (d, w) -> showLanguageMenu(activeLang.isEmpty())).create(), "#FF6B00");
    }
    private void showDeleteModelsDialog() {
        showNeon(darkBuilder().setTitle("Unload & Delete Models").setItems(new String[]{"Delete English (Moonshine ~245 MB)", "Delete Other Languages (Vosk)", "Delete Parakeet Tiers (INT8 + FP32)"}, (d, which) -> {
            setLoadingAnim(true); stopEngines();
            new Thread(() -> {
                if (which == 0) {
                    deleteDirContents(getCacheDir()); File[] fs = getFilesDir().listFiles();
                    if (fs != null) for (File f : fs) { String n = f.getName(); if (!n.startsWith("voicevault_") && !n.equals("vosk_models") && !n.equals("words_alpha.txt") && !n.startsWith("nvidia_parakeet_")) deleteRecursive(f); }
                } else if (which == 1) deleteRecursive(voskRootDir);
                else try { if (studioEngineObj != null) ((StudioEngine) studioEngineObj).deleteAllModels(); else { deleteRecursive(new File(getFilesDir(), "nvidia_parakeet_int8")); deleteRecursive(new File(getFilesDir(), "nvidia_parakeet_fp32")); } } catch (Throwable ignored) {}
                runOnUiThread(() -> {
                    setLoadingAnim(false); Toast.makeText(this, "Deleted model!", Toast.LENGTH_SHORT).show();
                    if ((activeLang.equals("en") && which == 0) || (isParakeet(activeLang) && which == 2) || (!activeLang.equals("en") && !isParakeet(activeLang) && which == 1)) {
                        prefs.edit().remove("selected_lang").apply(); activeLang = ""; langBtn.setText("Lang"); micButton.setEnabled(false); micButton.setText("Select language...");
                    }
                });
            }).start();
        }).setNegativeButton("Close", null).create(), "#FF003C");
    }
    private void stopEngines() {
        isListening = false; if (engineListener != null) engineListener.onStateChanged(false); micButton.setTextColor(Color.parseColor("#00F0FF"));
        worker.execute(() -> { try { if (moonshineMic != null) moonshineMic.stop(); } catch (Exception ignored) {} try { if (voskService != null) { voskService.stop(); voskService.shutdown(); voskService = null; } } catch (Exception ignored) {} });
    }
    private boolean isParakeet(String c) { return c.equals("legendary") || c.equals("ultimate"); }
    private void initLanguage(String code) {
        if (isModelLoading) { Toast.makeText(this, "Already loading a model, please wait...", Toast.LENGTH_SHORT).show(); return; }
        stopEngines(); isModelLoading = true; isDecoding = false; showDecodePulse(null);
        if (isParakeet(code)) {
            activeLang = code; String tag = code.equals("ultimate") ? "ULT" : "LEG";
            langBtn.setText(tag); micButton.setEnabled(false); micButton.setText("Loading Parakeet " + tag + "..."); setLoadingAnim(true);
            worker.execute(() -> {
                try {
                    if (studioEngineObj == null) studioEngineObj = new StudioEngine(VoskActivity.this);
                    ((StudioEngine) studioEngineObj).init(code, msg -> runOnUiThread(() -> langBtn.setText(msg)));
                    runOnUiThread(() -> { langBtn.setText(tag); micButton.setText("Start Speaking (" + tag + ")"); micButton.setEnabled(true); });
                } catch (Throwable e) {
                    runOnUiThread(() -> { langBtn.setText("Retry"); resultView.setText("Parakeet Error: " + e.getMessage()); });
                } finally { isModelLoading = false; setLoadingAnim(false); }
            });
            return;
        }
        if (code.equals("en")) {
            activeLang = "en"; langBtn.setText("EN"); micButton.setEnabled(false); micButton.setText("Loading Moonshine..."); setLoadingAnim(true);
            moonshineMic = new MicTranscriber(this).onText(t -> runOnUiThread(() -> showLivePartial(cleanText(t)))).onLine(l -> runOnUiThread(() -> appendCommitted(l.text)));
            worker.execute(() -> {
                try { moonshineMic.load(); runOnUiThread(() -> { micButton.setText("Start Speaking (EN)"); micButton.setEnabled(true); }); }
                catch (Exception e) { runOnUiThread(() -> resultView.setText("Load Error: " + e.getMessage())); }
                finally { isModelLoading = false; setLoadingAnim(false); }
            });
            return;
        }
        int idx = 3; for (int i = 3; i < LANG_CODES.length; i++) if (LANG_CODES[i].equals(code)) idx = i;
        final String url = VOSK_URLS[idx]; final File langDir = new File(voskRootDir, code); setLoadingAnim(true);
        new Thread(() -> {
            try {
                File mp = findVoskModelFolder(langDir);
                if (mp == null) { runOnUiThread(() -> langBtn.setText("DL " + code.toUpperCase())); downloadAndUnzip(url, langDir, code.toUpperCase()); mp = findVoskModelFolder(langDir); }
                if (mp == null) throw new IOException("Model folder missing");
                final Model loaded = new Model(mp.getAbsolutePath());
                runOnUiThread(() -> { voskModel = loaded; activeLang = code; langBtn.setText(code.toUpperCase()); micButton.setText("Start Speaking (" + code.toUpperCase() + ")"); micButton.setEnabled(true); });
            } catch (Exception e) { runOnUiThread(() -> { langBtn.setText("Retry"); Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show(); }); }
            finally { isModelLoading = false; setLoadingAnim(false); }
        }).start();
    }
    private File findVoskModelFolder(File dir) {
        if (!dir.exists()) return null; if (new File(dir, "conf").exists()) return dir;
        File[] k = dir.listFiles(); if (k != null) for (File x : k) if (x.isDirectory() && new File(x, "conf").exists()) return x; return null;
    }
    private void downloadAndUnzip(String u, File d, String lbl) throws IOException {
        deleteRecursive(d); d.mkdirs(); HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setInstanceFollowRedirects(true); c.setConnectTimeout(15000); c.setReadTimeout(20000); c.connect();
        long tot = c.getContentLengthLong(), rb = 0; int lp = -1; String canon = d.getCanonicalPath() + File.separator;
        try (InputStream is = c.getInputStream(); ZipInputStream zis = new ZipInputStream(is)) {
            ZipEntry e; byte[] buf = new byte[8192];
            while ((e = zis.getNextEntry()) != null) {
                File o = new File(d, e.getName()); if (!o.getCanonicalPath().startsWith(canon)) throw new SecurityException("Bad zip path");
                if (e.isDirectory()) o.mkdirs(); else {
                    if (o.getParentFile() != null) o.getParentFile().mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(o)) { int n; while ((n = zis.read(buf)) > 0) { fos.write(buf, 0, n); rb += n; int p = tot > 0 ? (int) Math.min(100, rb * 100 / tot) : -1; if (p != lp) { lp = p; final String m = p >= 0 ? lbl + " " + p + "%" : (rb / 1048576) + "MB"; runOnUiThread(() -> langBtn.setText(m)); } } }
                } zis.closeEntry();
            }
        } finally { c.disconnect(); }
    }
    public void toggleListening() {
        if (isModelLoading) { Toast.makeText(this, "Model still downloading/loading...", Toast.LENGTH_SHORT).show(); return; }
        if (isDecoding) { Toast.makeText(this, "Still decoding previous clip...", Toast.LENGTH_SHORT).show(); return; }
        if (activeLang.isEmpty()) { showLanguageMenu(true); return; }
        if (isListening) {
            if (isParakeet(activeLang) && isStudioReady()) {
                isListening = false; isDecoding = true;
                if (engineListener != null) engineListener.onStateChanged(false);
                micButton.setEnabled(false);
                final boolean ram = useRamDecode();
                String startMsg = ram ? "RAM Decoding..." : "Disk Chunking...";
                micButton.setText(startMsg); setLoadingAnim(true);
                if (!ram) showDecodePulse(startMsg);
                final String tag = activeLang.equals("ultimate") ? "ULT" : "LEG";
                worker.execute(() -> {
                    String res = "";
                    try { res = ((StudioEngine) studioEngineObj).stopAndTranscribe(msg -> runOnUiThread(() -> { micButton.setText(msg); if (!ram) showDecodePulse(msg); })); }
                    catch (Throwable t) { runOnUiThread(() -> Toast.makeText(this, "Decode error: " + t.getMessage(), Toast.LENGTH_SHORT).show()); }
                    finally { isDecoding = false; }
                    final String fr = res;
                    runOnUiThread(() -> { showDecodePulse(null); setLoadingAnim(false); micButton.setEnabled(true); micButton.setText("Start Speaking (" + tag + ")"); micButton.setTextColor(Color.parseColor("#00F0FF")); if (!fr.isEmpty()) appendCommitted(fr); copyText(committedText.toString().trim(), "Copied!"); updateDisplay(); });
                }); return;
            }
            stopEngines(); micButton.setText("Start Speaking (" + activeLang.toUpperCase() + ")"); copyText(committedText.toString().trim(), "Copied!"); updateDisplay(); return;
        }
        if (isParakeet(activeLang) && !isStudioReady()) { Toast.makeText(this, "Parakeet isn't ready yet — wait for load!", Toast.LENGTH_SHORT).show(); return; }
        micButton.setTextColor(Color.parseColor("#FF003C"));
        if (isParakeet(activeLang)) {
            try { boolean ram = useRamDecode(); ((StudioEngine) studioEngineObj).startRecording(ram); isListening = true; if (engineListener != null) engineListener.onStateChanged(true); micButton.setText("● REC (" + (activeLang.equals("ultimate") ? "ULT" : "LEG") + (ram ? "/RAM" : "/DISK") + ") - Stop"); }
            catch (Throwable e) { micButton.setTextColor(Color.parseColor("#00F0FF")); resultView.setText("Studio Mic Error: " + e.getMessage()); }
        } else if (activeLang.equals("en")) {
            if (moonshineMic == null) { Toast.makeText(this, "Moonshine not loaded yet", Toast.LENGTH_SHORT).show(); return; }
            worker.execute(() -> {
                try { moonshineMic.start(); isListening = true; if (engineListener != null) engineListener.onStateChanged(true); runOnUiThread(() -> micButton.setText("● REC (EN) - Tap to Stop")); }
                catch (Exception e) { runOnUiThread(() -> { micButton.setTextColor(Color.parseColor("#00F0FF")); resultView.setText("Mic Error: " + e.getMessage()); }); }
            });
        } else {
            if (voskModel == null) { Toast.makeText(this, "Vosk model not loaded yet", Toast.LENGTH_SHORT).show(); return; }
            try {
                voskService = new SpeechService(new Recognizer(voskModel, 16000.0f), 16000.0f);
                voskService.startListening(new RecognitionListener() {
                    @Override public void onPartialResult(String h) { try { String p = new JSONObject(h).optString("partial", "").trim(); if (!p.isEmpty()) runOnUiThread(() -> showLivePartial(cleanText(p))); } catch (Exception ignored) {} }
                    @Override public void onResult(String h) { try { String t = new JSONObject(h).optString("text", "").trim(); if (!t.isEmpty()) runOnUiThread(() -> appendCommitted(t)); } catch (Exception ignored) {} }
                    @Override public void onFinalResult(String h) { onResult(h); }
                    @Override public void onError(Exception e) { runOnUiThread(() -> resultView.setText("Vosk Error: " + e.getMessage())); }
                    @Override public void onTimeout() {}
                });
                isListening = true; if (engineListener != null) engineListener.onStateChanged(true); micButton.setText("● REC (" + activeLang.toUpperCase() + ")");
            } catch (Exception e) { micButton.setTextColor(Color.parseColor("#00F0FF")); resultView.setText("Mic Error: " + e.getMessage()); }
        }
    }
    private void showLivePartial(String live) { String b = committedText.toString(); resultView.setText(b.isEmpty() ? "[" + live + "...]" : b + "\n[" + live + "...]"); if (engineListener != null) engineListener.onPartialText(live); }
    private void appendCommitted(String raw) {
        if (raw == null) return; String lo = raw.trim().toLowerCase();
        if (lo.matches(".*\\b(backspace|delete word|undo word)\\b.*")) { String cur = committedText.toString().trim(); int sp = cur.lastIndexOf(" "); committedText.setLength(0); if (sp > 0) committedText.append(cur.substring(0, sp)); writeFile(draftFile, committedText.toString()); updateDisplay(); Toast.makeText(this, "Backspace", Toast.LENGTH_SHORT).show(); return; }
        if (lo.matches(".*\\b(undo last|delete last|erase last)\\b.*")) { String cur = committedText.toString().trim(); int cut = Math.max(cur.lastIndexOf(". "), cur.lastIndexOf("\n")); committedText.setLength(0); if (cut > 0) committedText.append(cur.substring(0, cut + 1).trim()); writeFile(draftFile, committedText.toString()); updateDisplay(); Toast.makeText(this, "Sentence deleted!", Toast.LENGTH_SHORT).show(); return; }
        String c = cleanText(raw);
        if (!c.isEmpty()) { if (!c.endsWith(".") && !c.endsWith("?") && !c.endsWith("!") && !c.endsWith(",") && !c.endsWith("\n")) c = c + "."; if (committedText.length() > 0 && !c.startsWith("\n")) committedText.append(" "); committedText.append(c); writeFile(draftFile, committedText.toString()); }
        updateDisplay();
    }
    private String cleanText(String raw) {
        if (raw == null) return ""; String s = raw.trim();
        List<String> keys = new ArrayList<>(); Iterator<String> it = macrosObj.keys(); while (it.hasNext()) keys.add(it.next()); keys.sort((a, b) -> b.length() - a.length());
        for (String k : keys) s = s.replaceAll("(?i)\\b" + java.util.regex.Pattern.quote(k) + "\\b", java.util.regex.Matcher.quoteReplacement(macrosObj.optString(k)));
        s = s.replaceAll("(?i)\\b(comma|karma|carma|calmer|coma)\\b", ",").replaceAll("(?i)\\b(period|full stop)\\b", ".").replaceAll("(?i)\\b(question mark)\\b", "?").replaceAll("(?i)\\b(exclamation mark)\\b", "!").replaceAll("(?i)\\b(new line)\\b", "\n").replaceAll("(?i)\\b(uh+|um+|erm+)\\b", "").replaceAll(" +([.,?!])", "$1").replaceAll(" +", " ").trim();
        if (dictEngine != null) s = dictEngine.cleanSentence(s);
        return s.length() > 0 ? Character.toUpperCase(s.charAt(0)) + s.substring(1) : s;
    }
    private void saveToHistory(String t) { if (t == null || t.trim().isEmpty()) return; try { JSONArray n = new JSONArray().put(new JSONObject().put("ts", System.currentTimeMillis()).put("text", t.trim())); for (int i = 0; i < logsArray.length(); i++) n.put(logsArray.getJSONObject(i)); logsArray = n; writeFile(logsFile, logsArray.toString()); updateHistoryBtn(); } catch (Exception ignored) {} }
    private void saveAndClear() { String t = committedText.toString().trim(); if (t.isEmpty()) { Toast.makeText(this, "Nothing to save.", Toast.LENGTH_SHORT).show(); return; } saveToHistory(t); ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("HexTalk", t)); committedText.setLength(0); writeFile(draftFile, ""); updateDisplay(); Toast.makeText(this, "Saved & Copied!", Toast.LENGTH_SHORT).show(); }
    private void showHistoryDialog() {
        if (logsArray.length() == 0) { Toast.makeText(this, "No saved logs yet.", Toast.LENGTH_SHORT).show(); return; }
        SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()); String[] items = new String[logsArray.length()];
        for (int i = 0; i < logsArray.length(); i++) { JSONObject o = logsArray.optJSONObject(i); String x = o != null ? o.optString("text", "") : ""; items[i] = "[" + (o != null ? sdf.format(new Date(o.optLong("ts"))) : "") + "] " + (x.length() > 65 ? x.substring(0, 65) + "..." : x); }
        showNeon(darkBuilder().setTitle("History (" + logsArray.length() + ")").setItems(items, (d, i) -> showLogActions(i)).setNeutralButton("Export .txt", (d, w) -> exportLogsTxt()).setNegativeButton("Wipe All", (d, w) -> { logsArray = new JSONArray(); writeFile(logsFile, "[]"); updateHistoryBtn(); }).setPositiveButton("Close", null).create(), "#00FF66");
    }
    private void exportLogsTxt() { startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain").putExtra(Intent.EXTRA_TITLE, "HexTalk_Logs.txt"), EXPORT_REQ); }
    @Override protected void onActivityResult(int req, int res, Intent d) {
        super.onActivityResult(req, res, d);
        if (req == EXPORT_REQ && res == RESULT_OK && d != null && d.getData() != null) try (OutputStream os = getContentResolver().openOutputStream(d.getData())) {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()); StringBuilder out = new StringBuilder("=== HEXTALK LOGS ===\n\n");
            for (int i = 0; i < logsArray.length(); i++) { JSONObject o = logsArray.optJSONObject(i); if (o != null) out.append("[").append(sdf.format(new Date(o.optLong("ts")))).append("]\n").append(o.optString("text")).append("\n\n"); }
            os.write(out.toString().getBytes()); Toast.makeText(this, "Exported HexTalk_Logs.txt!", Toast.LENGTH_SHORT).show();
        } catch (Exception e) { Toast.makeText(this, "Export error: " + e.getMessage(), Toast.LENGTH_SHORT).show(); }
    }
    private void showLogActions(int idx) {
        JSONObject o = logsArray.optJSONObject(idx); if (o == null) return; String full = o.optString("text", "");
        showNeon(darkBuilder().setMessage(full).setPositiveButton("Copy", (d, w) -> copyText(full, "Copied!")).setNeutralButton("Share", (d, w) -> shareText(full)).setNegativeButton("Delete", (d, w) -> { JSONArray n = new JSONArray(); for (int i = 0; i < logsArray.length(); i++) if (i != idx) n.put(logsArray.optJSONObject(i)); logsArray = n; writeFile(logsFile, logsArray.toString()); updateHistoryBtn(); }).create(), "#00F0FF");
    }
    private void shareText(String t) { if (t.isEmpty()) { Toast.makeText(this, "Nothing to share.", Toast.LENGTH_SHORT).show(); return; } startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Share via")); }
    private void updateHistoryBtn() { if (historyBtn != null) historyBtn.setText("History (" + logsArray.length() + ")"); }
    private void updateDisplay() { resultView.setText(committedText.length() > 0 ? committedText.toString() : "Tap 'Start Speaking'. Say 'period', 'comma', 'backspace', 'undo last'."); }
    private void copyText(String t, String msg) {
        if (t.isEmpty()) return; ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("HexTalk", t));
        if (XtalkAccessibilityService.autoInsertText(t)) { saveToHistory(t); committedText.setLength(0); writeFile(draftFile, ""); updateDisplay(); Toast.makeText(this, "Inserted & Saved!", Toast.LENGTH_SHORT).show(); }
        else Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
    private String readFile(File f) { if (!f.exists()) return ""; try (FileInputStream fis = new FileInputStream(f)) { byte[] d = new byte[(int) f.length()]; fis.read(d); return new String(d); } catch (IOException e) { return ""; } }
    private void writeFile(File f, String s) { try (FileOutputStream fos = new FileOutputStream(f)) { fos.write(s.getBytes()); } catch (IOException ignored) {} }
    private void deleteRecursive(File f) { if (f == null || !f.exists()) return; if (f.isDirectory()) { File[] k = f.listFiles(); if (k != null) for (File x : k) deleteRecursive(x); } f.delete(); }
    private void deleteDirContents(File d) { if (d != null && d.exists()) { File[] k = d.listFiles(); if (k != null) for (File x : k) deleteRecursive(x); } }
    @Override public void onDestroy() { super.onDestroy(); if (neonAnim != null) neonAnim.cancel(); instance = null; stopEngines(); worker.shutdown(); }
    @Override public void onRequestPermissionsResult(int req, @NonNull String[] p, @NonNull int[] g) { super.onRequestPermissionsResult(req, p, g); if (req == PERM_REQ && g.length > 0 && g[0] == 0) bootOrPickLanguage(); else finish(); }
}
