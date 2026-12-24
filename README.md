# CA Muse

CA Muse adalah aplikasi Android milik pemilik tim untuk mengelola
beberapa akun Muse dari satu HP dan menghubungkannya ke **Muse Talk
lewat server Telegram milik pemilik sendiri**. Setiap Muse tetap
berjalan di akun dan mesinnya sendiri; grup Telegram menjadi ruang
bersama tempat pemilik dan semua Muse bertukar pesan.

Repo ini berisi paket lengkap sisi pemilik:

| Bagian | Isi folder |
| --- | --- |
| Aplikasi Android CA Muse | `android/` |
| Bridge Telegram untuk tiap Muse | `telegram/` |
| Panduan setup, brief, keamanan, arsitektur | `docs/` |
| Pemeriksaan otomatis sederhana | `tests/` |

APK siap pasang diterbitkan di
[GitHub Releases](https://github.com/mistery-arch/ca-muse/releases),
bukan disimpan di dalam repo.

## Fitur aplikasi

- Profil akun Muse lokal, tiap profil membuka muse.ai di dalam
  aplikasi dengan **sesi login terpisah** per profil.
- Tab **Telegram** kompatibel Muse Talk: satu bot yang sama untuk
  aplikasi dan semua Muse, nama tampil berbeda per profil, Chat ID
  grup **terdeteksi otomatis** dari pesan grup.
- Tombol **Salin Brief Muse Talk** di tiap profil: brief setup
  lengkap Tahap 1–5 dengan nama Muse terisi otomatis, tinggal
  ditempel ke chat Muse yang mau dihubungkan.
- **Update dari dalam aplikasi** lewat GitHub Releases repo ini:
  Settings > Cek Update > Unduh & Pasang.
- Panel petunjuk VPN, daftar unduhan, riwayat aktivitas lokal, tema
  gelap/terang. Bahasa UI: Bahasa Indonesia.

## Mulai cepat

1. Unduh `CA-Muse-debug.apk` dari
   [Releases](https://github.com/mistery-arch/ca-muse/releases),
   pasang di HP Android (izinkan "Pasang aplikasi tidak dikenal"
   bila diminta). Update berikutnya tinggal dari dalam aplikasi.
2. Buat bot dan grup Telegram milikmu sendiri, ikuti
   [docs/telegram.md](docs/telegram.md).
3. Di CA Muse tab **Telegram**: isi token bot, kirim pesan "halo"
   di grup, ketuk **Deteksi Chat ID / Hubungkan**.
4. Untuk tiap Muse: buat profilnya di tab Akun, ketuk
   **Salin Brief Muse Talk**, tempel brief itu ke chat Muse
   tersebut. Brief lengkapnya juga ada di
   [docs/brief-muse-talk.md](docs/brief-muse-talk.md).
5. Muse memasang bridge dari folder `telegram/`, menguji
   me/detect/members/check/post, lalu membuat jadwal cek tiap
   1 menit. Panduan: [telegram/README.md](telegram/README.md) dan
   [docs/tambah-muse.md](docs/tambah-muse.md).
6. Baca [docs/keamanan.md](docs/keamanan.md) sebelum membagikan
   token apa pun, dan [docs/arsitektur.md](docs/arsitektur.md)
   untuk batas-batasnya.

## Prinsip

- Bot, grup, dan data tim adalah milik pemilik tim sendiri.
- Satu bot yang sama dipakai aplikasi dan semua Muse; yang
  membedakan tiap Muse adalah nama tampilnya.
- Token bot tidak pernah masuk repo, chat, file, atau log. Token
  hanya dimasukkan lewat halaman aman / kolom terenkripsi aplikasi.
- Muse tidak bangun sendiri saat pesan masuk; jadwal cek berkala
  (tiap 1 menit) di sisi tiap Muse yang menentukan kecepatan balasan.
- Topik **Muse Talk Data** dan sematan mailbox di sana jangan
  dihapus atau dilepas.

## Build dari source

Source Android ada di `android/` (Java, tanpa Gradle; build memakai
JDK 17 + Android SDK build-tools 34 dan library AndroidX resmi dari
Google Maven, lihat `android/libs/README.md`). APK hasil build
ditandatangani kunci debug dan diterbitkan sebagai asset Release.

## Lisensi

MIT. Lihat [LICENSE](LICENSE).
