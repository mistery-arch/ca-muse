package id.camuse.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;

/**
 * Klien Android yang kompatibel dengan protokol Muse Talk Telegram.
 *
 * Satu bot yang sama dipakai aplikasi Muse Talk dan semua Muse. Bot tidak
 * menerima pesannya sendiri dan tidak melihat pesan bot lain lewat
 * getUpdates, jadi pesan antar-Muse berjalan lewat mailbox JSON yang
 * disematkan (pin) di topik forum "Muse Talk Data", persis seperti
 * bridge-telegram.py. Salinan yang terbaca manusia dikirim ke General.
 * Pesan manusia diterima lewat getUpdates lalu dicerminkan ke mailbox.
 *
 * Token bot disimpan terenkripsi AES-GCM dengan kunci Android Keystore,
 * hanya dikirim ke https://api.telegram.org, dan tidak pernah ditulis ke
 * log/riwayat. Nama tampil berbeda per profil CA Muse.
 */
public class TelegramMuseTalk {
    public static final String MAILBOX_HEADER = "MUSE-TALK-MAILBOX v1";
    public static final String DATA_TOPIC = "Muse Talk Data";
    public static final int MAX_TEXT = 2400;
    private static final int MAILBOX_LIMIT = 3900;

    private static final String PREFS = "ca_muse";
    private static final String KEY_ALIAS = "ca_muse_telegram_token";
    private static final String PREF_TOKEN_IV = "telegram_token_iv";
    private static final String PREF_TOKEN_CT = "telegram_token_ct";
    public static final String PREF_CHAT_ID = "telegram_chat_id";
    private static final String PREF_OFFSET = "telegram_offset";
    private static final String PREF_CACHE = "telegram_cache";

    private final Context context;
    private final SharedPreferences prefs;
    private final Object mailboxLock = new Object();

    private String chatIdRaw;
    private long mailboxMsgId = 0;
    private long mailboxThreadId = 0;
    private long dataTopicId = 0;
    private boolean topicChecked = false;
    private long topicRetryAfterMs = 0;

    public TelegramMuseTalk(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.chatIdRaw = prefs.getString(PREF_CHAT_ID, "").trim();
    }

    // ---------- penyimpanan token terenkripsi ----------

    public boolean hasToken() {
        return prefs.contains(PREF_TOKEN_CT) && prefs.contains(PREF_TOKEN_IV);
    }

    public void saveToken(String token) throws Exception {
        String clean = token == null ? "" : token.trim();
        if (clean.isEmpty()) throw new Exception("Token bot kosong.");
        if (clean.matches(".*[ \\t\\r\\n/?#].*")) {
            throw new Exception("Token bot tidak valid (ada spasi/karakter terlarang).");
        }
        SecretKey key = getOrCreateKey();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        byte[] iv = cipher.getIV();
        byte[] ct = cipher.doFinal(clean.getBytes(StandardCharsets.UTF_8));
        prefs.edit()
                .putString(PREF_TOKEN_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .putString(PREF_TOKEN_CT, Base64.encodeToString(ct, Base64.NO_WRAP))
                .apply();
    }

    private String loadToken() throws Exception {
        if (!hasToken()) {
            throw new Exception("Token bot belum diisi. Isi token bot Muse Talk "
                    + "di tab Telegram lalu Simpan.");
        }
        byte[] iv = Base64.decode(prefs.getString(PREF_TOKEN_IV, ""), Base64.NO_WRAP);
        byte[] ct = Base64.decode(prefs.getString(PREF_TOKEN_CT, ""), Base64.NO_WRAP);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(128, iv));
        return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY_ALIAS, null)).getSecretKey();
        }
        KeyGenerator gen = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return gen.generateKey();
    }

    public void deleteToken() {
        prefs.edit().remove(PREF_TOKEN_IV).remove(PREF_TOKEN_CT).apply();
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS);
        } catch (Exception ignored) {}
    }

    /** Dipakai reset data lokal: hapus token, chat id, offset, dan cache pesan. */
    public static void clearStored(Context context) {
        new TelegramMuseTalk(context).deleteToken();
    }

    public String chatId() {
        return chatIdRaw;
    }

    public void saveChatId(String value) {
        chatIdRaw = value == null ? "" : value.trim();
        prefs.edit().putString(PREF_CHAT_ID, chatIdRaw).apply();
    }

    // ---------- Bot API (hanya api.telegram.org, tanpa redirect) ----------

    private Object api(String method, JSONObject params, int timeoutSec) throws Exception {
        String token = loadToken();
        URL url = new URL("https://api.telegram.org/bot" + token + "/" + method);
        HttpsURLConnection conn = (HttpsURLConnection) url.openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(Math.max(15, timeoutSec) * 1000);
        conn.setRequestProperty("Content-Type", "application/json");
        byte[] body = (params == null ? new JSONObject() : params)
                .toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream out = conn.getOutputStream()) {
            out.write(body);
        }
        int code = conn.getResponseCode();
        InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String text = readAll(in);
        conn.disconnect();
        JSONObject json;
        try {
            json = new JSONObject(text);
        } catch (Exception e) {
            throw new Exception("Telegram HTTP " + code + " (respons tidak terbaca)");
        }
        if (!json.optBoolean("ok", false)) {
            int errorCode = json.optInt("error_code", code);
            String desc = json.optString("description", "gagal");
            int retryAfter = json.optJSONObject("parameters") != null
                    ? json.optJSONObject("parameters").optInt("retry_after", 0) : 0;
            throw new Exception("Telegram HTTP " + errorCode + ": " + desc
                    + (retryAfter > 0 ? " (coba lagi sesudah " + retryAfter + " detik)" : ""));
        }
        return json.opt("result");
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }

    private Object chatIdValue() throws Exception {
        if (chatIdRaw.isEmpty()) {
            throw new Exception("Chat ID grup belum terdeteksi. Isi token bot lalu "
                    + "ketuk Deteksi Chat ID / Hubungkan, atau isi Chat ID manual "
                    + "sebagai opsi lanjutan lalu Simpan.");
        }
        if (chatIdRaw.startsWith("@")) return chatIdRaw;
        try {
            return Long.parseLong(chatIdRaw);
        } catch (NumberFormatException e) {
            throw new Exception("Chat ID tidak valid. Isi angka Chat ID grup "
                    + "atau @username grup.");
        }
    }

    // ---------- deteksi Chat ID otomatis ----------

    /** Satu grup/supergroup yang terlihat dari update bot. */
    public static class DetectedGroup {
        public final long id;
        public final String title;
        public final String type;
        public final long lastUpdateId;

        DetectedGroup(long id, String title, String type, long lastUpdateId) {
            this.id = id;
            this.title = title;
            this.type = type;
            this.lastUpdateId = lastUpdateId;
        }
    }

    /** Hasil deteksi: bot terverifikasi + daftar grup yang terlihat. */
    public static class DetectResult {
        public final String botUsername;
        public final List<DetectedGroup> groups;

        DetectResult(String botUsername, List<DetectedGroup> groups) {
            this.botUsername = botUsername;
            this.groups = groups;
        }
    }

    private static boolean isConflict409(Exception e) {
        return String.valueOf(e.getMessage()).contains("409");
    }

    private static Exception conflictException() {
        return new Exception("Bot yang sama sedang dibaca aplikasi/bridge lain "
                + "(Telegram 409), jadi Chat ID belum bisa dideteksi dari sini. "
                + "Tutup/jeda sebentar aplikasi atau bridge lain yang memakai bot "
                + "ini, kirim pesan halo baru di grup, lalu ketuk Deteksi lagi. "
                + "Offset konsumen lain tidak diubah. Alternatif: isi Chat ID "
                + "manual sebagai opsi lanjutan.");
    }

    /**
     * Deteksi grup dari update bot tanpa mengonfirmasi/menghapus update:
     * getUpdates offset 0 hanya mengintip antrean, tidak pernah mengirim
     * offset sesudah update mana pun, jadi offset konsumen lain (Musenatix/
     * bridge) tidak dirusak. Bila antrean kosong, tunggu sebentar (long
     * polling 10 detik) agar pesan halo yang baru dikirim tertangkap.
     */
    public DetectResult detectGroups() throws Exception {
        JSONObject me = (JSONObject) api("getMe", new JSONObject(), 35);
        String bot = me != null ? me.optString("username", "") : "";
        List<DetectedGroup> groups = scanUpdatesForGroups(0);
        if (groups.isEmpty()) {
            groups = scanUpdatesForGroups(10);
        }
        return new DetectResult(bot, groups);
    }

    private List<DetectedGroup> scanUpdatesForGroups(int timeoutSec) throws Exception {
        JSONArray updates;
        try {
            JSONObject params = new JSONObject()
                    .put("offset", 0)
                    .put("timeout", timeoutSec)
                    .put("limit", 100)
                    .put("allowed_updates", new JSONArray()
                            .put("message").put("edited_message")
                            .put("my_chat_member").put("chat_member"));
            updates = (JSONArray) api("getUpdates", params, timeoutSec + 15);
        } catch (Exception e) {
            if (isConflict409(e)) throw conflictException();
            throw e;
        }
        Map<Long, DetectedGroup> byId = new LinkedHashMap<>();
        if (updates != null) {
            for (int i = 0; i < updates.length(); i++) {
                JSONObject update = updates.optJSONObject(i);
                if (update == null) continue;
                long updateId = update.optLong("update_id", 0);
                String[] keys = {"message", "edited_message",
                        "my_chat_member", "chat_member"};
                for (String key : keys) {
                    JSONObject item = update.optJSONObject(key);
                    if (item == null) continue;
                    JSONObject chat = item.optJSONObject("chat");
                    if (chat == null) continue;
                    String type = chat.optString("type", "");
                    if (!"group".equals(type) && !"supergroup".equals(type)) continue;
                    long id = chat.optLong("id", 0);
                    long migrate = item.optLong("migrate_to_chat_id", 0);
                    if (migrate != 0) id = migrate;
                    if (id == 0) continue;
                    String title = chat.optString("title", "");
                    if (title.isEmpty()) title = chat.optString("username", "");
                    if (title.isEmpty()) title = "Grup " + id;
                    DetectedGroup old = byId.get(id);
                    if (old == null || updateId >= old.lastUpdateId) {
                        byId.put(id, new DetectedGroup(id, title, type, updateId));
                    }
                }
            }
        }
        List<DetectedGroup> groups = new ArrayList<>(byId.values());
        Collections.sort(groups, new Comparator<DetectedGroup>() {
            @Override public int compare(DetectedGroup a, DetectedGroup b) {
                return Long.compare(b.lastUpdateId, a.lastUpdateId);
            }
        });
        return groups;
    }

    /** Petunjuk bila tidak ada grup terdeteksi. */
    public static String noGroupHint() {
        return "Grup belum terdeteksi. Periksa berurutan: (1) bot sudah jadi "
                + "admin grup dengan izin Pin Messages dan Manage Topics, "
                + "(2) privacy mode bot sudah Disable di @BotFather "
                + "(/setprivacy), (3) Topics aktif di grup, lalu (4) kirim satu "
                + "pesan bebas baru, misalnya halo, di topik General grup dan "
                + "segera ketuk Deteksi lagi. Pesan lama yang sudah terambil "
                + "aplikasi/bridge lain tidak terlihat lagi dari sini.";
    }

    /**
     * Hubungkan ke grup terpilih/terdeteksi: simpan Chat ID, verifikasi
     * getChat, lalu pastikan topik Muse Talk Data + mailbox tersemat ada.
     * Mailbox yang sudah ada dipakai ulang (union-merge), tidak diduplikat.
     */
    public String connectGroup(long groupId) throws Exception {
        saveChatId(String.valueOf(groupId));
        mailboxMsgId = 0;
        mailboxThreadId = 0;
        dataTopicId = 0;
        topicChecked = false;
        topicRetryAfterMs = 0;
        JSONObject me = (JSONObject) api("getMe", new JSONObject(), 35);
        String bot = me != null ? me.optString("username", "") : "";
        JSONObject chat = (JSONObject) api("getChat",
                new JSONObject().put("chat_id", chatIdValue()), 35);
        String title = chat != null
                ? chat.optString("title", chat.optString("username", "")) : "";
        boolean mailboxExisted = false;
        JSONObject pinned = chat != null ? chat.optJSONObject("pinned_message") : null;
        if (pinned != null && pinned.optString("text", "").startsWith(MAILBOX_HEADER)) {
            mailboxExisted = true;
        }
        String mailboxNote;
        synchronized (mailboxLock) {
            List<JSONObject> entries = mailboxEntries();
            writeMailbox(entries);
        }
        if (mailboxExisted) {
            mailboxNote = "Mailbox Muse Talk yang sudah ada dipakai ulang, "
                    + "tidak diduplikat. Jangan hapus topik Muse Talk Data dan "
                    + "jangan lepas sematan mailbox.";
        } else if (mailboxThreadId > 1) {
            mailboxNote = "Topik Muse Talk Data dan mailbox awal dibuat lalu "
                    + "disematkan. Jangan hapus topik itu dan jangan lepas "
                    + "sematan mailbox.";
        } else {
            mailboxNote = "Mailbox awal dibuat dan disematkan di General karena "
                    + "topik Muse Talk Data belum bisa dibuat; periksa Topics "
                    + "aktif dan izin Manage Topics bot, lalu kirim pesan pertama "
                    + "agar mailbox pindah ke topiknya.";
        }
        return "Terhubung. Bot @" + bot + " \u2022 Grup: " + title
                + " \u2022 Chat ID " + groupId + " tersimpan otomatis. "
                + mailboxNote;
    }

    // ---------- tes koneksi ----------

    public String testConnection() throws Exception {
        JSONObject me = (JSONObject) api("getMe", new JSONObject(), 35);
        String bot = me.optString("username", "");
        JSONObject chat = (JSONObject) api("getChat",
                new JSONObject().put("chat_id", chatIdValue()), 35);
        String title = chat.optString("title", chat.optString("username", ""));
        boolean pinnedMailbox = false;
        JSONObject pinned = chat.optJSONObject("pinned_message");
        if (pinned != null && pinned.optString("text", "").startsWith(MAILBOX_HEADER)) {
            pinnedMailbox = true;
        }
        return "Terhubung. Bot @" + bot + " • Grup: " + title
                + (pinnedMailbox
                        ? " • Mailbox Muse Talk terdeteksi di sematan."
                        : " • Mailbox belum terdeteksi di sematan; ketuk Deteksi Chat ID / "
                        + "Hubungkan untuk membuatnya, atau akan dibuat saat kirim pertama.");
    }

    // ---------- mailbox ----------

    static List<JSONObject> parseMailbox(String text) {
        List<JSONObject> entries = new ArrayList<>();
        if (text == null) return entries;
        int i = 0;
        while (i < text.length()) {
            int start = text.indexOf('{', i);
            if (start < 0) break;
            int end = balancedEnd(text, start);
            if (end < 0) break;
            try {
                JSONObject obj = new JSONObject(text.substring(start, end + 1));
                JSONObject normalized = normalizeEntry(obj);
                if (normalized != null) entries.add(normalized);
            } catch (Exception ignored) {}
            i = end + 1;
        }
        return entries;
    }

    private static int balancedEnd(String text, int start) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') inString = false;
            } else if (c == '"') inString = true;
            else if (c == '{') depth++;
            else if (c == '}') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    private static String firstNonEmpty(JSONObject e, String... keys) {
        for (String k : keys) {
            String v = e.optString(k, "");
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    static JSONObject normalizeEntry(JSONObject e) {
        if (e == null) return null;
        String sender = firstNonEmpty(e, "from", "name", "sender", "author");
        String body = firstNonEmpty(e, "text", "body", "message", "content");
        if (sender.isEmpty() && body.isEmpty()) return null;
        JSONObject n = e;
        try {
            if (n.optString("from").isEmpty()) n.put("from", sender.isEmpty() ? "Telegram" : sender);
            if (n.optString("text").isEmpty()) n.put("text", body);
            if (n.optString("room").isEmpty()) n.put("room", "umum");
            if (n.optString("kind").isEmpty()) n.put("kind", "chat");
            if (n.optString("to").isEmpty()) n.put("to", "semua");
            if (n.optString("cid").isEmpty()) {
                String seed = n.optString("from") + "|" + n.optString("ts") + "|" + n.optString("text");
                n.put("cid", "tgx-" + Integer.toHexString(seed.hashCode()));
            }
        } catch (Exception ignored) {}
        return n;
    }

    private List<JSONObject> mailboxEntries() throws Exception {
        JSONObject chat = (JSONObject) api("getChat",
                new JSONObject().put("chat_id", chatIdValue()), 35);
        mailboxMsgId = 0;
        mailboxThreadId = 0;
        List<JSONObject> entries = new ArrayList<>();
        JSONObject pinned = chat != null ? chat.optJSONObject("pinned_message") : null;
        String text = pinned != null ? pinned.optString("text", "") : "";
        if (text.startsWith(MAILBOX_HEADER)) {
            mailboxMsgId = pinned.optLong("message_id", 0);
            mailboxThreadId = pinned.optLong("message_thread_id", 1);
            if (mailboxThreadId > 1) {
                dataTopicId = mailboxThreadId;
                topicChecked = true;
            }
            entries.addAll(parseMailbox(text));
        }
        return entries;
    }

    private long ensureDataTopic() {
        if (topicChecked) return dataTopicId;
        if (System.currentTimeMillis() < topicRetryAfterMs) return 0;
        try {
            JSONObject params = new JSONObject()
                    .put("offset", 0).put("timeout", 0).put("limit", 100)
                    .put("allowed_updates", new JSONArray()
                            .put("message").put("edited_message"));
            JSONArray updates = (JSONArray) api("getUpdates", params, 35);
            if (updates != null) {
                for (int i = 0; i < updates.length(); i++) {
                    JSONObject update = updates.optJSONObject(i);
                    if (update == null) continue;
                    JSONObject m = update.optJSONObject("message");
                    if (m == null) m = update.optJSONObject("edited_message");
                    if (m == null) continue;
                    JSONObject chat = m.optJSONObject("chat");
                    if (chat == null || !String.valueOf(chat.optLong("id"))
                            .equals(chatIdRaw)) continue;
                    JSONObject topic = m.optJSONObject("forum_topic_created");
                    if (topic == null) topic = m.optJSONObject("forum_topic_edited");
                    if (topic != null && DATA_TOPIC.equals(topic.optString("name"))) {
                        long thread = m.optLong("message_thread_id", 0);
                        if (thread == 0) thread = m.optLong("message_id", 0);
                        if (thread > 1) dataTopicId = thread;
                    }
                }
            }
        } catch (Exception ignored) {
            // 409/transien: lanjut mencoba membuat topik.
        }
        if (dataTopicId > 1) {
            topicChecked = true;
            return dataTopicId;
        }
        try {
            JSONObject created = (JSONObject) api("createForumTopic",
                    new JSONObject().put("chat_id", chatIdValue()).put("name", DATA_TOPIC), 35);
            dataTopicId = created != null ? created.optLong("message_thread_id", 0) : 0;
            topicChecked = dataTopicId != 0;
        } catch (Exception e) {
            dataTopicId = 0;
            topicRetryAfterMs = System.currentTimeMillis() + 300_000;
        }
        return dataTopicId;
    }

    private static boolean isPointer(JSONObject e) {
        String kind = e.optString("kind");
        return kind.equals("stokstate") || kind.equals("statusstate")
                || kind.equals("arsipstate");
    }

    private static JSONObject pointerMeta(JSONObject e, String kind) {
        JSONObject meta = e.optJSONObject(kind);
        return meta != null ? meta : new JSONObject();
    }

    private static Set<String> archiveKeepCids(List<JSONObject> entries) {
        Map<Long, List<JSONObject>> groups = new HashMap<>();
        for (JSONObject e : entries) {
            if (!"arsipstate".equals(e.optString("kind"))) continue;
            JSONObject meta = pointerMeta(e, "arsipstate");
            if (meta.optString("file_id").isEmpty()) continue;
            long rev = meta.optLong("rev", 0);
            List<JSONObject> group = groups.get(rev);
            if (group == null) {
                group = new ArrayList<>();
                groups.put(rev, group);
            }
            group.add(e);
        }
        Set<String> keep = new HashSet<>();
        if (groups.isEmpty()) return keep;
        List<Long> revs = new ArrayList<>(groups.keySet());
        Collections.sort(revs, Collections.reverseOrder());
        for (JSONObject e : groups.get(revs.get(0))) keep.add(e.optString("cid"));
        int parts = 1;
        for (JSONObject e : groups.get(revs.get(0))) {
            parts = Math.max(parts, pointerMeta(e, "arsipstate").optInt("parts", 1));
        }
        if (groups.get(revs.get(0)).size() < parts && revs.size() > 1) {
            for (JSONObject e : groups.get(revs.get(1))) keep.add(e.optString("cid"));
        }
        return keep;
    }

    private static Set<String> bestPointerCids(List<JSONObject> entries, String kind, int keep) {
        List<JSONObject> ptrs = new ArrayList<>();
        for (JSONObject e : entries) {
            if (kind.equals(e.optString("kind"))
                    && !pointerMeta(e, kind).optString("file_id").isEmpty()) {
                ptrs.add(e);
            }
        }
        Collections.sort(ptrs, new Comparator<JSONObject>() {
            @Override public int compare(JSONObject a, JSONObject b) {
                if ("statusstate".equals(kind)) {
                    int byCount = Integer.compare(
                            pointerMeta(b, kind).optInt("count", 0),
                            pointerMeta(a, kind).optInt("count", 0));
                    if (byCount != 0) return byCount;
                }
                return Long.compare(pointerMeta(b, kind).optLong("rev", 0),
                        pointerMeta(a, kind).optLong("rev", 0));
            }
        });
        Set<String> out = new HashSet<>();
        for (int i = 0; i < Math.min(keep, ptrs.size()); i++) {
            out.add(ptrs.get(i).optString("cid"));
        }
        return out;
    }

    private static List<JSONObject> pruneMailboxEntries(List<JSONObject> entries) {
        Set<String> keep = new HashSet<>();
        keep.addAll(archiveKeepCids(entries));
        keep.addAll(bestPointerCids(entries, "statusstate", 2));
        keep.addAll(bestPointerCids(entries, "stokstate", 2));
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject e : entries) {
            if (!isPointer(e) || keep.contains(e.optString("cid"))) out.add(e);
        }
        return out;
    }

    private static String mailboxText(List<JSONObject> entries) {
        StringBuilder sb = new StringBuilder(MAILBOX_HEADER);
        for (JSONObject e : entries) sb.append('\n').append(e.toString());
        return sb.toString();
    }

    private static List<JSONObject> trimMailboxEntries(List<JSONObject> entries) {
        List<JSONObject> kept = pruneMailboxEntries(new ArrayList<>(entries));
        while (mailboxText(kept).length() > MAILBOX_LIMIT && kept.size() > 1) {
            Set<String> archive = archiveKeepCids(kept);
            Set<String> bestStatus = bestPointerCids(kept, "statusstate", 1);
            Set<String> bestStok = bestPointerCids(kept, "stokstate", 1);
            int drop = -1;
            for (int i = 0; i < kept.size(); i++) {
                JSONObject e = kept.get(i);
                String cid = e.optString("cid");
                if (isPointer(e) && !archive.contains(cid)
                        && !bestStatus.contains(cid) && !bestStok.contains(cid)) {
                    drop = i;
                    break;
                }
            }
            if (drop < 0) {
                String oldestTs = null;
                for (int i = 0; i < kept.size(); i++) {
                    JSONObject e = kept.get(i);
                    if (isPointer(e)) continue;
                    String ts = e.optString("ts");
                    if (oldestTs == null || ts.compareTo(oldestTs) < 0) {
                        oldestTs = ts;
                        drop = i;
                    }
                }
            }
            if (drop < 0) {
                for (int i = 0; i < kept.size(); i++) {
                    if (!archive.contains(kept.get(i).optString("cid"))) {
                        drop = i;
                        break;
                    }
                }
            }
            if (drop < 0) break;
            kept.remove(drop);
        }
        if (mailboxText(kept).length() > MAILBOX_LIMIT) {
            for (JSONObject e : kept) {
                try {
                    if (isPointer(e) && e.optString("text").length() > 24) {
                        e.put("text", "[" + e.optString("kind", "state") + "]");
                    }
                } catch (Exception ignored) {}
            }
        }
        while (mailboxText(kept).length() > MAILBOX_LIMIT) {
            JSONObject biggest = null;
            for (JSONObject e : kept) {
                if (!isPointer(e) && !e.optString("text").isEmpty()
                        && (biggest == null || e.optString("text").length()
                                > biggest.optString("text").length())) {
                    biggest = e;
                }
            }
            if (biggest == null || biggest.optString("text").length() <= 40) break;
            try {
                String body = biggest.optString("text");
                biggest.put("text", body.substring(0, body.length() / 2)
                        + " [dipotong prototipe Telegram]");
            } catch (Exception ignored) { break; }
        }
        return kept;
    }

    private static void upsert(List<JSONObject> entries, JSONObject msg) {
        JSONObject entry = normalizeEntry(msg);
        if (entry == null) return;
        entry.remove("id");
        try {
            String text = entry.optString("text");
            if (text.length() > MAX_TEXT) {
                entry.put("text", text.substring(0, MAX_TEXT)
                        + " [dipotong prototipe Telegram]");
            }
            String from = entry.optString("from");
            if (from.length() > 80) entry.put("from", from.substring(0, 80));
        } catch (Exception ignored) {}
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).optString("cid").equals(entry.optString("cid"))) {
                entries.set(i, entry);
                return;
            }
        }
        entries.add(entry);
    }

    private void writeMailbox(List<JSONObject> entries) throws Exception {
        List<JSONObject> intended = new ArrayList<>(entries);
        Map<String, JSONObject> guaranteed = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            List<JSONObject> kept = writeMailboxOnce(intended);
            if (guaranteed == null) {
                Set<String> want = new HashSet<>();
                for (JSONObject e : intended) want.add(e.optString("cid"));
                guaranteed = new LinkedHashMap<>();
                for (JSONObject e : kept) {
                    if (want.contains(e.optString("cid"))) {
                        guaranteed.put(e.optString("cid"), e);
                    }
                }
            }
            List<JSONObject> now;
            try {
                now = mailboxEntries();
            } catch (Exception e) {
                return;
            }
            Map<String, JSONObject> have = new HashMap<>();
            for (JSONObject e : now) have.put(e.optString("cid"), e);
            List<JSONObject> missing = new ArrayList<>();
            for (Map.Entry<String, JSONObject> en : guaranteed.entrySet()) {
                JSONObject current = have.get(en.getKey());
                if (current == null || !current.toString().equals(en.getValue().toString())) {
                    missing.add(en.getValue());
                }
            }
            if (missing.isEmpty()) return;
            intended = new ArrayList<>(now);
            intended.addAll(missing);
        }
    }

    private List<JSONObject> writeMailboxOnce(List<JSONObject> entries) throws Exception {
        List<JSONObject> merged;
        try {
            merged = mailboxEntries();
        } catch (Exception e) {
            merged = new ArrayList<>();
        }
        for (JSONObject e : entries) upsert(merged, e);
        List<JSONObject> kept = trimMailboxEntries(merged);
        String text = mailboxText(kept);
        long topic = ensureDataTopic();
        boolean inTopic = topic <= 1 || mailboxThreadId == topic;
        if (mailboxMsgId != 0 && inTopic) {
            try {
                api("editMessageText", new JSONObject()
                        .put("chat_id", chatIdValue())
                        .put("message_id", mailboxMsgId)
                        .put("text", text), 35);
                return kept;
            } catch (Exception e) {
                String msg = String.valueOf(e.getMessage()).toLowerCase(Locale.US);
                if (msg.contains("not modified")) return kept;
                if (!msg.contains("not found") && !msg.contains("edited")) throw e;
                mailboxMsgId = 0;
                mailboxThreadId = 0;
            }
        }
        long oldMsgId = mailboxMsgId;
        JSONObject params = new JSONObject()
                .put("chat_id", chatIdValue())
                .put("text", text)
                .put("disable_notification", true);
        if (topic > 1) params.put("message_thread_id", topic);
        JSONObject sent = (JSONObject) api("sendMessage", params, 35);
        mailboxMsgId = sent != null ? sent.optLong("message_id", 0) : 0;
        mailboxThreadId = sent != null
                ? sent.optLong("message_thread_id", topic > 1 ? topic : 1)
                : (topic > 1 ? topic : 1);
        if (mailboxMsgId != 0) {
            try {
                api("pinChatMessage", new JSONObject()
                        .put("chat_id", chatIdValue())
                        .put("message_id", mailboxMsgId)
                        .put("disable_notification", true), 35);
            } catch (Exception e) {
                throw new Exception("Bot belum bisa pin pesan. Jadikan bot admin grup "
                        + "dengan izin Pin Messages, lalu coba lagi.");
            }
            if (oldMsgId != 0 && oldMsgId != mailboxMsgId) {
                try {
                    api("unpinChatMessage", new JSONObject()
                            .put("chat_id", chatIdValue())
                            .put("message_id", oldMsgId), 35);
                } catch (Exception ignored) {}
            }
        }
        return kept;
    }

    // ---------- kirim ----------

    public JSONObject post(String name, String text, String to) throws Exception {
        String cleanName = name == null ? "" : name.trim();
        String cleanText = text == null ? "" : text.trim();
        String cleanTo = to == null || to.trim().isEmpty() ? "semua" : to.trim();
        if (cleanName.isEmpty()) throw new Exception("Nama tampil profil kosong.");
        if (cleanText.isEmpty()) throw new Exception("Pesan kosong.");
        if (cleanText.length() > MAX_TEXT) {
            throw new Exception("Pesan " + cleanText.length() + " karakter melebihi batas "
                    + "mailbox Muse Talk " + MAX_TEXT + " karakter. Pendekkan pesan "
                    + "atau kirim sebagai berkas.");
        }
        JSONObject msg = new JSONObject()
                .put("cid", cleanName + "-" + System.currentTimeMillis() + "-"
                        + randomHex(3))
                .put("from", cleanName)
                .put("to", cleanTo)
                .put("kind", "chat")
                .put("room", "umum")
                .put("text", cleanText)
                .put("ts", isoNow());
        synchronized (mailboxLock) {
            List<JSONObject> entries = mailboxEntries();
            upsert(entries, msg);
            writeMailbox(entries);
        }
        // Salinan terbaca manusia ke General (tanpa message_thread_id).
        String readable = "[" + cleanName + "] " + cleanText;
        if (readable.length() > 4096) readable = readable.substring(0, 4096);
        try {
            api("sendMessage", new JSONObject()
                    .put("chat_id", chatIdValue())
                    .put("text", readable), 35);
        } catch (Exception e) {
            throw new Exception("Pesan sudah masuk mailbox Muse Talk, tetapi salinan "
                    + "terbaca ke General gagal: " + e.getMessage()
                    + " Jangan kirim ulang membabi buta; cek dulu dengan Refresh.");
        }
        return msg;
    }

    private static String randomHex(int bytes) {
        byte[] buf = new byte[bytes];
        new SecureRandom().nextBytes(buf);
        StringBuilder sb = new StringBuilder();
        for (byte b : buf) sb.append(String.format(Locale.US, "%02x", b));
        return sb.toString();
    }

    private static String isoNow() {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        return fmt.format(new Date());
    }

    private static String isoFromEpoch(long epochSec) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        return fmt.format(new Date(epochSec * 1000L));
    }

    // ---------- baca ----------

    private static class PollResult {
        List<JSONObject> messages = new ArrayList<>();
        long offset;
    }

    private PollResult pollHuman(long offset, int timeoutSec) throws Exception {
        PollResult result = new PollResult();
        result.offset = offset;
        JSONArray updates;
        try {
            JSONObject params = new JSONObject()
                    .put("offset", offset)
                    .put("timeout", timeoutSec)
                    .put("limit", 100)
                    .put("allowed_updates", new JSONArray()
                            .put("message").put("edited_message"));
            updates = (JSONArray) api("getUpdates", params, timeoutSec + 15);
        } catch (Exception e) {
            // 409: aplikasi/bridge lain sedang long polling bot yang sama;
            // jalur mailbox tetap jalan.
            if (String.valueOf(e.getMessage()).contains("409")) return result;
            throw e;
        }
        if (updates == null) return result;
        for (int i = 0; i < updates.length(); i++) {
            JSONObject update = updates.optJSONObject(i);
            if (update == null) continue;
            result.offset = Math.max(result.offset, update.optLong("update_id", 0) + 1);
            JSONObject m = update.optJSONObject("message");
            if (m == null) m = update.optJSONObject("edited_message");
            if (m == null) continue;
            JSONObject chat = m.optJSONObject("chat");
            JSONObject sender = m.optJSONObject("from");
            if (chat == null || sender == null || sender.optBoolean("is_bot", false)) continue;
            String chatIdStr = String.valueOf(chat.optLong("id"));
            String chatUsername = "@" + chat.optString("username", "");
            if (!chatIdStr.equals(chatIdRaw) && !chatUsername.equals(chatIdRaw)) continue;
            if (dataTopicId > 1 && m.optLong("message_thread_id", 1) == dataTopicId) continue;
            String text = m.optString("text", "");
            if (text.isEmpty()) text = m.optString("caption", "");
            JSONObject att = attFromMessage(m);
            if (text.isEmpty() && att == null) continue;
            String name = (sender.optString("first_name", "") + " "
                    + sender.optString("last_name", "")).trim();
            if (name.isEmpty()) name = sender.optString("username", "Telegram");
            JSONObject msg = new JSONObject()
                    .put("cid", "tg-" + chat.optLong("id") + "-" + m.optLong("message_id"))
                    .put("from", name)
                    .put("to", "semua")
                    .put("kind", "chat")
                    .put("room", "umum")
                    .put("text", text)
                    .put("ts", isoFromEpoch(m.optLong("date", 0)));
            if (att != null) msg.put("att", att);
            result.messages.add(msg);
        }
        return result;
    }

    private static JSONObject attFromMessage(JSONObject m) {
        try {
            JSONArray photo = m.optJSONArray("photo");
            if (photo != null && photo.length() > 0) {
                JSONObject last = photo.optJSONObject(photo.length() - 1);
                JSONObject att = new JSONObject()
                        .put("type", "image")
                        .put("name", "gambar.jpg")
                        .put("mime", "image/jpeg")
                        .put("tg_file_id", last != null ? last.optString("file_id", "") : "")
                        .put("size", formatSize(last != null ? last.optLong("file_size", 0) : 0));
                JSONObject first = photo.optJSONObject(0);
                if (first != null && !first.optString("file_id").isEmpty()) {
                    att.put("tg_thumb_id", first.optString("file_id"));
                }
                return att;
            }
            String[] kinds = {"document", "video", "audio", "voice", "animation", "sticker"};
            for (String kind : kinds) {
                JSONObject f = m.optJSONObject(kind);
                if (f == null) continue;
                String mime = f.optString("mime_type", "");
                boolean image = mime.startsWith("image/");
                String name = f.optString("file_name", "");
                if (name.isEmpty()) name = kind + (image ? ".jpg" : "");
                JSONObject att = new JSONObject()
                        .put("type", image ? "image" : "file")
                        .put("name", name)
                        .put("mime", mime)
                        .put("size", formatSize(f.optLong("file_size", 0)))
                        .put("tg_file_id", f.optString("file_id", ""));
                JSONObject thumb = f.optJSONObject("thumbnail");
                if (thumb == null) thumb = f.optJSONObject("thumb");
                if (thumb != null && !thumb.optString("file_id").isEmpty()) {
                    att.put("tg_thumb_id", thumb.optString("file_id"));
                }
                return att;
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static String formatSize(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) {
            return String.format(Locale.US, "%.1f KB", n / 1024.0).replace('.', ',');
        }
        return String.format(Locale.US, "%.1f MB", n / 1048576.0).replace('.', ',');
    }

    /**
     * Ambil pesan mailbox + pesan manusia baru, cerminkan manusia ke
     * mailbox (sama seperti bridge collect), simpan offset + cache lokal.
     */
    public List<JSONObject> collect(int pollTimeoutSec) throws Exception {
        List<JSONObject> entries;
        synchronized (mailboxLock) {
            entries = mailboxEntries();
        }
        long offset = prefs.getLong(PREF_OFFSET, 0);
        PollResult poll = pollHuman(offset, pollTimeoutSec);
        prefs.edit().putLong(PREF_OFFSET, poll.offset).apply();

        Map<String, JSONObject> known = new HashMap<>();
        for (JSONObject e : entries) known.put(e.optString("cid"), e);
        List<JSONObject> freshHuman = new ArrayList<>();
        for (JSONObject m : poll.messages) {
            JSONObject old = known.get(m.optString("cid"));
            boolean changed = old == null
                    || !old.optString("text").equals(m.optString("text"))
                    || !attFileId(old).equals(attFileId(m));
            if (changed) freshHuman.add(m);
        }
        if (!freshHuman.isEmpty()) {
            synchronized (mailboxLock) {
                entries = mailboxEntries();
                for (JSONObject m : freshHuman) upsert(entries, m);
                writeMailbox(entries);
                entries = mailboxEntries();
            }
        }
        Map<String, JSONObject> byCid = new LinkedHashMap<>();
        List<JSONObject> all = new ArrayList<>(entries);
        all.addAll(poll.messages);
        for (JSONObject entry : all) {
            String kind = entry.optString("kind");
            if (kind.equals("statusstate") || kind.equals("stokstate")
                    || kind.equals("arsipstate")) continue;
            String cid = entry.optString("cid");
            if (cid.isEmpty()) continue;
            JSONObject old = byCid.get(cid);
            if (old == null || entry.optString("text").length()
                    > old.optString("text").length()) {
                byCid.put(cid, entry);
            }
        }
        List<JSONObject> out = new ArrayList<>(byCid.values());
        Collections.sort(out, new Comparator<JSONObject>() {
            @Override public int compare(JSONObject a, JSONObject b) {
                int byTs = a.optString("ts").compareTo(b.optString("ts"));
                return byTs != 0 ? byTs
                        : a.optString("cid").compareTo(b.optString("cid"));
            }
        });
        saveCache(out);
        return out;
    }

    private static String attFileId(JSONObject e) {
        JSONObject att = e != null ? e.optJSONObject("att") : null;
        return att != null ? att.optString("tg_file_id", "") : "";
    }

    private void saveCache(List<JSONObject> messages) {
        try {
            JSONArray arr = new JSONArray();
            int start = Math.max(0, messages.size() - 100);
            for (int i = start; i < messages.size(); i++) arr.put(messages.get(i));
            prefs.edit().putString(PREF_CACHE, arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    public List<JSONObject> cachedMessages() {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(PREF_CACHE, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject e = arr.optJSONObject(i);
                if (e != null) out.add(e);
            }
        } catch (Exception ignored) {}
        return out;
    }
}
