package id.camuse.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentUris;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int REQ_STORAGE = 1002;
    private static final String PREFS = "ca_muse";
    private static final String MUSE_URL = "https://muse.ai";

    private SharedPreferences prefs;
    private LinearLayout content;
    private LinearLayout navBar;
    private String page = "home";
    private boolean dark = true;

    // Telegram Muse Talk
    private final ExecutorService telegramOps = Executors.newSingleThreadExecutor();
    private final ExecutorService telegramPoll = Executors.newSingleThreadExecutor();
    private volatile boolean telegramPolling = false;
    private LinearLayout telegramMsgBox;
    private TextView telegramStatus;
    private boolean telegramFilterMine = false;

    // Palet
    private int bg, card, cardStroke, textMain, textMuted, accent, accent2;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        dark = prefs.getBoolean("dark", true);
        seedOrMigrateAccounts();
        buildUi();
        showPage("home");
    }

    private void palette() {
        if (dark) {
            bg = Color.parseColor("#050816");
            card = Color.parseColor("#10162E");
            cardStroke = Color.parseColor("#2A3565");
            textMain = Color.WHITE;
            textMuted = Color.parseColor("#9AA7C7");
        } else {
            bg = Color.parseColor("#EEF1FB");
            card = Color.WHITE;
            cardStroke = Color.parseColor("#C7CFF0");
            textMain = Color.parseColor("#141A33");
            textMuted = Color.parseColor("#5A6585");
        }
        accent = Color.parseColor("#7C3AED");
        accent2 = Color.parseColor("#22D3EE");
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void buildUi() {
        palette();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(18), dp(18), dp(18));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setBackgroundColor(dark ? Color.parseColor("#0B1026") : Color.WHITE);
        navBar.setPadding(dp(6), dp(8), dp(6), dp(10));
        String[][] nav = {
                {"home", "⌂\nHome"}, {"akun", "◉\nAkun"}, {"telegram", "✈\nTelegram"},
                {"vpn", "◎\nVPN"}, {"riwayat", "↺\nRiwayat"}, {"settings", "⚙\nSettings"}};
        for (String[] item : nav) {
            TextView t = new TextView(this);
            t.setText(item[1]);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(11);
            t.setTag(item[0]);
            t.setPadding(0, dp(4), 0, dp(4));
            final String target = item[0];
            t.setOnClickListener(v -> showPage(target));
            navBar.addView(t, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(navBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
    }

    private void refreshNav() {
        for (int i = 0; i < navBar.getChildCount(); i++) {
            TextView t = (TextView) navBar.getChildAt(i);
            boolean active = page.equals(t.getTag());
            t.setTextColor(active ? accent2 : textMuted);
            t.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    private void showPage(String target) {
        if (!"telegram".equals(target)) telegramPolling = false;
        page = target;
        palette();
        content.removeAllViews();
        refreshNav();
        if ("akun".equals(target)) pageAccounts();
        else if ("telegram".equals(target)) pageTelegram();
        else if ("vpn".equals(target)) pageVpn();
        else if ("riwayat".equals(target)) pageHistory();
        else if ("settings".equals(target)) pageSettings();
        else pageHome();
    }

    // ---------- komponen ----------
    private TextView tv(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private GradientDrawable cardBg(int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(18));
        d.setStroke(dp(1), stroke);
        return d;
    }

    private LinearLayout cardBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(cardBg(card, cardStroke));
        box.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        box.setLayoutParams(lp);
        return box;
    }

    private Button btn(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(primary ? Color.WHITE : accent2);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(14));
        if (primary) d.setColor(accent);
        else {
            d.setColor(Color.TRANSPARENT);
            d.setStroke(dp(1), accent);
        }
        b.setBackground(d);
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        return b;
    }

    private void header() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView logo = tv("CA", 20, Color.WHITE, true);
        logo.setGravity(Gravity.CENTER);
        GradientDrawable lg = new GradientDrawable();
        lg.setCornerRadius(dp(16));
        lg.setColors(new int[]{accent, Color.parseColor("#2563EB")});
        logo.setBackground(lg);
        row.addView(logo, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(14), 0, 0, 0);
        titles.addView(tv("CA Muse", 26, textMain, true));
        titles.addView(tv("AI Control Center", 14, textMuted, false));
        row.addView(titles);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(18);
        row.setLayoutParams(lp);
        content.addView(row);
    }

    private void sectionTitle(String s) {
        TextView t = tv("✦  " + s, 18, textMain, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        t.setLayoutParams(lp);
        content.addView(t);
    }

    // ---------- data akun ----------
    private JSONArray accounts() {
        try {
            return new JSONArray(prefs.getString("accounts", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private void saveAccounts(JSONArray arr) {
        prefs.edit().putString("accounts", arr.toString()).apply();
    }

    private JSONObject newAccount(String name, String note, String quota) throws Exception {
        return new JSONObject()
                .put("id", UUID.randomUUID().toString())
                .put("name", name)
                .put("note", note)
                .put("quota", quota);
    }

    /**
     * Migrasi v1.1 -> v1.2: tiap profil lama diberi ID stabil. Profil
     * pertama mempertahankan sesi default lama (login yang sudah ada,
     * mis. profil pertama), profil lain mulai dengan sesi kosong terpisah
     * sehingga diminta login akun baru. Cookie tidak disalin.
     * Instalasi baru: semua profil langsung terpisah, tanpa sesi lama.
     */
    private void seedOrMigrateAccounts() {
        boolean migrated = prefs.getBoolean("web_profile_migration_v12", false);
        if (!prefs.contains("accounts")) {
            JSONArray arr = new JSONArray();
            try {
                arr.put(newAccount("Muse1", "Muse", "—"));
                arr.put(newAccount("Muse2", "Muse", "—"));
            } catch (Exception ignored) {}
            saveAccounts(arr);
            prefs.edit().putBoolean("web_profile_migration_v12", true).apply();
            return;
        }
        JSONArray arr = accounts();
        boolean changed = false;
        boolean legacyAssigned = false;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject acc = arr.optJSONObject(i);
            if (acc == null) continue;
            try {
                if (acc.optString("id").isEmpty()) {
                    acc.put("id", UUID.randomUUID().toString());
                    changed = true;
                }
                if (acc.optBoolean("legacyDefault", false)) legacyAssigned = true;
            } catch (Exception ignored) {}
        }
        if (!migrated && !legacyAssigned && arr.length() > 0) {
            JSONObject first = arr.optJSONObject(0);
            if (first != null) {
                try {
                    first.put("legacyDefault", true);
                    changed = true;
                } catch (Exception ignored) {}
            }
        }
        if (changed) saveAccounts(arr);
        if (!migrated) {
            prefs.edit().putBoolean("web_profile_migration_v12", true).apply();
        }
    }

    private void logHistory(String event) {
        try {
            JSONArray h = new JSONArray(prefs.getString("history", "[]"));
            String time = new SimpleDateFormat("dd MMM yyyy HH:mm", Locale.forLanguageTag("id-ID"))
                    .format(new Date());
            JSONArray out = new JSONArray();
            out.put(time + " — " + event);
            for (int i = 0; i < h.length() && i < 99; i++) out.put(h.getString(i));
            prefs.edit().putString("history", out.toString()).apply();
        } catch (Exception ignored) {}
    }

    // ---------- halaman ----------
    private void pageHome() {
        header();
        vpnCard();
        sectionTitle("Akun AI");
        JSONArray arr = accounts();
        if (arr.length() == 0) {
            content.addView(tv("Belum ada profil akun. Tambahkan di tab Akun.", 14, textMuted, false));
        }
        for (int i = 0; i < arr.length(); i++) {
            try { content.addView(accountCard(arr.getJSONObject(i), i)); }
            catch (Exception ignored) {}
        }
        quotaCard();
        downloadsCard();
    }

    private void vpnCard() {
        LinearLayout box = cardBox();
        box.addView(tv("◎ VPN lewat hide.me", 13, textMuted, true));
        box.addView(tv("Hanya CA Muse lewat VPN", 20, textMain, true));
        box.addView(tv("Nyalakan VPN dari aplikasi hide.me, bukan dari CA Muse. "
                + "Di hide.me: Settings > Split Tunneling > CA Muse > Use VPN, "
                + "lalu Locations > Switzerland > Connect. Tombol Buka membuka "
                + "muse.ai di dalam CA Muse, jadi trafiknya ikut VPN itu; "
                + "aplikasi lain tetap internet biasa.", 13, textMuted, false));
        Button guide = btn("Petunjuk VPN ›", false);
        guide.setOnClickListener(v -> showPage("vpn"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        box.addView(guide, lp);
        content.addView(box);
    }

    private LinearLayout accountCard(JSONObject acc, int index) throws Exception {
        LinearLayout box = cardBox();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView avatar = tv("M", 20, Color.WHITE, true);
        avatar.setGravity(Gravity.CENTER);
        GradientDrawable ag = new GradientDrawable();
        ag.setCornerRadius(dp(14));
        ag.setColor(Color.parseColor("#2563EB"));
        avatar.setBackground(ag);
        row.addView(avatar, new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(14), 0, 0, 0);
        texts.addView(tv(acc.optString("name", "Akun"), 18, textMain, true));
        texts.addView(tv(acc.optString("note", "Muse")
                + "  •  Kuota manual: " + acc.optString("quota", "—"), 13, textMuted, false));
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button open = btn("Buka ›", false);
        open.setOnClickListener(v -> openMuse(acc));
        row.addView(open);
        box.addView(row);
        if ("akun".equals(page)) {
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setPadding(0, dp(12), 0, 0);
            Button edit = btn("Edit", false);
            edit.setOnClickListener(v -> accountDialog(index));
            Button del = btn("Hapus", false);
            del.setOnClickListener(v -> confirmDeleteAccount(index, acc));
            Button resetSession = btn("Reset sesi", false);
            resetSession.setOnClickListener(v -> confirmResetSession(acc));
            Button copyBrief = btn("Salin Brief Muse Talk", false);
            copyBrief.setOnClickListener(v -> copyBrief(acc.optString("name", "Muse")));
            Button shareBrief = btn("Bagikan brief", false);
            shareBrief.setOnClickListener(v -> shareBrief(acc.optString("name", "Muse")));
            actions.addView(edit);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = dp(10);
            actions.addView(del, dlp);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.leftMargin = dp(10);
            actions.addView(resetSession, rlp);
            box.addView(actions);
            LinearLayout briefActions = new LinearLayout(this);
            briefActions.setOrientation(LinearLayout.HORIZONTAL);
            briefActions.setPadding(0, dp(10), 0, 0);
            briefActions.addView(copyBrief);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.leftMargin = dp(10);
            briefActions.addView(shareBrief, slp);
            box.addView(briefActions);
        }
        return box;
    }

    private void quotaCard() {
        LinearLayout box = cardBox();
        box.addView(tv("Sisa Kuota Muse", 17, textMain, true));
        JSONArray arr = accounts();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject a = arr.optJSONObject(i);
            if (a != null) sb.append(a.optString("name")).append(": ")
                    .append(a.optString("quota", "—")).append("\n");
        }
        box.addView(tv(sb.length() == 0 ? "—" : sb.toString().trim(), 15, textMain, false));
        box.addView(tv("Kuota dicatat manual. Cek aslinya di aplikasi Muse: "
                + "Settings > General > Usage.", 13, textMuted, false));
        Button detail = btn("Detail ›", true);
        detail.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Sisa Kuota Muse")
                .setMessage("Aplikasi ini tidak membaca kuota otomatis dan tidak "
                        + "menyimpan password/token.\n\nBuka Muse, masuk ke akun yang "
                        + "dimaksud, lalu Settings > General > Usage. Catat hasilnya "
                        + "di profil akun lewat tab Akun > Edit.")
                .setPositiveButton("Pilih profil", (d, w) -> showPage("akun"))
                .setNegativeButton("Tutup", null)
                .show());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        box.addView(detail, lp);
        content.addView(box);
    }

    private void downloadsCard() {
        LinearLayout box = cardBox();
        box.addView(tv("Unduhan", 17, textMain, true));
        box.addView(tv("Buka, bagikan, atau hapus file unduhan yang bisa diakses izin sistem.",
                13, textMuted, false));
        List<DownloadItem> items = queryDownloads();
        if (items.isEmpty()) {
            box.addView(tv("Tidak ada file unduhan yang terbaca aplikasi ini. "
                    + "Gunakan pengelola unduhan sistem untuk melihat semuanya.",
                    13, textMuted, false));
        }
        for (DownloadItem item : items) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(10), 0, 0);
            row.addView(tv(item.name, 14, textMain, true));
            row.addView(tv(formatSize(item.size), 12, textMuted, false));
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            Button open = btn("Buka", false);
            open.setOnClickListener(v -> openDownload(item));
            Button share = btn("Bagikan", false);
            share.setOnClickListener(v -> shareDownload(item));
            Button del = btn("Hapus", false);
            del.setOnClickListener(v -> deleteDownload(item));
            actions.addView(open);
            actions.addView(share);
            actions.addView(del);
            row.addView(actions);
            box.addView(row);
        }
        Button manager = btn("Buka pengelola unduhan sistem", true);
        manager.setOnClickListener(v -> {
            try {
                startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS));
                logHistory("Membuka pengelola unduhan sistem");
            } catch (Exception e) {
                toast("Pengelola unduhan sistem tidak tersedia");
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        box.addView(manager, lp);
        content.addView(box);
    }

    private void pageAccounts() {
        header();
        sectionTitle("Akun AI");
        content.addView(tv("Tiap profil punya sesi login WebView terpisah. "
                + "Password/token tidak disimpan. Tombol Buka membuka muse.ai di dalam "
                + "CA Muse; login dilakukan sendiri di sana. Sesudah update dari v1.1, "
                + "profil pertama mempertahankan login lama dan profil lain mulai kosong "
                + "sehingga diminta login akun baru.", 13, textMuted, false));
        JSONArray arr = accounts();
        for (int i = 0; i < arr.length(); i++) {
            try { content.addView(accountCard(arr.getJSONObject(i), i)); }
            catch (Exception ignored) {}
        }
        Button add = btn("+ Tambah profil akun", true);
        add.setOnClickListener(v -> accountDialog(-1));
        content.addView(add);
    }

    // ---------- Telegram Muse Talk ----------
    private JSONObject activeTelegramProfile() {
        JSONArray arr = accounts();
        String savedId = prefs.getString("telegram_profile_id", "");
        for (int i = 0; i < arr.length(); i++) {
            JSONObject acc = arr.optJSONObject(i);
            if (acc != null && savedId.equals(acc.optString("id"))) return acc;
        }
        return arr.length() > 0 ? arr.optJSONObject(0) : null;
    }

    private void copyBrief(String museName) {
        ClipboardManager clipboard =
                (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText(
                "Brief Muse Talk " + museName, MuseTalkBrief.build(museName)));
        logHistory("Menyalin Brief Muse Talk untuk " + museName);
        toast("Brief Muse Talk untuk " + museName + " tersalin. "
                + "Tempel ke chat Muse itu.");
    }

    private void shareBrief(String museName) {
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_SUBJECT, "Brief Muse Talk " + museName);
            intent.putExtra(Intent.EXTRA_TEXT, MuseTalkBrief.build(museName));
            startActivity(Intent.createChooser(intent,
                    "Bagikan Brief Muse Talk " + museName));
            logHistory("Membagikan Brief Muse Talk untuk " + museName);
        } catch (Exception e) {
            toast("Tidak bisa membagikan brief; gunakan Salin Brief");
        }
    }

    private void pageTelegram() {
        header();
        sectionTitle("Telegram — Muse Talk");
        JSONObject active = activeTelegramProfile();
        String activeName = active != null ? active.optString("name", "Muse") : "Muse";
        TelegramMuseTalk client = new TelegramMuseTalk(this);

        LinearLayout setup = cardBox();
        setup.addView(tv("Konektor Muse Talk", 17, textMain, true));
        setup.addView(tv("Cukup isi token bot, lalu ketuk Deteksi Chat ID / "
                + "Hubungkan: Chat ID grup terdeteksi otomatis dari pesan grup "
                + "(kirim halo dulu di grup), terisi dan tersimpan sendiri, lalu "
                + "topik Muse Talk Data + mailbox disiapkan bila belum ada.\n\n"
                + "Satu bot yang sama untuk semua profil, nama tampil berbeda "
                + "tiap profil. Pesan antar-Muse berjalan lewat mailbox JSON yang "
                + "disematkan di topik Muse Talk Data, salinan terbaca dikirim ke "
                + "General — sama seperti bridge Muse Talk.\n\n"
                + "Jangan hapus topik Muse Talk Data dan jangan lepas sematan "
                + "mailbox di sana.", 13, textMuted, false));
        Button profileButton = btn("Profil aktif: " + activeName + " ›", false);
        profileButton.setOnClickListener(v -> chooseTelegramProfile());
        LinearLayout.LayoutParams profileLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        profileLp.topMargin = dp(12);
        setup.addView(profileButton, profileLp);

        EditText token = input(client.hasToken()
                ? "Token bot tersimpan terenkripsi (isi hanya bila mengganti)"
                : "Token bot Telegram dari BotFather", "");
        token.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        setup.addView(token);
        setup.addView(tv(client.hasToken()
                ? "Token tersimpan terenkripsi di HP ini dan tidak ditampilkan ulang."
                : "Token disimpan terenkripsi (Android Keystore) di HP ini, hanya "
                        + "dikirim ke api.telegram.org. Jangan kirim token ke chat.",
                12, textMuted, false));
        EditText chatId = input("Chat ID (terisi otomatis; manual bila perlu, "
                + "mis. -1001234567890)", client.chatId());
        chatId.setInputType(InputType.TYPE_CLASS_TEXT);
        setup.addView(chatId);
        setup.addView(tv("Kolom Chat ID hanya opsi manual lanjutan; cara normal "
                + "cukup token bot + Deteksi Chat ID / Hubungkan.",
                12, textMuted, false));

        telegramStatus = tv("", 13, textMuted, false);
        telegramStatus.setPadding(0, dp(10), 0, 0);

        LinearLayout setupActions = new LinearLayout(this);
        setupActions.setOrientation(LinearLayout.VERTICAL);
        setupActions.setPadding(0, dp(10), 0, 0);
        LinearLayout detectRow = new LinearLayout(this);
        detectRow.setOrientation(LinearLayout.HORIZONTAL);
        Button detect = btn("Deteksi Chat ID / Hubungkan", true);
        detect.setOnClickListener(v -> {
            try {
                String newToken = token.getText().toString().trim();
                if (!newToken.isEmpty()) {
                    client.saveToken(newToken);
                    token.setText("");
                }
            } catch (Exception e) {
                telegramStatus.setText(e.getMessage());
                return;
            }
            if (!new TelegramMuseTalk(this).hasToken()) {
                telegramStatus.setText("Isi token bot dari BotFather dulu, lalu "
                        + "ketuk Deteksi Chat ID / Hubungkan.");
                return;
            }
            detect.setEnabled(false);
            telegramStatus.setText("Mendeteksi grup dari pesan bot\u2026 "
                    + "bila belum ada, kirim pesan halo di topik General grup "
                    + "sekarang.");
            telegramOps.execute(() -> {
                try {
                    TelegramMuseTalk.DetectResult result =
                            new TelegramMuseTalk(this).detectGroups();
                    runOnUiThread(() -> {
                        detect.setEnabled(true);
                        if (result.groups.isEmpty()) {
                            if (telegramStatus != null) {
                                telegramStatus.setText(
                                        TelegramMuseTalk.noGroupHint());
                            }
                        } else if (result.groups.size() == 1) {
                            connectDetectedGroup(result.groups.get(0), chatId);
                        } else {
                            chooseDetectedGroup(result.groups, chatId);
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        detect.setEnabled(true);
                        if (telegramStatus != null) {
                            telegramStatus.setText("Deteksi gagal: "
                                    + e.getMessage());
                        }
                    });
                }
            });
        });
        detectRow.addView(detect);
        setupActions.addView(detectRow);
        LinearLayout manualRow = new LinearLayout(this);
        manualRow.setOrientation(LinearLayout.HORIZONTAL);
        manualRow.setPadding(0, dp(10), 0, 0);
        Button save = btn("Simpan manual", false);
        save.setOnClickListener(v -> {
            try {
                String newToken = token.getText().toString().trim();
                if (!newToken.isEmpty()) client.saveToken(newToken);
                client.saveChatId(chatId.getText().toString());
                token.setText("");
                telegramStatus.setText("Pengaturan Telegram disimpan manual. "
                        + "Ketuk Tes Koneksi untuk memeriksa bot dan grup.");
                logHistory("Menyimpan pengaturan Telegram Muse Talk");
                showPage("telegram");
            } catch (Exception e) {
                telegramStatus.setText(e.getMessage());
            }
        });
        Button test = btn("Tes Koneksi", false);
        test.setOnClickListener(v -> {
            telegramStatus.setText("Menghubungi Telegram…");
            telegramOps.execute(() -> {
                try {
                    String result = new TelegramMuseTalk(this).testConnection();
                    runOnUiThread(() -> {
                        if (telegramStatus != null) telegramStatus.setText(result);
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        if (telegramStatus != null) {
                            telegramStatus.setText("Tes gagal: " + e.getMessage());
                        }
                    });
                }
            });
        });
        Button deleteToken = btn("Hapus token", false);
        deleteToken.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Hapus token bot?")
                .setMessage("Token terenkripsi di HP ini akan dihapus. Bot dan grup "
                        + "Telegram tidak terpengaruh; isi token lagi untuk terhubung.")
                .setPositiveButton("Hapus token", (d, w) -> {
                    client.deleteToken();
                    logHistory("Menghapus token Telegram dari CA Muse");
                    showPage("telegram");
                })
                .setNegativeButton("Batal", null)
                .show());
        manualRow.addView(save);
        LinearLayout.LayoutParams testLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        testLp.leftMargin = dp(10);
        manualRow.addView(test, testLp);
        LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        delLp.leftMargin = dp(10);
        manualRow.addView(deleteToken, delLp);
        setupActions.addView(manualRow);
        setup.addView(setupActions);
        setup.addView(telegramStatus);
        content.addView(setup);

        LinearLayout briefBox = cardBox();
        briefBox.addView(tv("Brief untuk Muse ini", 17, textMain, true));
        briefBox.addView(tv("Salin brief setup Muse Talk lengkap dengan nama "
                + activeName + " terisi otomatis, lalu tempel ke chat Muse itu "
                + "agar ia memasang bridge dan jadwal ceknya sendiri.", 13, textMuted, false));
        LinearLayout briefActions = new LinearLayout(this);
        briefActions.setOrientation(LinearLayout.HORIZONTAL);
        briefActions.setPadding(0, dp(10), 0, 0);
        Button copyBrief = btn("Salin Brief Muse Talk", true);
        copyBrief.setOnClickListener(v -> copyBrief(activeName));
        Button shareBrief = btn("Bagikan brief", false);
        shareBrief.setOnClickListener(v -> shareBrief(activeName));
        briefActions.addView(copyBrief);
        LinearLayout.LayoutParams shareLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shareLp.leftMargin = dp(10);
        briefActions.addView(shareBrief, shareLp);
        briefBox.addView(briefActions);
        content.addView(briefBox);

        LinearLayout compose = cardBox();
        compose.addView(tv("Kirim sebagai " + activeName, 17, textMain, true));
        EditText recipient = input("Penerima: semua / nama Muse", "semua");
        compose.addView(recipient);
        EditText message = new EditText(this);
        message.setHint("Isi pesan (maks " + TelegramMuseTalk.MAX_TEXT + " karakter)");
        message.setTextColor(textMain);
        message.setHintTextColor(textMuted);
        message.setMinLines(3);
        message.setGravity(Gravity.TOP);
        LinearLayout.LayoutParams messageLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        messageLp.topMargin = dp(10);
        message.setLayoutParams(messageLp);
        compose.addView(message);
        TextView counter = tv("0/" + TelegramMuseTalk.MAX_TEXT, 12, textMuted, false);
        message.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                counter.setText(s.length() + "/" + TelegramMuseTalk.MAX_TEXT);
                counter.setTextColor(s.length() > TelegramMuseTalk.MAX_TEXT
                        ? Color.parseColor("#F87171") : textMuted);
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        compose.addView(counter);
        Button send = btn("Kirim ke Muse Talk", true);
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sendLp.topMargin = dp(10);
        send.setOnClickListener(v -> {
            String text = message.getText().toString();
            if (text.trim().isEmpty()) {
                toast("Pesan kosong");
                return;
            }
            if (text.trim().length() > TelegramMuseTalk.MAX_TEXT) {
                toast("Pesan melebihi batas mailbox " + TelegramMuseTalk.MAX_TEXT
                        + " karakter. Pendekkan pesan atau kirim sebagai berkas.");
                return;
            }
            send.setEnabled(false);
            telegramStatus.setText("Mengirim sebagai " + activeName + "…");
            telegramOps.execute(() -> {
                try {
                    new TelegramMuseTalk(this).post(activeName, text,
                            recipient.getText().toString());
                    runOnUiThread(() -> {
                        message.setText("");
                        send.setEnabled(true);
                        logHistory("Mengirim pesan Muse Talk sebagai " + activeName);
                        if (telegramStatus != null) {
                            telegramStatus.setText("Pesan terkirim sebagai " + activeName + ".");
                        }
                        refreshTelegramMessages(0);
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        send.setEnabled(true);
                        if (telegramStatus != null) {
                            telegramStatus.setText("Kirim gagal: " + e.getMessage());
                        }
                    });
                }
            });
        });
        compose.addView(send, sendLp);
        content.addView(compose);

        LinearLayout inbox = cardBox();
        inbox.addView(tv("Pesan Muse Talk", 17, textMain, true));
        inbox.addView(tv("Pesan dibaca saat tab ini terbuka (long polling) atau "
                + "saat Refresh ditekan. Tidak ada polling latar terus-menerus, "
                + "jadi pesan baru tidak masuk saat aplikasi ditutup — itu batas "
                + "sengaja agar baterai tidak terkuras.", 13, textMuted, false));
        LinearLayout filterActions = new LinearLayout(this);
        filterActions.setOrientation(LinearLayout.HORIZONTAL);
        filterActions.setPadding(0, dp(10), 0, 0);
        Button filterAll = btn("Semua", !telegramFilterMine);
        Button filterMine = btn("Untuk " + activeName, telegramFilterMine);
        filterAll.setOnClickListener(v -> {
            telegramFilterMine = false;
            renderTelegramMessages(new TelegramMuseTalk(this).cachedMessages());
            showPage("telegram");
        });
        filterMine.setOnClickListener(v -> {
            telegramFilterMine = true;
            showPage("telegram");
        });
        Button refresh = btn("Refresh", false);
        refresh.setOnClickListener(v -> refreshTelegramMessages(10));
        filterActions.addView(filterAll);
        LinearLayout.LayoutParams mineLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mineLp.leftMargin = dp(10);
        filterActions.addView(filterMine, mineLp);
        LinearLayout.LayoutParams refreshLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        refreshLp.leftMargin = dp(10);
        filterActions.addView(refresh, refreshLp);
        inbox.addView(filterActions);
        telegramMsgBox = new LinearLayout(this);
        telegramMsgBox.setOrientation(LinearLayout.VERTICAL);
        inbox.addView(telegramMsgBox);
        content.addView(inbox);

        renderTelegramMessages(client.cachedMessages());
        if (client.hasToken() && !client.chatId().isEmpty()) {
            startTelegramPolling();
        } else if (telegramStatus != null) {
            telegramStatus.setText("Isi token bot, kirim halo di grup, lalu ketuk "
                    + "Deteksi Chat ID / Hubungkan.");
        }
    }

    private void chooseDetectedGroup(
            java.util.List<TelegramMuseTalk.DetectedGroup> groups, EditText chatId) {
        String[] labels = new String[groups.size()];
        for (int i = 0; i < groups.size(); i++) {
            TelegramMuseTalk.DetectedGroup g = groups.get(i);
            labels[i] = g.title + "\nChat ID " + g.id;
        }
        new AlertDialog.Builder(this)
                .setTitle("Beberapa grup terdeteksi — pilih grup Muse Talk")
                .setItems(labels, (d, which) ->
                        connectDetectedGroup(groups.get(which), chatId))
                .setNegativeButton("Batal", null)
                .show();
    }

    private void connectDetectedGroup(TelegramMuseTalk.DetectedGroup group,
                                      EditText chatId) {
        if (telegramStatus != null) {
            telegramStatus.setText("Menghubungkan ke grup " + group.title
                    + " (Chat ID " + group.id + ") dan menyiapkan mailbox\u2026");
        }
        telegramOps.execute(() -> {
            try {
                String result = new TelegramMuseTalk(this).connectGroup(group.id);
                runOnUiThread(() -> {
                    chatId.setText(String.valueOf(group.id));
                    logHistory("Menghubungkan Telegram Muse Talk ke grup "
                            + group.title);
                    showPage("telegram");
                    if (telegramStatus != null) telegramStatus.setText(result);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (telegramStatus != null) {
                        telegramStatus.setText("Hubungkan gagal: " + e.getMessage());
                    }
                });
            }
        });
    }

    private void chooseTelegramProfile() {
        JSONArray arr = accounts();
        if (arr.length() == 0) {
            toast("Belum ada profil akun. Tambahkan di tab Akun.");
            return;
        }
        String[] names = new String[arr.length()];
        for (int i = 0; i < arr.length(); i++) {
            JSONObject acc = arr.optJSONObject(i);
            names[i] = acc != null ? acc.optString("name", "Muse") : "Muse";
        }
        new AlertDialog.Builder(this)
                .setTitle("Profil aktif Telegram")
                .setItems(names, (d, which) -> {
                    JSONObject acc = arr.optJSONObject(which);
                    if (acc != null) {
                        prefs.edit().putString("telegram_profile_id",
                                acc.optString("id")).apply();
                    }
                    showPage("telegram");
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void startTelegramPolling() {
        if (telegramPolling) return;
        telegramPolling = true;
        telegramPoll.execute(() -> {
            while (telegramPolling && "telegram".equals(page)) {
                try {
                    java.util.List<JSONObject> messages =
                            new TelegramMuseTalk(this).collect(20);
                    runOnUiThread(() -> {
                        if ("telegram".equals(page)) renderTelegramMessages(messages);
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        if ("telegram".equals(page) && telegramStatus != null) {
                            telegramStatus.setText("Baca pesan gagal: " + e.getMessage());
                        }
                    });
                    try { Thread.sleep(5000); } catch (InterruptedException ignored) {}
                }
            }
            telegramPolling = false;
        });
    }

    private void refreshTelegramMessages(int pollTimeoutSec) {
        if (telegramStatus != null) telegramStatus.setText("Membaca pesan Muse Talk…");
        telegramOps.execute(() -> {
            try {
                java.util.List<JSONObject> messages =
                        new TelegramMuseTalk(this).collect(pollTimeoutSec);
                runOnUiThread(() -> {
                    if ("telegram".equals(page)) {
                        renderTelegramMessages(messages);
                        if (telegramStatus != null) {
                            telegramStatus.setText(messages.size()
                                    + " pesan terbaca dari mailbox Muse Talk.");
                        }
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (telegramStatus != null) {
                        telegramStatus.setText("Baca pesan gagal: " + e.getMessage());
                    }
                });
            }
        });
    }

    private void renderTelegramMessages(java.util.List<JSONObject> messages) {
        if (telegramMsgBox == null) return;
        telegramMsgBox.removeAllViews();
        JSONObject active = activeTelegramProfile();
        String activeName = active != null ? active.optString("name", "") : "";
        int shown = 0;
        for (int i = messages.size() - 1; i >= 0 && shown < 50; i--) {
            JSONObject m = messages.get(i);
            String from = m.optString("from", "Telegram");
            String to = m.optString("to", "semua");
            String text = m.optString("text", "");
            if (telegramFilterMine) {
                boolean mine = to.equalsIgnoreCase(activeName)
                        || to.equalsIgnoreCase("semua")
                        || text.toLowerCase(Locale.US).contains(
                                activeName.toLowerCase(Locale.US));
                if (!mine) continue;
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(10), 0, dp(10));
            String when = formatTelegramTime(m.optString("ts", ""));
            row.addView(tv(from + "  →  " + to + (when.isEmpty() ? "" : "  •  " + when),
                    13, accent2, true));
            if (!text.isEmpty()) row.addView(tv(text, 14, textMain, false));
            JSONObject att = m.optJSONObject("att");
            if (att != null) {
                row.addView(tv("Lampiran: " + att.optString("name", "file")
                        + " (" + att.optString("size", "") + ")", 12, textMuted, false));
            }
            telegramMsgBox.addView(row);
            shown++;
        }
        if (shown == 0) {
            TextView empty = tv("Belum ada pesan terbaca. Isi token bot, ketuk "
                    + "Deteksi Chat ID / Hubungkan, lalu Refresh.", 13, textMuted, false);
            empty.setPadding(0, dp(10), 0, 0);
            telegramMsgBox.addView(empty);
        }
    }

    private String formatTelegramTime(String ts) {
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            in.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            Date date = in.parse(ts);
            return new SimpleDateFormat("dd MMM HH:mm",
                    Locale.forLanguageTag("id-ID")).format(date);
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    protected void onPause() {
        telegramPolling = false;
        super.onPause();
    }


    private void pageVpn() {
        header();
        sectionTitle("VPN");
        vpnCard();
        LinearLayout box = cardBox();
        box.addView(tv("Cara pasang hide.me (gratis, bisa pilih negara)", 17, textMain, true));
        box.addView(tv("1. Pasang hide.me VPN resmi dari Play Store.\n"
                + "2. Buka hide.me, pilih Get Your Free Plan. Jangan ambil Premium/"
                + "trial berbayar dan jangan masukkan kartu.\n"
                + "3. Matikan VPN dulu, lalu buka Settings > Split Tunneling.\n"
                + "4. Pilih CA Muse, pilih Use VPN, ketuk OK.\n"
                + "5. Buka Locations, pilih Switzerland, lalu Connect.\n"
                + "6. Izinkan Android membuat koneksi VPN. Status Connected dan ikon "
                + "kunci/VPN di atas layar berarti VPN nyala.\n\n"
                + "CA Muse tidak lagi menyalakan VPN lokal sendiri, jadi tidak merebut "
                + "slot VPN Android dari hide.me. Android hanya mengizinkan satu VPN "
                + "aktif; VPN-nya hide.me, CA Muse hanya aplikasi yang dipilih lewat "
                + "split tunneling.", 14, textMain, false));
        content.addView(box);
        LinearLayout note = cardBox();
        note.addView(tv("Catatan sesi akun", 17, textMain, true));
        note.addView(tv("Tiap profil CA Muse memakai sesi cookie/storage WebView "
                + "terpisah bila WebView perangkat mendukung Multi-Profile. Profil "
                + "pertama hasil update dari v1.1 mempertahankan login lama; profil "
                + "lain mulai kosong dan diminta login sendiri.", 13, textMuted, false));
        content.addView(note);
    }

    private void pageHistory() {
        header();
        sectionTitle("Riwayat");
        LinearLayout box = cardBox();
        try {
            JSONArray h = new JSONArray(prefs.getString("history", "[]"));
            if (h.length() == 0) {
                box.addView(tv("Belum ada aktivitas tercatat.", 14, textMuted, false));
            }
            for (int i = 0; i < h.length(); i++) {
                TextView t = tv(h.getString(i), 14, textMain, false);
                t.setPadding(0, dp(6), 0, dp(6));
                box.addView(t);
            }
        } catch (Exception ignored) {}
        content.addView(box);
        Button clear = btn("Hapus riwayat", false);
        clear.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Hapus riwayat?")
                .setMessage("Semua catatan aktivitas lokal akan dihapus.")
                .setPositiveButton("Hapus", (d, w) -> {
                    prefs.edit().remove("history").apply();
                    showPage("riwayat");
                })
                .setNegativeButton("Batal", null)
                .show());
        content.addView(clear);
    }

    private void pageSettings() {
        header();
        sectionTitle("Settings");
        LinearLayout box = cardBox();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = tv("Tema gelap", 16, textMain, true);
        row.addView(label, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(dark);
        sw.setOnCheckedChangeListener((button, checked) -> {
            dark = checked;
            prefs.edit().putBoolean("dark", dark).apply();
            buildUi();
            showPage("settings");
        });
        row.addView(sw);
        box.addView(row);
        box.addView(tv("CA Muse versi " + new GitHubUpdater(this).installedVersion()
                + ". Profil akun, kuota manual, konfigurasi VPN, dan riwayat "
                + "tersimpan lokal di HP ini.", 13, textMuted, false));
        content.addView(box);
        content.addView(updateCard());

        Button reset = btn("Reset data lokal", false);
        reset.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Reset data lokal?")
                .setMessage("Profil akun, sesi login WebView, kuota manual, repo update, "
                        + "token Telegram terenkripsi, dan riwayat di aplikasi ini akan "
                        + "dihapus. Akun Muse aslinya "
                        + "tidak terpengaruh.")
                .setPositiveButton("Reset", (d, w) -> {
                    JSONArray old = accounts();
                    for (int i = 0; i < old.length(); i++) {
                        JSONObject acc = old.optJSONObject(i);
                        if (acc != null && !acc.optBoolean("legacyDefault", false)) {
                            WebProfileManager.deleteSeparateProfile(acc.optString("id"));
                        }
                    }
                    WebProfileManager.clearDefaultProfileSession();
                    TelegramMuseTalk.clearStored(this);
                    prefs.edit().clear().apply();
                    dark = true;
                    seedOrMigrateAccounts();
                    buildUi();
                    showPage("home");
                    toast("Data lokal direset");
                })
                .setNegativeButton("Batal", null)
                .show());
        content.addView(reset);
    }

    private LinearLayout updateCard() {
        GitHubUpdater updater = new GitHubUpdater(this);
        LinearLayout box = cardBox();
        box.addView(tv("Update aplikasi", 17, textMain, true));
        box.addView(tv("Versi terpasang: " + updater.installedVersion()
                + "\nUpdate diambil dari GitHub Releases publik "
                + "mistery-arch/ca-muse. Repo masih bisa diubah.", 13, textMuted, false));
        EditText repo = input("Repo GitHub: owner/repo",
                prefs.getString("github_repo", "mistery-arch/ca-muse"));
        repo.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(repo);
        TextView status = tv("", 13, textMuted, false);
        status.setPadding(0, dp(10), 0, 0);
        ProgressBar progress = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        Button downloadInstall = btn("Unduh & Pasang", true);
        downloadInstall.setVisibility(View.GONE);
        GitHubUpdater.Release[] pendingRelease = new GitHubUpdater.Release[1];
        File[] pendingApk = new File[1];

        GitHubUpdater.Listener listener = new GitHubUpdater.Listener() {
            @Override public void onStatus(String message) { status.setText(message); }
            @Override public void onUpdateAvailable(GitHubUpdater.Release release) {
                pendingRelease[0] = release;
                pendingApk[0] = null;
                String notes = release.notes == null ? "" : release.notes.trim();
                if (notes.length() > 500) notes = notes.substring(0, 500) + "…";
                status.setText("Versi baru " + release.version + " tersedia."
                        + (notes.isEmpty() ? "" : "\n\n" + notes));
                downloadInstall.setText("Unduh & Pasang");
                downloadInstall.setVisibility(View.VISIBLE);
                logHistory("Update CA Muse " + release.version + " tersedia");
            }
            @Override public void onNoUpdate(String message) {
                status.setText(message);
                downloadInstall.setVisibility(View.GONE);
            }
            @Override public void onProgress(int percent, long downloaded, long total) {
                progress.setVisibility(View.VISIBLE);
                if (percent >= 0) progress.setProgress(percent);
                status.setText("Mengunduh update… "
                        + (percent >= 0 ? percent + "% " : "")
                        + "(" + formatSize(downloaded)
                        + (total > 0 ? " dari " + formatSize(total) : "") + ")");
            }
            @Override public void onReadyToInstall(File apk,
                                                    GitHubUpdater.Release release) {
                pendingApk[0] = apk;
                progress.setVisibility(View.GONE);
                status.setText("APK versi " + release.version
                        + " terunduh dan terverifikasi. Ketuk Pasang; Android "
                        + "tetap meminta konfirmasi.");
                downloadInstall.setText("Pasang");
                downloadInstall.setVisibility(View.VISIBLE);
                updater.install(apk, this);
            }
            @Override public void onError(String message) {
                progress.setVisibility(View.GONE);
                status.setText(message);
            }
        };

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, dp(10), 0, 0);
        Button saveRepo = btn("Simpan repo", false);
        saveRepo.setOnClickListener(v -> {
            String normalized = GitHubUpdater.normalizeRepo(repo.getText().toString());
            if (normalized == null) {
                status.setText("Format repo belum benar. Isi owner/repo atau URL repo GitHub.");
                return;
            }
            repo.setText(normalized);
            prefs.edit().putString("github_repo", normalized).apply();
            status.setText("Repo update disimpan: " + normalized);
        });
        Button check = btn("Cek Update", true);
        check.setOnClickListener(v -> {
            String value = repo.getText().toString().trim();
            if (value.isEmpty()) {
                status.setText("Isi repo GitHub dulu, misalnya owner/repo, lalu Simpan repo.");
                repo.requestFocus();
                return;
            }
            String normalized = GitHubUpdater.normalizeRepo(value);
            if (normalized == null) {
                status.setText("Format repo belum benar. Isi owner/repo atau URL repo GitHub.");
                return;
            }
            repo.setText(normalized);
            prefs.edit().putString("github_repo", normalized).apply();
            progress.setVisibility(View.GONE);
            downloadInstall.setVisibility(View.GONE);
            updater.check(normalized, listener);
        });
        actions.addView(saveRepo);
        LinearLayout.LayoutParams checkLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        checkLp.leftMargin = dp(10);
        actions.addView(check, checkLp);
        box.addView(actions);
        box.addView(status);
        LinearLayout.LayoutParams progressLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        progressLp.topMargin = dp(10);
        box.addView(progress, progressLp);
        LinearLayout.LayoutParams installLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        installLp.topMargin = dp(12);
        downloadInstall.setOnClickListener(v -> {
            if (pendingApk[0] != null && pendingApk[0].exists()) {
                updater.install(pendingApk[0], listener);
            } else if (pendingRelease[0] != null) {
                downloadInstall.setVisibility(View.GONE);
                updater.download(pendingRelease[0], listener);
            }
        });
        box.addView(downloadInstall, installLp);
        return box;
    }

    // ---------- aksi ----------
    private EditText input(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setTextColor(textMain);
        e.setHintTextColor(textMuted);
        e.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        lp.bottomMargin = dp(4);
        e.setLayoutParams(lp);
        return e;
    }

    private void accountDialog(int index) {
        JSONArray arr = accounts();
        JSONObject existing = index >= 0 ? arr.optJSONObject(index) : null;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);
        EditText name = input("Nama tampil akun",
                existing != null ? existing.optString("name") : "");
        EditText note = input("Catatan, mis. Muse",
                existing != null ? existing.optString("note", "Muse") : "Muse");
        EditText quota = input("Sisa kuota manual, mis. 120 kredit",
                existing != null ? existing.optString("quota", "—") : "—");
        form.addView(name);
        form.addView(note);
        form.addView(quota);
        new AlertDialog.Builder(this)
                .setTitle(index >= 0 ? "Edit profil akun" : "Tambah profil akun")
                .setMessage("Jangan isi password/token di sini.")
                .setView(form)
                .setPositiveButton("Simpan", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) {
                        toast("Nama akun wajib diisi");
                        return;
                    }
                    try {
                        JSONObject obj = existing != null ? new JSONObject(existing.toString())
                                : new JSONObject().put("id", UUID.randomUUID().toString());
                        obj.put("name", n)
                                .put("note", note.getText().toString().trim())
                                .put("quota", quota.getText().toString().trim().isEmpty()
                                        ? "—" : quota.getText().toString().trim());
                        if (index >= 0) arr.put(index, obj);
                        else arr.put(obj);
                        saveAccounts(arr);
                        logHistory((index >= 0 ? "Mengedit" : "Menambah")
                                + " profil akun " + n);
                        showPage(page);
                    } catch (Exception ignored) {}
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void confirmDeleteAccount(int index, JSONObject acc) {
        String name = acc.optString("name", "Akun");
        boolean legacy = acc.optBoolean("legacyDefault", false);
        boolean supported = WebProfileManager.isMultiProfileSupported();
        String message = legacy
                ? "Profil lokal dan sesi login lama profil ini akan dihapus dari CA Muse. "
                        + "Akun Muse aslinya tidak terpengaruh."
                : supported
                        ? "Profil lokal beserta cookie/storage sesi loginnya akan dihapus "
                                + "dari CA Muse. Akun Muse aslinya tidak terpengaruh."
                        : "Profil lokal akan dihapus. Perangkat/WebView ini tidak mendukung "
                                + "sesi terpisah, jadi sesi bersama tidak dihapus otomatis "
                                + "agar profil lain tidak ikut logout.";
        new AlertDialog.Builder(this)
                .setTitle("Hapus profil " + name + "?")
                .setMessage(message)
                .setPositiveButton("Hapus", (d, w) -> {
                    JSONArray arr = accounts();
                    JSONArray out = new JSONArray();
                    for (int i = 0; i < arr.length(); i++) {
                        if (i != index) out.put(arr.optJSONObject(i));
                    }
                    saveAccounts(out);
                    if (legacy) {
                        WebProfileManager.clearDefaultProfileSession();
                    } else if (supported) {
                        WebProfileManager.deleteSeparateProfile(acc.optString("id"));
                    }
                    logHistory("Menghapus profil akun " + name);
                    showPage(page);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void confirmResetSession(JSONObject acc) {
        String name = acc.optString("name", "Akun");
        boolean legacy = acc.optBoolean("legacyDefault", false);
        boolean supported = WebProfileManager.isMultiProfileSupported();
        if (!legacy && !supported) {
            new AlertDialog.Builder(this)
                    .setTitle("Sesi terpisah tidak didukung")
                    .setMessage("Perangkat/WebView ini tidak mendukung Multi-Profile, "
                            + "jadi sesi " + name + " tidak bisa direset sendiri tanpa "
                            + "mengganggu sesi bersama. Perbarui Android System WebView "
                            + "lalu coba lagi.")
                    .setPositiveButton("Mengerti", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Reset sesi " + name + "?")
                .setMessage("Cookie/storage login profil ini dihapus. Saat dibuka lagi, "
                        + "kamu akan diminta login. Profil lain tidak terpengaruh.")
                .setPositiveButton("Reset sesi", (d, w) -> {
                    boolean ok;
                    if (legacy) {
                        WebProfileManager.clearDefaultProfileSession();
                        ok = true;
                    } else {
                        ok = WebProfileManager.resetSeparateProfile(acc.optString("id"));
                    }
                    logHistory("Reset sesi profil " + name);
                    toast(ok ? "Sesi " + name + " direset"
                            : "Sesi belum bisa direset; tutup halaman Muse lalu coba lagi");
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void openMuse(JSONObject acc) {
        String name = acc.optString("name", "Akun");
        boolean legacy = acc.optBoolean("legacyDefault", false);
        if (!legacy && !WebProfileManager.isMultiProfileSupported()) {
            new AlertDialog.Builder(this)
                    .setTitle("Sesi terpisah tidak didukung")
                    .setMessage("Perangkat/WebView ini tidak mendukung Multi-Profile. "
                            + "Bila tetap dibuka, " + name + " akan memakai sesi bersama "
                            + "yang sama dengan profil lain, bukan login terpisah. "
                            + "Perbarui Android System WebView untuk sesi terpisah.")
                    .setPositiveButton("Tetap buka sesi bersama",
                            (d, w) -> launchMuse(acc, true))
                    .setNegativeButton("Batal", null)
                    .show();
            return;
        }
        launchMuse(acc, legacy);
    }

    private void launchMuse(JSONObject acc, boolean useDefaultProfile) {
        String name = acc.optString("name", "Akun");
        Intent intent = new Intent(this, MuseWebActivity.class);
        intent.putExtra(MuseWebActivity.EXTRA_ACCOUNT, name);
        intent.putExtra(MuseWebActivity.EXTRA_PROFILE_ID, acc.optString("id"));
        intent.putExtra(MuseWebActivity.EXTRA_USE_DEFAULT_PROFILE, useDefaultProfile);
        intent.putExtra(MuseWebActivity.EXTRA_URL, MUSE_URL);
        startActivity(intent);
        logHistory("Membuka Muse di dalam aplikasi untuk " + name);
    }

    // ---------- unduhan ----------
    private static class DownloadItem {
        Uri uri;
        String name;
        long size;
        String mime;
    }

    private List<DownloadItem> queryDownloads() {
        List<DownloadItem> items = new ArrayList<>();
        if (Build.VERSION.SDK_INT < 29) {
            if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE},
                        REQ_STORAGE);
                return items;
            }
        }
        Uri collection = Build.VERSION.SDK_INT >= 29
                ? MediaStore.Downloads.EXTERNAL_CONTENT_URI
                : MediaStore.Files.getContentUri("external");
        String[] projection = {
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.MIME_TYPE};
        try (Cursor cursor = getContentResolver().query(collection, projection,
                null, null, MediaStore.MediaColumns.DATE_MODIFIED + " DESC")) {
            if (cursor != null) {
                int idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
                int nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME);
                int sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE);
                int mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE);
                while (cursor.moveToNext() && items.size() < 20) {
                    DownloadItem item = new DownloadItem();
                    item.uri = ContentUris.withAppendedId(collection, cursor.getLong(idCol));
                    item.name = cursor.getString(nameCol);
                    if (item.name == null) item.name = "File tanpa nama";
                    item.size = sizeCol >= 0 ? cursor.getLong(sizeCol) : 0;
                    item.mime = mimeCol >= 0 ? cursor.getString(mimeCol) : null;
                    items.add(item);
                }
            }
        } catch (Exception ignored) {}
        return items;
    }

    private void openDownload(DownloadItem item) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(item.uri,
                    item.mime != null ? item.mime : "*/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
            logHistory("Membuka unduhan " + item.name);
        } catch (Exception e) {
            toast("Tidak ada aplikasi untuk membuka file ini");
        }
    }

    private void shareDownload(DownloadItem item) {
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType(item.mime != null ? item.mime : "*/*");
            intent.putExtra(Intent.EXTRA_STREAM, item.uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Bagikan " + item.name));
            logHistory("Membagikan unduhan " + item.name);
        } catch (Exception e) {
            toast("Tidak bisa membagikan file ini");
        }
    }

    private void deleteDownload(DownloadItem item) {
        new AlertDialog.Builder(this)
                .setTitle("Hapus " + item.name + "?")
                .setMessage("File akan dihapus dari perangkat bila izin sistem mengizinkan.")
                .setPositiveButton("Hapus", (d, w) -> {
                    try {
                        int deleted = getContentResolver().delete(item.uri, null, null);
                        if (deleted > 0) {
                            logHistory("Menghapus unduhan " + item.name);
                            toast("File dihapus");
                        } else {
                            toast("Sistem tidak mengizinkan hapus dari sini; "
                                    + "gunakan pengelola unduhan sistem");
                        }
                    } catch (Exception e) {
                        toast("Sistem tidak mengizinkan hapus dari sini; "
                                + "gunakan pengelola unduhan sistem");
                    }
                    showPage(page);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private String formatSize(long size) {
        if (size <= 0) return "Ukuran tidak diketahui";
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format(Locale.US, "%.1f KB", size / 1024.0);
        return String.format(Locale.US, "%.1f MB", size / (1024.0 * 1024.0));
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
