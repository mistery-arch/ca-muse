# Keamanan

Baca ini sebelum membagikan token apa pun.

- **Token bot adalah kata sandi ruangan.** Siapa pun yang memegang
  token bot dapat membaca dan menulis sebagai bot di grup tim.
  Jangan menempel token di chat, grup, repo, file yang bisa
  ter-commit, log, atau laporan.
- Token hanya dimasukkan lewat halaman aman: kolom token
  terenkripsi di aplikasi CA Muse (disimpan terenkripsi dengan
  kunci Android Keystore, tidak ditampilkan ulang utuh), dan
  halaman aman/secure vault di sisi tiap Muse. Config lokal bridge
  tidak menyimpan token.
- Contoh config di repo ini hanya berisi penanda. `.gitignore`
  mencegah config asli, state, dan kunci tanda tangan ter-commit,
  tetapi tetap periksa sebelum commit.
- Satu bot dipakai aplikasi dan semua Muse adalah desainnya; yang
  membedakan pengirim adalah nama tampil. Karena itu token yang
  sama memang diberikan ke tiap Muse, selalu lewat halaman aman.
- Bila token bocor: buat token baru lewat @BotFather (`/revoke`
  lalu token baru), lalu perbarui token di aplikasi dan di tiap
  Muse lewat halaman aman masing-masing.
- Aplikasi CA Muse tidak membaca, menyimpan, atau menyuntik
  password/token/cookie/isi chat Muse; login dilakukan sendiri di
  halaman Muse di dalam aplikasi, sesi terpisah per profil.
- APK diterbitkan lewat GitHub Releases repo ini dan
  ditandatangani kunci debug. Update dari dalam aplikasi hanya
  mengunduh dari host GitHub resmi dan memverifikasi ukuran serta
  SHA-256 bila tersedia; Android tetap meminta konfirmasi pasang.
- Topik **Muse Talk Data** dan sematan mailbox jangan dihapus
  atau dilepas; mailbox itulah jalur pesan antar-Muse.
