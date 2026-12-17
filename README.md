# ID Reset Master

Aplikasi Android **khusus perangkat ROOT** untuk **mereset / me-refresh total
Device ID** (Android ID, Serial, GSF ID, IMEI, MAC Wi-Fi, MAC Bluetooth, Build
properties) dengan **sekali klik** — tanpa perlu factory reset.

Dirancang agar juga berjalan mulus di dalam **VMOS / Virtual Master / ROM
virtual lain yang sudah di-root**, serta di perangkat fisik yang di-root dengan
Magisk, KernelSU, atau SuperSU.

---

## ✨ Fitur

| Fitur | Keterangan |
|-------|------------|
| **Reset Total 1 Klik** | Menulis ulang semua identifier langsung ke location aslinya lewat `su`. |
| **ID Baru, Bukan Lama** | Setiap nilai diganti dengan yang benar-benar baru (hex 16, MAC acak locally-administered, IMEI Luhn-valid, dsb). |
| **Verifikasi Otomatis** | Setiap item dibaca-ulang setelah ditulis; status `OK` hanya bila perubahan benar-benar terlihat. |
| **Backup & Restore** | ID asli otomatis di-backup sebelum reset dan bisa dikembalikan. |
| **Mode Lanjutan** | Bersihkan data GSF, resetprop, advertising ID, bersihkan Play Services. |
| **Ekspor Laporan** | Laporan lengkap (lama → baru + status) disimpan sebagai file teks. |
| **Anti-Freeze** | Semua operasi root di thread latar; UI tetap responsif. |
| **Root Gate** | Aplikasi menolak bekerja bila tidak ada akses root, dan menjelaskan caranya. |

---

## 🔧 Persyaratan

- Android 5.0 (API 21) ke atas
- **Akses root aktif** (Magisk / KernelSU / SuperSU / ROM virtual ber-root)
- `sqlite3` (opsional, untuk menulis GSF ID dan database settings langsung)
- `resetprop` dari Magisk (opsional, untuk menulis system properties)

> Tanpa `sqlite3`/`resetprop`, aplikasi tetap berjalan menggunakan jalur
> `settings` dan `setprop`, lalu melaporkan secara jujur item mana yang berhasil.

---

## 🚀 Cara Build

Ada **3 cara**. Cara paling mudah & 100% online adalah **GitHub Actions**.

### ⭐ Cara 1 — GitHub Actions (paling mudah, tanpa PC)

Workflow sudah disiapkan di `.github/workflows/buildapk.yml`.

1. Buat repositori baru di GitHub (boleh Public).
2. Unggah **seluruh isi folder `IDResetMaster`** ke repo tersebut
   (harus ada `gradlew`, `gradle/wrapper/`, `app/`, `.github/` di root repo).
3. Setiap kali Anda `push`, GitHub otomatis menjalankan build. Anda juga bisa
   menjalankannya manual: tab **Actions ▸ Build APK ▸ Run workflow**.
4. Setelah selesai (ikon ✅ hijau), buka run tersebut → bagian **Artifacts** →
   unduh **`build-result`**. Isinya `app-debug.apk` siap instal.
   Bila build **gagal** (❌), artifact `build-result` tetap tersedia dan
   berisi `build-output.log` — unduh file itu untuk melihat/pembagikan error.

Apa yang dilakukan otomatis oleh workflow:
- menyiapkan **JDK 17** dulu (untuk tool `sdkmanager`), lalu **JDK 11** untuk Gradle
- menyiapkan **Android SDK** + `platforms;android-33` + `build-tools;33.0.2`
- meng-cache Gradle agar build berikutnya cepat
- menjalankan `./gradlew assembleDebug` dan mengunggah APK sebagai artifact
- mengunggah **`build-output.log`** saat build gagal (agar error mudah dibaca)

### Cara 2 — Android Studio
1. `File ▸ Open` → pilih folder `IDResetMaster`.
2. Tunggu Gradle sync (butuh internet sekali untuk mengunduh dependensi).
3. `Build ▸ Build Bundle(s)/APK(s) ▸ Build APK(s)`.
4. APK ada di `app/build/outputs/apk/debug/`.

### Cara 3 — Command line
```bash
# pastikan JAVA_HOME (JDK 11) & Android SDK sudah diset
./gradlew assembleDebug        # APK debug
./gradlew assembleRelease      # APK release (perlu signing config)
```

### Versi toolchain
| Komponen | Versi | Alasan |
|----------|-------|--------|
| Gradle | 7.4.2 | Cocok dengan AGP 7.3.x |
| Android Gradle Plugin | 7.3.1 | Rilis terbaru yang berjalan di Gradle 7.4.x |
| JDK | 11 | Syarat AGP 7.3 |
| compileSdk / targetSdk | 33 | Cocok dengan AGP 7.3 |
| buildToolsVersion | 33.0.2 | Dipasang eksplisit agar cocok dengan CI |

> `gradle-wrapper.jar` **sudah disertakan** (versi resmi 7.4.2) sehingga
> `./gradlew` langsung bisa dipakai tanpa langkah tambahan — juga di CI.

---

## 📖 Cara Pakai

1. Instal APK di perangkat/virtual yang **sudah di-root**.
2. Buka aplikasi → splash akan memeriksa root.
3. Bila root diberikan, dashboard terbuka dan menampilkan semua ID saat ini.
4. Tekan **RESET TOTAL SEKARANG** → konfirmasi **YES, RESET TOTAL**.
5. Tunggu proses; setiap item berubah status menjadi **OK** beserta nilai baru.
6. **Reboot** disarankan agar semua perubahan aktif sepenuhnya.

---

## ⚠️ Catatan penting (jujur & realistis)

Hasil reset **berbeda-beda tergantung ROM dan tingkat root**:

- **Android ID, Serial, Build props** → umumnya berhasil dengan `resetprop`.
- **GSF ID** → membutuhkan `sqlite3` dan database GSF (buat akun/buka Play dulu).
- **IMEI** → dilindungi layer radio/NV. Banyak ROM modern dan emulator
  mengunci ini; aplikasi mencoba semua jalur yang tersedia (property + file
  NVRAM MediaTek) lalu melaporkan status sebenarnya.
- **MAC address** → bergantung dukungan kernel untuk mengubah alamat interface.

Aplikasi **tidak pernah memalsukan hasil** — item yang gagal ditandai `GAGAL`
beserta alasannya, dan backup memungkinkan Anda kembali ke keadaan semula.

---

## 📂 Struktur

```
IDResetMaster/
├── app/
│   ├── build.gradle
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/khusus/deviceidreset/
│       │   ├── core/      SuShell, RootManager, DeviceReader, IdFactory, ResetEngine
│       │   ├── model/     IdItem
│       │   ├── ui/        SplashActivity, MainActivity, NoRootActivity, IdAdapter
│       │   └── util/      ReportExporter
│       └── res/           layout, drawable, values, xml
├── .github/workflows/
│   └── buildapk.yml       → workflow GitHub Actions
├── build.gradle
├── settings.gradle
├── gradle.properties
├── gradlew / gradlew.bat
└── gradle/wrapper/        gradle-wrapper.jar + .properties
```

---

## 🛡️ Privasi

Semua operasi berjalan **lokal di perangkat**. Tidak ada data yang dikirim ke
mana pun. Izin `INTERNET` hanya diperlukan oleh komponen AndroidX bila ada
pemeriksaan library; aplikasi sendiri tidak mengirim apa pun.

---

*Dibuat untuk keperluan teknis: pengujian aplikasi, privasi, dan lingkungan
virtual. Gunakan secara bertanggung jawab dan sesuai hukum yang berlaku.*
