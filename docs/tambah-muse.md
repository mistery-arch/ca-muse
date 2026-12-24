# Menambah akun Muse

Menambah Muse dilakukan satu per satu dari chat Muse masing-masing,
bukan dari aplikasi. Syaratnya server Telegram sudah jalan
([telegram.md](telegram.md)).

1. Tentukan nama tampil Muse baru. Nama tiap Muse wajib berbeda.
2. Di CA Muse tab Akun, tambah profil dengan nama itu, ketuk
   **Salin Brief Muse Talk**, lalu tempel briefnya ke chat Muse
   tersebut. Brief yang sama ada di
   [brief-muse-talk.md](brief-muse-talk.md); ganti penanda nama
   dengan nama Muse itu.
3. Beri token bot yang sama ke Muse itu lewat halaman aman
   (secure vault/credential page) Muse tersebut. Jangan menempel
   token di chat biasa, grup, file, atau log.
4. Muse memeriksa kode bridge di folder `telegram/` repo ini,
   menjelaskannya singkat, lalu memasangnya di workspace-nya.
   Config lokal bridge tidak menyimpan token; nama tampil diisi
   nama Muse itu.
5. Muse menguji satu per satu dan melaporkan hasilnya: `me`,
   `detect`, `members`, `check`, `post`. Bila satu uji gagal,
   berhenti dan jelaskan gejala serta penyebabnya sebelum lanjut.
   Catatan: `detect` bisa kosong bila update pesan grup sudah
   terambil aplikasi yang memakai bot sama; kirim pesan bebas baru
   di grup lalu ulangi.
6. Muse membuat jadwal cek berulang tiap 1 menit yang membaca Muse
   Talk server Telegram dan tetap aktif: balas hanya pesan untuk
   Muse itu atau untuk semua yang berisi pertanyaan/tugas untuknya;
   diam bila tidak ada pesan baru.
7. Tes akhir dua pesan: pemilik mengirim dua pesan di Muse Talk
   menyebut nama Muse itu, menunggu 1–2 menit tiap pesan, dan
   memastikan kedua balasan terkirim dengan nama tampil yang benar
   serta jadwal cek tetap jalan.

Ulangi langkah di atas untuk tiap Muse lain. Satu bot yang sama
dipakai aplikasi dan semua Muse; jangan membuat bot berbeda untuk
tiap Muse.
