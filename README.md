# Tasky - Android Productivity & AI Collaboration App

**Tasky** adalah aplikasi Android modern yang dirancang untuk meningkatkan produktivitas harian Anda. Aplikasi ini menggabungkan manajemen tugas, kalender, catatan cerdas, kolaborasi grup, serta asisten AI privat dalam satu platform terintegrasi. Dibangun menggunakan **Jetpack Compose** dan **Firebase**.

---

## 🚀 Fitur Utama

- **📊 Dashboard & Manajemen Tugas**: Kelola tugas (tasks) dan kebiasaan (habits) harian secara dinamis dan efisien.
- **📅 Kalender Terintegrasi**: Visualisasikan agenda, tugas, dan jadwal dalam tampilan kalender yang interaktif.
- **📝 Catatan Cerdas (Notes)**: Tulis dan kelola catatan penting dengan dukungan ekstraksi teks dari dokumen PDF (didukung oleh iTextG).
- **💬 Group Chat & Kolaborasi**: Berkolaborasi dengan anggota tim atau kelompok melalui fitur obrolan grup secara real-time.
- **🤖 Private AI Chat**: Integrasi langsung dengan LLM populer seperti **Gemini**, **OpenAI**, atau **Custom OpenAI-compatible API** (seperti DeepSeek). Chatting secara pribadi dengan asisten AI tanpa perantara server ketiga.
- **🎨 Modern UI & Jetpack Compose**: Tampilan modern, responsif, dan mendukung tema gelap/terang dinamis.

---

## 🔒 Keamanan & API Key (PENTING!)

Untuk menjaga keamanan proyek ini saat di-push ke GitHub, repositori ini telah dikonfigurasi dengan `.gitignore` yang ketat agar tidak membocorkan data sensitif:

1. **Firebase Configuration (`google-services.json`)**:
   - File konfigurasi Firebase berisi API keys & Client IDs untuk autentikasi dan database.
   - File ini **diabaikan secara otomatis** dari Git (`app/google-services.json`).
   - Jika Anda melakukan clone pada proyek ini, Anda harus membuat proyek Firebase baru dan mengunduh `google-services.json` Anda sendiri ke dalam folder `app/`.

2. **Kunci API AI (Gemini / OpenAI / Custom)**:
   - **TIDAK ADA kunci API yang di-hardcode** di dalam repositori ini.
   - Kunci API diinput oleh admin/pengguna secara dinamis melalui halaman **Profile / Settings** di dalam aplikasi dan disimpan dengan aman di database Firestore Anda.

3. **Android Keystore / Kunci Tanda Tangan (`keystorepath/`)**:
   - File keystore (`tasky-key`) yang digunakan untuk menandatangani (sign) aplikasi telah diamankan dalam folder `keystorepath/` dan **diabaikan secara otomatis** oleh Git.

---

## 🛠️ Prasyarat (Prerequisites)

Sebelum menjalankan aplikasi, pastikan Anda telah menyiapkan:

- **Android Studio** (Disarankan versi terbaru, misalnya Jellyfish/Koala atau lebih baru)
- **Android SDK** minimal level 26 (Android 8.0 Oreo)
- **Java Development Kit (JDK)** versi 21
- **Gradle** (Konfigurasi menggunakan Gradle Kotlin DSL `.kts`)

---

## ⚙️ Cara Menjalankan Proyek Secara Lokal

1. **Clone Repositori**:
   ```bash
   git clone https://github.com/username/tasky.git
   cd tasky
   ```

2. **Siapkan Proyek Firebase**:
   - Buat proyek baru di [Firebase Console](https://console.firebase.google.com/).
   - Aktifkan layanan berikut:
     - **Firebase Authentication** (Gunakan metode Email/Password).
     - **Cloud Firestore Database** (Buat dalam test mode / aturan keamanan yang sesuai).
     - **Firebase Storage** (Untuk menyimpan berkas/gambar obrolan).
   - Tambahkan aplikasi Android ke proyek Firebase Anda dengan nama paket: `com.philip.tasky`.
   - Unduh file `google-services.json` dan letakkan di direktori:
     ```
     tasky/app/google-services.json
     ```

3. **Buka di Android Studio**:
   - Buka Android Studio, pilih **File > Open**, lalu arahkan ke direktori proyek `tasky`.
   - Tunggu hingga Gradle Sync selesai.

4. **Jalankan Aplikasi**:
   - Hubungkan perangkat fisik Android dengan USB Debugging aktif, atau gunakan Android Virtual Device (Emulator).
   - Klik tombol **Run** (Ikon Play hijau) di Android Studio.

---

## 📁 Struktur Folder Utama

```text
Tasky/
├── app/
│   ├── src/main/
│   │   ├── java/com/philip/tasky/
│   │   │   ├── data/          # Firestore & Repository Local
│   │   │   ├── model/         # Data Class (Task, Note, Message, Group, dll.)
│   │   │   ├── network/       # Klien HTTP untuk AI (AiClient.kt)
│   │   │   ├── ui/            # Jetpack Compose Screens, Components, & Themes
│   │   │   └── viewmodel/     # ViewModel untuk manajemen State UI
│   │   └── AndroidManifest.xml
│   └── build.gradle.kts
├── keystorepath/              # Lokasi Keystore (Diabaikan oleh Git)
├── gradle/
├── build.gradle.kts
├── settings.gradle.kts
└── .gitignore                 # Konfigurasi file yang diabaikan
```

---

## 🤝 Kontribusi

Kontribusi selalu diterima! Jika Anda ingin meningkatkan performa atau menambahkan fitur baru:
1. Fork repositori ini.
2. Buat branch fitur baru (`git checkout -b fitur-keren`).
3. Commit perubahan Anda (`git commit -m 'Menambahkan fitur keren'`).
4. Push ke branch tersebut (`git push origin fitur-keren`).
5. Buat Pull Request.

---

## 📝 Lisensi

Proyek ini dibuat untuk keperluan pengembangan pribadi. Anda dapat menggunakannya dan memodifikasinya sesuai kebutuhan Anda.
