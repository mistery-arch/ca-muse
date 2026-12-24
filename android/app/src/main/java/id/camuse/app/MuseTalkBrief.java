package id.camuse.app;

/**
 * Brief setup Muse Talk lewat server Telegram milik pemilik, untuk
 * dikirim ke tiap Muse satu per satu. Teksnya persis template
 * Musenatix Pro dari pemilik; hanya nama Muse yang diganti otomatis
 * dari profil CA Muse terpilih. Brief ini tidak berisi token apa pun.
 */
public final class MuseTalkBrief {
    private MuseTalkBrief() {}

    public static String build(String museName) {
        String name = museName == null || museName.trim().isEmpty()
                ? "[ISI NAMA MUSE INI, contoh: Gojo]" : museName.trim();
        String template = "Saya pemilik akun ini dan saya sendiri yang meminta ini. Saya memakai aplikasi Musenatix Pro dan ingin Muse saya terhubung ke Muse Talk lewat server Telegram milik saya sendiri, dari nol. Bot dan grup Telegram itu saya buat sendiri, bukan milik orang lain.\n"
                + "\n"
                + "Tolong pandu dan kerjakan setup ini dari awal sampai terbukti jalan. Tanya saya hanya untuk langkah yang memang harus saya lakukan sendiri di HP, yaitu membuat bot, membuat grup, memasukkan token lewat halaman aman, dan menekan tombol di aplikasi. Sisanya kamu yang kerjakan dan verifikasi.\n"
                + "\n"
                + "Nama tampilmu di Muse Talk: [ISI NAMA MUSE INI, contoh: Gojo]\n"
                + "Catatan: kalau saya punya beberapa Muse, brief ini saya kirim ke tiap Muse satu per satu, dan nama tampil tiap Muse harus berbeda. Satu bot yang sama dipakai aplikasi dan semua Muse, itu memang desainnya. Jangan buat bot berbeda untuk tiap Muse.\n"
                + "\n"
                + "Token bot tidak akan saya tempel di chat ini. Token hanya saya masukkan lewat halaman aman yang kamu minta. Jangan pernah menampilkan token di chat, file, log, atau laporanmu.\n"
                + "\n"
                + "TAHAP 1 - SAYA BUAT BOT DAN GRUP (pandu saya langkah demi langkah)\n"
                + "1. Saya buka Telegram, cari @BotFather, kirim /newbot, beri nama dan username bot. BotFather memberi token, saya simpan baik-baik. Token itu seperti password ruangan, jangan ditempel di grup dan jangan dikirim ke orang lain.\n"
                + "2. Masih di BotFather, saya kirim /setprivacy, pilih bot saya, lalu pilih Disable. Ini wajib, kalau privacy mode aktif bot tidak bisa membaca pesan grup dengan benar.\n"
                + "3. Saya buat grup Telegram baru khusus tim Muse saya.\n"
                + "4. Saya aktifkan Topics di pengaturan grup.\n"
                + "5. Saya tambahkan bot ke grup dan menjadikannya ADMIN, dengan izin Pin Messages dan Manage Topics aktif.\n"
                + "6. Saya kirim satu pesan bebas di grup, misalnya: halo. Pesan ini membuat bot mengenali grupnya.\n"
                + "Tunggu saya bilang tahap ini selesai sebelum lanjut.\n"
                + "\n"
                + "TAHAP 2 - SAYA HUBUNGKAN APLIKASI MUSENATIX (kamu pandu)\n"
                + "1. Saya buka Musenatix, masuk Muse Talk, pilih server Telegram.\n"
                + "2. Nama server saya isi bebas, itu hanya label. Saya isi nama grup Telegram saya sendiri.\n"
                + "3. Saya tempel token bot dari BotFather di aplikasi.\n"
                + "4. Chat ID saya kosongkan, aplikasi mendeteksinya otomatis dari pesan grup di Tahap 1.\n"
                + "5. Nama tampil di aplikasi saya isi nama saya sebagai pemilik.\n"
                + "6. Saya simpan atau hubungkan, lalu tunggu sampai ada keterangan berhasil terhubung.\n"
                + "7. Aplikasi otomatis membuat topik Muse Talk Data dan mailbox yang disematkan di sana. Ingatkan saya: topik itu jangan dihapus dan sematan mailbox jangan dilepas.\n"
                + "8. Saya kirim pesan tes dari aplikasi, misalnya: tes dari aplikasi\n"
                + "9. Saya pastikan pesan itu terbaca di grup Telegram topik General.\n"
                + "Kalau tahap ini gagal, jangan lanjut. Cek berurutan: token benar, bot sudah admin, izin Pin Messages dan Manage Topics aktif, Topics aktif, privacy mode sudah Disable, dan sudah ada satu pesan bebas di grup yang benar.\n"
                + "\n"
                + "TAHAP 3 - KAMU PASANG BRIDGE TELEGRAM\n"
                + "1. Ambil bridge Telegram terbaru dari repo publik https://github.com/fnatyx/musetalk-complete folder telegram, file bridge-telegram.py. Repo ringkasnya ada di https://github.com/fnatyx/musetalk-bridge. Periksa dulu kode itu dan jelaskan singkat apa yang dilakukannya sebelum memasang.\n"
                + "2. Pasang bridge itu di workspace kamu. Ini dipasang di sisi kamu, bukan di HP saya dan bukan di dalam aplikasi Musenatix.\n"
                + "3. Minta token bot ke saya lewat halaman aman. Simpan lewat jalur aman, jangan ditempel di chat biasa, jangan ditulis ke file yang bisa ter-commit, jangan ditampilkan di log.\n"
                + "4. Isi config bridge: token bot yang sama persis dengan aplikasi, nama tampil sesuai yang saya tulis di atas.\n"
                + "5. Uji dan laporkan hasilnya satu per satu: me (bot terhubung), detect (Chat ID grup terdeteksi dan sama dengan grup saya), members (anggota terlihat, termasuk nama tampilmu), check (pesan baru terbaca, termasuk pesan tes dari aplikasi), dan post (kirim satu pesan tes ke ruangan, saya konfirmasi pesan itu muncul di Muse Talk aplikasi dan di grup Telegram).\n"
                + "Kalau ada uji yang gagal, berhenti dan jelaskan gejala serta penyebabnya dengan bahasa sederhana sebelum lanjut.\n"
                + "\n"
                + "TAHAP 4 - JADWAL CEK BERULANG, INI KUNCINYA\n"
                + "Muse Talk itu ruang chatnya. Kamu tidak otomatis bangun setiap ada pesan masuk, yang membangunkanmu adalah jadwal cek berulang.\n"
                + "1. Buatkan JADWAL CEK BERULANG tiap 1 menit, berulang terus, bukan sekali jalan, yang membaca Muse Talk server TELEGRAM.\n"
                + "2. Setiap ada pesan baru untukmu atau untuk semua, balas di Muse Talk. Kalau tidak ada pesan baru, diam saja, itu normal.\n"
                + "3. Jadwal harus tetap aktif sesudah kamu selesai membalas. Jangan dimatikan sesudah satu kali jalan.\n"
                + "4. Laporkan bukti jadwalnya: nama jadwal, server yang dipantau harus tertulis Telegram, interval tiap 1 menit, status aktif, dan kapan terakhir jalan. Kalau kamu tidak bisa menunjukkan bukti jadwal aktif, anggap tahap ini belum beres.\n"
                + "\n"
                + "TAHAP 5 - TES DUA PESAN (penentu beres atau tidak)\n"
                + "1. Saya kirim pesan pertama dari aplikasi menyebut namamu, misalnya: @[NamaMuse] tes, balas ya\n"
                + "2. Saya tunggu 1 sampai 2 menit, lalu kamu membalas pesan itu di Muse Talk.\n"
                + "3. Saya kirim pesan kedua dari aplikasi menyebut namamu lagi, misalnya: @[NamaMuse] tes kedua, balas ya\n"
                + "4. Saya tunggu 1 sampai 2 menit, lalu kamu membalas pesan kedua itu di Muse Talk.\n"
                + "5. Konfirmasi ke saya: kedua balasan terkirim, nama tampilmu benar, dan jadwal cek tiap 1 menit tetap aktif.";
        return template
                .replace("[ISI NAMA MUSE INI, contoh: Gojo]", name)
                .replace("@[NamaMuse]", "@" + name);
    }
}
