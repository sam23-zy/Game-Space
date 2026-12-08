# Game Space

Game booster Android bertema **merah + dark, gaya kaca (glassmorphism)**, ditenagai **Shizuku**, **Root (su)** dan **LibADB (`libadb.so`)**.
Ukuran APK release ±3,6 MB (tanpa libadb) · minSdk 24 (Android 7) · targetSdk 36.

| Home | List Apps | Settings |
|---|---|---|
| ![](docs/screenshots/home.jpg) | ![](docs/screenshots/apps.jpg) | ![](docs/screenshots/settings.jpg) |

| Game Space: Select Game | Performance |
|---|---|
| ![](docs/screenshots/gs_games.jpg) | ![](docs/screenshots/gs_performance.jpg) |
| **Battery** | **Tuning (per game)** |
| ![](docs/screenshots/gs_battery.jpg) | ![](docs/screenshots/gs_tune.jpg) |
| **Light Texture (halaman sendiri, dibuka dari Select Game)** | **Tools: Game compile (Full / Balanced, status live)** |
| ![](docs/screenshots/gs_texture.jpg) | ![](docs/screenshots/tool_compile.jpg) |
| **Tools: Cleaner (hasil Clean RAM)** | |
| ![](docs/screenshots/tool_clean_done.jpg) | |

## Alur

1. **Home**: kartu **Enter Game Space** (status core, Stamina, jumlah game, status sesi), 3 *core permission*
   (Shizuku / Root / LibADB, otomatis diciutkan setelah salah satu aktif), **Game Library** (maks 20 game) dan **Last Played**.
   Game Space terkunci sampai **minimal satu core permission** diizinkan.
2. **List Apps**: semua aplikasi launcher (filter *Games*, pencarian). Tap untuk add/remove ke Game Library.
3. **Game Space** (Activity horizontal, inti aplikasi) dengan menu kiri (Games / Performance / Battery / Tuning).
   Setiap kali Game Space dibuka lagi, core dicek ulang (Shizuku, root, koneksi LibADB, dan shell benar-benar menjawab).
   Kalau tidak ada core yang aktif, muncul dialog untuk meminta izin core lagi.
   - **Select Game**: cover game, strip info (suhu, CPU GHz, ping, skor performance, baterai), tombol **Light Texture** dan **PLAY**.
   - **Performance**: tab CPU / GPU / RAM / FPS dengan grafik 60 detik, **Clear RAM**, daftar *heavy background apps* + tombol Stop.
     GPU dibaca dari node Adreno / Mali / Exynos / MediaTek / devfreq (langsung, atau lewat core). Kalau HP menyembunyikan
     beban GPU, tampil clock GPU (MHz) atau **Hidden** dengan penjelasan (biasanya bisa dibaca dengan Root).
     FPS memakai penghitung SurfaceFlinger, dengan cadangan timestamp frame (`--latency`) untuk ROM yang tidak mendukungnya.
   - **Battery**: %, sisa waktu, suhu / voltase / arus / health, gauge suhu sesi (start/avg/max), Battery Saver, info charging (watt).
   - **Tuning** (per game): refresh rate, color saturation (0.8–2.0x), color mode, resolusi game (50–100%), FPS limit, 4x MSAA,
     graphics driver (Default / Game Driver / ANGLE), Game Mode (Standard / Boost / Saver), fixed performance, animasi sistem,
     plus semua toggle Network / Focus / Root Boost / Monitor dan Tools.
   - **Tools** (di Tuning): tool yang mirip digabung jadi **satu kartu dan satu halaman**:
     - **Game compile**: Full (AOT `speed`) / Balanced (`speed-profile`).
       Status: *compiler filter* game sekarang + artinya, dan alasan compile terakhir.
     - **Cleaner**: Game cache / All caches / RAM / Stop game. Status: storage kosong, RAM tersedia, ukuran cache game, proses game.
     - **System maintenance**: Storage TRIM / Battery stats. Status: resolusi & density (default atau diubah),
       maintenance terakhir, buffer riwayat baterai, level & suhu baterai.

     Tidak ada tombol reset terpisah di Tools: semua reset lewat **Reset to default** di Tuning, yang juga mengembalikan
     resolusi/density yang diubah dan membatalkan compile AOT manual (hanya kalau compile terakhir dibuat lewat tool).

     **Status terkini** dibaca ulang setiap halaman/kartu dibuka, saat game atau core berubah, setelah tugas selesai, dan lewat tombol ↻.
     Data yang butuh shell tampil **Unknown** kalau core (Shizuku / Root / LibADB) tidak aktif; storage, RAM dan baterai tetap terbaca.
     Saat dijalankan: langkah live, status (READY / RUNNING / DONE / FAILED), cincin progres + timer, log perintah, dan hasil
     sebelum → sesudah. Tugas tetap berjalan walau halaman ditutup.
   - **Light Texture**: halaman penuh tersendiri yang hanya dibuka dari tombol *Light Texture* di Select Game
     (tidak ada di menu). Preset Smooth / Retro / Full Blocky / Custom, slider detail (Original → Extreme),
     Sharp Pixels, Hard Distance Steps, preview langsung, aktif per game.
4. Setting yang dipilih **baru aktif setelah PLAY**. Muncul notifikasi berisi daftar fitur yang aktif, dengan tombol **DISABLE ALL**.
5. Saat game ditutup (proses mati) semua fitur **otomatis mati** dan setting dikembalikan seperti semula.
   Opsional: auto-off setelah 30 detik game di background (Settings).
6. **Stamina**: maksimal 120, setiap PLAY memakai 60. Regenerasi +1 setiap 3 menit,
   atau tonton iklan *rewarded interstitial* untuk **+30** (tombol ＋ di Stamina). Iklan hanya tampil kalau user menekan WATCH.

Semua perubahan dicatat dalam *revert journal*. Jika aplikasi crash atau di-force-stop saat sesi berjalan,
setting dikembalikan otomatis begitu core tersedia lagi (atau lewat **Settings › Emergency restore**).

## Cara kerja fitur

**Light Texture**: game dirutekan ke ANGLE (`angle_gl_driver_selection_pkgs`), lalu
`debug.angle.feature_overrides_enabled` diisi `forceTextureLodOffsetN` (1–4) dan opsional `forceNearestFiltering` /
`forceNearestMipFiltering`. Hanya untuk game OpenGL ES (bukan Vulkan), Android 10+.

**Graphics**: resolusi game + FPS limit lewat `cmd game set --downscale/--fps` (Android 13+, fallback `wm size`/`wm density`),
saturasi lewat SurfaceFlinger (`service call SurfaceFlinger 1022`), `display_color_mode`, peak/min refresh rate,
MSAA (`debug.egl.force_msaa`), Game Driver (`updatable_driver_production_opt_in_apps`), HWUI Vulkan, lock landscape, brightness.

**Performance**: `cmd game mode`, `cmd power set-fixed-performance-mode-enabled`, animasi sistem, thermal override,
kill background, protect game process, disable doze, battery saver on/off.

**Network**: Wi-Fi low latency, stop background scans, Private DNS, disable data saver.

**Focus**: Do Not Disturb, block heads-up, screen always on, touch boost, disable haptics.

**Root Boost**: CPU governor, GPU max clock, top-app boost, big-core affinity, priority, drop caches, I/O boost.

**Monitor**: floating HUD di atas game (FPS, CPU, GPU, suhu, RAM, baterai, ping, timer).

Fitur yang tidak didukung (Android terlalu lama / perlu root) otomatis redup, dan di notifikasi ditandai ✖ beserta alasannya.

## Core permission

| Core | Cara |
|---|---|
| **Shizuku** | Install & start [Shizuku](https://shizuku.rikka.app/) (wireless debugging atau root), lalu tap **GRANT**. Shell berjalan sebagai uid 2000 (atau 0 jika Shizuku di-start dengan root). |
| **Root (su)** | Magisk / KernelSU / APatch. Tap **REQUEST**. Satu shell `su` persisten (tidak muncul toast per perintah). |
| **LibADB** | Binary `adb` untuk Android dibundel sebagai `lib/<abi>/libadb.so` dan dijalankan dari `nativeLibraryDir`. Aktifkan *Wireless debugging*, tap **SETUP › PAIR VIA NOTIFICATION**, buka *Pair device with pairing code*, lalu ketik kodenya **langsung di notifikasi** (port ditemukan otomatis lewat mDNS). Setelah itu Game Space auto-connect ke `127.0.0.1:<port>`. Pairing manual dan legacy `adb tcpip 5555` juga didukung. |

Prioritas otomatis: Root › Shizuku › LibADB (bisa diubah di Settings).

## Build (GitHub Actions)

Workflow `.github/workflows/android.yml` berjalan di setiap push / PR / manual (*Run workflow*):

1. `scripts/fetch-libadb.sh` mengunduh `adb` statis untuk Android (default dari release `lzhiyong/android-sdk-tools`) ke
   `app/src/main/jniLibs/<abi>/libadb.so`. Jika gagal, build tetap jalan, hanya core LibADB yang nonaktif.
   Sumber lain bisa diatur lewat *repository variables* `LIBADB_URL_ARM64_V8A`, `LIBADB_URL_ARMEABI_V7A`,
   `LIBADB_URL_X86_64`, `LIBADB_URL_X86` (URL zip/tar berisi `adb`, atau binary langsung), atau commit sendiri file `libadb.so`
   ke `app/src/main/jniLibs/<abi>/`.
2. `assembleRelease bundleRelease`: **1 APK** (universal, langsung install) + **1 AAB** untuk Play Store.
4. Hasil diunggah sebagai artifact **GameSpace-&lt;versi&gt;**. Push tag `v1.2.3` akan sekaligus membuat GitHub Release berisi semua APK/AAB.

### Iklan (AdMob)

Default memakai ID **test** dari Google. Sebelum publish, isi *repository variables* `ADMOB_APP_ID`
(`ca-app-pub-xxx~yyy`) dan `ADMOB_REWARDED_ID` (unit *Rewarded interstitial*, `ca-app-pub-xxx/zzz`).
Form persetujuan (UMP) untuk user EEA/UK muncul otomatis; opsi privasi iklan ada di Settings jika diwajibkan.

### Signing

Tanpa secrets, APK ditandatangani dengan debug key (bisa diinstall, **tidak** untuk Play Store).
Untuk Play Store, buat keystore lalu isi secrets repo `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`:

```bash
keytool -genkeypair -v -keystore release.jks -alias gamespace -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 release.jks   # -> KEYSTORE_BASE64
```

### Build lokal

```bash
./gradlew assembleRelease bundleRelease   # APK + AAB
```
Butuh JDK 17+ dan Android SDK 36.

## Catatan Play Store

- Tanpa `QUERY_ALL_PACKAGES`: daftar app memakai `<queries>` intent launcher.
- Foreground service bertipe `specialUse`, alasan sudah ditulis di manifest (`PROPERTY_SPECIAL_USE_FGS_SUBTYPE`); isi juga deklarasinya di Play Console.
- Izin milik aplikasi sendiri (notifikasi, tampil di atas aplikasi lain, baterai tanpa batasan) **tidak pernah** diberikan lewat shell
  (`pm grant` / `appops`). Semua diminta lewat dialog dan halaman pengaturan resmi Android di **Settings › App permissions**.
- `SYSTEM_ALERT_WINDOW` hanya untuk HUD in-game (opsional).
- Aplikasi berisi iklan (Google Mobile Ads): centang *Contains ads* di Play Console, isi formulir Data safety
  (Advertising ID dipakai oleh SDK iklan), dan siapkan *privacy policy*. Selain itu hanya ping TCP ke `1.1.1.1:443` untuk mengukur latency.
- `applicationId` saat ini `com.zy.gamespace`. Ganti di `app/build.gradle.kts` sebelum publish jika perlu.
- Setiap tweak memakai perintah standar Android (`settings`, `cmd`, `wm`, `setprop debug.*`, sysfs untuk root). Hasilnya bisa berbeda per vendor/ROM.
