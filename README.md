# Game Space

Game booster Android bertema **merah + dark, gaya kaca (glassmorphism)**, ditenagai **Shizuku**, **Root (su)** dan **LibADB (`libadb.so`)**.
Ukuran APK release ±1,2 MB (per-ABI, tanpa libadb) · minSdk 24 (Android 7) · targetSdk 36.

| Game Space (landscape) | Home | Settings |
|---|---|---|
| ![](docs/screenshots/gamespace.jpg) | ![](docs/screenshots/home.jpg) | ![](docs/screenshots/settings.jpg) |

## Alur

1. **Home**: status Stamina, 3 *core permission* (Shizuku / Root / LibADB), info device, dan tombol **OPEN GAME SPACE**.
   Tombol terkunci sampai **minimal satu core permission** diizinkan.
2. **List Apps**: semua aplikasi launcher (filter *Games*, pencarian). Tap untuk add/remove dari Game Space.
3. **Game Space** (Activity horizontal, inti aplikasi): daftar game yang sudah ditambahkan, semua fitur per kategori,
   info live (FPS, CPU %, MHz, GPU %, MHz, RAM, suhu CPU/baterai, baterai %, mA, V, ping) dan tombol **RUN GAME**.
4. Fitur yang dipilih **baru aktif setelah RUN GAME**. Muncul notifikasi berisi daftar fitur yang aktif, dengan tombol **DISABLE ALL**.
5. Saat game ditutup (proses mati) semua fitur **otomatis mati** dan setting dikembalikan seperti semula.
   Opsional: auto-off setelah 30 detik game di background (Settings).
6. **Stamina**: maksimal 120, setiap RUN GAME memakai 60. Regenerasi +1 setiap 3 menit.

Semua perubahan dicatat dalam *revert journal*. Jika aplikasi crash atau di-force-stop saat sesi berjalan,
setting dikembalikan otomatis begitu core tersedia lagi (atau lewat **Settings › Emergency restore**).

## Fitur

**Performance**: Game Mode Performance (`cmd game mode`), Sustained Performance (`cmd power set-fixed-performance-mode-enabled`),
Thermal Limit Unlock (`cmd thermalservice override-status`), Kill Background Apps (`am kill-all`),
Protect Game Process (deviceidle whitelist, standby bucket, set-inactive), Disable Doze, Disable Battery Saver.

**Graphics**: **Lightweight Texture** (Light 0.85 / Balanced 0.7 / Ultra Light 0.5: game downscale `cmd game set --downscale` di Android 13+,
resolusi global `wm size`/`wm density` di Android < 13, MSAA off), FPS Target 30–144 (`cmd game set --fps`),
Max Refresh Rate (peak/min refresh rate, dibatasi kemampuan layar), HD Graphics 4x MSAA, ANGLE renderer, Updatable GPU driver,
HWUI Vulkan, Disable Animations, Lock Landscape, Brightness Lock.

**Network**: Wi-Fi Low Latency + Hi-Perf mode, Stop Background Scans, Fast Private DNS (Cloudflare/Google/AdGuard), Disable Data Saver.

**Focus**: Do Not Disturb, Block Heads-up, Screen Always On, Touch Boost (+ vendor touch game mode jika root), Disable Haptics.

**Root Boost** (Root atau Shizuku mode root): CPU performance governor, GPU max clock (Adreno kgsl / Mali devfreq),
Top-App boost (schedtune / uclamp), Big-Core Affinity (`taskset` ke core besar), High Process Priority (`renice`/`ionice`),
Deep RAM Clean (drop_caches + compact), I/O Boost (read-ahead, iostats).

**Monitor**: Floating HUD di atas game (FPS, CPU, GPU, suhu, RAM, baterai + mA, ping, timer sesi), bisa digeser, mode Compact/Full.

**Tools** (sekali jalan): Boost RAM, Optimize Game (dex2oat `speed`), Reset compile, Clear game cache, Trim all caches,
Storage TRIM, Force stop, Reset display, Reset battery stats, Grant app permissions.
Ditambah **Shell Console** di Settings untuk menjalankan perintah apa saja lewat core yang aktif.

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
2. `assembleRelease`: APK per-ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) + `universal`.
3. `bundleRelease -PnoSplits`: `.aab` untuk Play Store.
4. Hasil diunggah sebagai artifact **GameSpace-&lt;versi&gt;**. Push tag `v1.2.3` akan sekaligus membuat GitHub Release berisi semua APK/AAB.

### Signing

Tanpa secrets, APK ditandatangani dengan debug key (bisa diinstall, **tidak** untuk Play Store).
Untuk Play Store, buat keystore lalu isi secrets repo `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`:

```bash
keytool -genkeypair -v -keystore release.jks -alias gamespace -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 release.jks   # -> KEYSTORE_BASE64
```

### Build lokal

```bash
./gradlew assembleRelease            # APK
./gradlew bundleRelease -PnoSplits   # AAB
```
Butuh JDK 17+ dan Android SDK 36.

## Catatan Play Store

- Tanpa `QUERY_ALL_PACKAGES`: daftar app memakai `<queries>` intent launcher.
- Foreground service bertipe `specialUse`, alasan sudah ditulis di manifest (`PROPERTY_SPECIAL_USE_FGS_SUBTYPE`); isi juga deklarasinya di Play Console.
- `SYSTEM_ALERT_WINDOW` hanya untuk HUD in-game (opsional).
- Siapkan *privacy policy*: aplikasi tidak mengumpulkan data; hanya ping TCP ke `1.1.1.1:443` untuk mengukur latency.
- `applicationId` saat ini `com.zy.gamespace`. Ganti di `app/build.gradle.kts` sebelum publish jika perlu.
- Setiap tweak memakai perintah standar Android (`settings`, `cmd`, `wm`, `setprop debug.*`, sysfs untuk root). Hasilnya bisa berbeda per vendor/ROM.
