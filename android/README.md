# CA Muse — aplikasi Android

Source aplikasi Android CA Muse (Java, tanpa Gradle). APK siap
pasang ada di GitHub Releases repo ini; update berikutnya dari
dalam aplikasi: Settings > Cek Update.

## Pasang

1. Unduh `CA-Muse-debug.apk` dari Releases ke HP Android.
2. Ketuk file APK, izinkan "Pasang aplikasi tidak dikenal" bila
   diminta, ketuk **Pasang**, lalu buka **CA Muse**.
3. Update di tempat mempertahankan data (package dan kunci tanda
   tangan debug sama).

## Fitur

- Profil akun Muse lokal; tombol Buka membuka muse.ai di dalam
  aplikasi dengan sesi login terpisah per profil.
- Tab Telegram kompatibel Muse Talk: token bot tersimpan
  terenkripsi Android Keystore, Chat ID grup terdeteksi otomatis,
  kirim/baca pesan sebagai profil aktif.
- Tombol Salin Brief Muse Talk per profil (brief Tahap 1–5, nama
  Muse terisi otomatis).
- Updater GitHub Releases dengan verifikasi ukuran/SHA-256 dan
  konfirmasi pasang Android.
- Panel petunjuk VPN, unduhan, riwayat lokal, tema gelap/terang.

## Build dari source

Butuh JDK 17 dan Android SDK (platform 34, build-tools 34.0.0) di
`tools/jdk17` dan `tools/sdk`, serta library AndroidX resmi dari
Google Maven di `libs/` (daftar dan SHA-1 resmi di
`libs/README.md`). Lalu:

```bash
./build.sh
```

Hasilnya `CA-Muse-debug.apk` bertanda tangan kunci debug lokal
(`debug.keystore` dibuat otomatis bila belum ada dan tidak pernah
di-commit). APK diterbitkan sebagai asset GitHub Release, bukan
disimpan di repo.
