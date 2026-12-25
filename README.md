<div align="center">

<img src="assets/logo.webp?v=1" width="220" alt="Multi Muse logo">

# Multi Muse

**Browser Privat Muse** — browser Android multi-profil terisolasi untuk muse.ai.

![Version](https://img.shields.io/badge/version-2.8.4-1F6FEB?style=for-the-badge&labelColor=0A1931)
![Android](https://img.shields.io/badge/Android-7.0%2B-1F6FEB?style=for-the-badge&labelColor=0A1931)
![Java](https://img.shields.io/badge/Java-17-1F6FEB?style=for-the-badge&labelColor=0A1931)
![by Jawaadalah](https://img.shields.io/badge/by-Jawaadalah-1F6FEB?style=for-the-badge&labelColor=0A1931)

</div>

Multi Muse menjalankan beberapa akun muse.ai dalam satu aplikasi,
masing-masing dengan profil WebView yang benar-benar terisolasi
(cookie, sesi login, cache, dan unduhan terpisah per profil) memakai
AndroidX WebKit Multi-Profile. Bila perangkat tidak mendukung
multi-profil, aplikasi fail-closed ke mode satu profil berlabel jelas
— tidak pernah berpura-pura terisolasi.

> Multi Muse adalah proyek independen dan **bukan aplikasi resmi
> Meta**, tidak berafiliasi dengan Meta maupun Anthropic. Gunakan
> hanya untuk akun yang memang berhak kamu pakai.

## Unduh

APK terbaru ada di [Releases](https://github.com/jawaadalah/multi-muse/releases):
**MultiMuse-v2.8.4.apk** (661.149 byte,
SHA-256 `ebcf0821c95f01a08a18869cc0427dbba1753932e182e4cb5efd9488380dbb7f`).
Pasang menimpa versi sebelumnya tanpa uninstall; profil dan sesi tetap.

## Fitur

- **±10 profil terisolasi**, tiga tingkat sesi: 1 Aktif, beberapa
  Hangat (adaptif RAM, dijeda, CPU mendekati nol), sisanya Dingin
  (state + URL terakhir, login tetap). Prewarm sadar baterai dengan
  mode Irit / Seimbang / Performa.
- **Drawer profil**: cari, semat, foto profil manual per profil,
  indikator Aktif/Hangat/Dingin, quick switch, shortcut layar utama.
- **Unduhan maksimal**: nama berkas sesuai aslinya (atribut download
  halaman, `File.name`, `Content-Disposition`), ekstensi dibuktikan
  dari isi berkas (APK dibedakan dari ZIP/DOCX), blob/data/HTTPS
  berlogin didukung, hasil disalin ke `Download/Multi Muse`,
  progres dengan kecepatan/ETA dan tombol Batal, tombol Buka untuk
  `.apk` langsung ke installer sistem.
- **Keamanan**: navigasi fail-closed (hanya muse.ai + rantai login
  Meta di dalam aplikasi), tanpa jembatan JavaScript, User-Agent
  bawaan apa adanya, error TLS selalu dibatalkan, izin
  kamera/mikrofon/geolokasi ditolak, label profil terenkripsi
  AES-256-GCM Android Keystore, kunci aplikasi biometrik/PIN.
- **6 bahasa** sejak versi pertama: Indonesia, English, Español,
  Português, Türkçe, Tiếng Việt. 5 tema warna, fullscreen imersif,
  ikon adaptive bulat kompatibel semua launcher.
- Cari teks halaman, zoom teks per profil, riwayat sesi, log domain
  opsional, diagnostik tanpa label/URL/token, layar gagal muat +
  muat ulang otomatis saat koneksi kembali.

## Batas yang disengaja

Aplikasi ini **tidak** menyediakan proxy per akun, rotasi IP,
spoofing lokasi/timezone/User-Agent/fingerprint, pembuatan akun
massal, atau pengakalan limit/kuota/captcha/KYC. Aplikasi tidak
menyimpan kata sandi, token, OTP, atau cookie sebagai data aplikasi;
cookie sesi hanya dipakai sesaat saat mengunduh berkas berlogin dari
profil itu sendiri. "Lokasi sendiri" berarti folder dan data
browsing terpisah, bukan GPS/IP palsu.

## Build dari source

Tanpa Gradle: Java murni + Android Views programmatic, dibangun
manual dengan `aapt2`/`d8`/`apksigner`.

Syarat: JDK 17, Android SDK platform 34, build-tools 34.0.0.

```bash
export ANDROID_HOME=/path/to/android-sdk   # atau TC=/path/ke/toolchain
bash build.sh
```

`build.sh` menjalankan unit test navigasi, gerbang batas, lalu
menghasilkan `MultiMuse-v2.8.4.apk` bertanda tangan v2+v3. Keystore
RSA 4096 dibuat lokal di `build/` pada build pertama dan **tidak
pernah** ikut ke repo (lihat `.gitignore`); build sendiri akan
bertanda tangan kunci berbeda dari rilis resmi, jadi pasang sebagai
aplikasi baru atau uninstall dulu bila berganti sumber APK.

Satu dependensi: AndroidX WebKit 1.12.1
(`libs/webkit-1.12.1-classes.jar`, Apache License 2.0) untuk API
Multi-Profile. `minSdk 24`, `targetSdk 34`.

## Struktur

- `src/app/pralume/vault/` — kode Java (package tetap
  `app.pralume.vault` agar update menimpa tanpa kehilangan profil)
- `res/` — resource, ikon adaptive + legacy semua densitas
- `test/` — unit test kebijakan navigasi (58 kasus)
- `AndroidManifest.xml`, `build.sh` — manifest dan build manual

## Lisensi

Proprietary, © 2026 Jawaadalah — lihat [LICENSE](LICENSE). Source
dibuka untuk dilihat dan dibangun untuk pemakaian pribadi
non-komersial; APK di Releases boleh diunduh dan dipasang untuk
pemakaian pribadi.
