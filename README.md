# Worker Gradle - APK Builder System

Sistem build Gradle custom untuk membangun APK dari project `apk 2`.
Didesain untuk di-zip, di-upload ke GitHub (raw), dan dijalankan di panel **Pterodactyl**.

## Fitur Customizable

- **Nama APK** (`app_name`)
- **Package Name** (`applicationId` / `namespace`)
- **Version** (`versionCode` dan `versionName`)
- **Icon APK** (`ic_launcher` di mipmap)

## Struktur Folder

```
worker gradle/
├── gradlew                  # Gradle wrapper (Linux/Mac)
├── gradlew.bat              # Gradle wrapper (Windows)
├── gradle/
│   └── wrapper/
│       ├── gradle-wrapper.properties
│       └── gradle-wrapper.jar
├── build.gradle.kts         # Root build config
├── settings.gradle.kts      # Project settings
├── gradle.properties        # Gradle JVM & Android settings
├── gradle/
│   └── libs.versions.toml   # Dependency versions & plugins
├── app/
│   ├── build.gradle.kts     # App module build config
│   ├── proguard-rules.pro   # R8/Proguard rules
│   └── src/
│       └── main/
│           ├── AndroidManifest.xml      # Manifest dengan placeholder
│           ├── res/
│           │   ├── values/
│           │   │   ├── strings.xml      # App name placeholder
│           │   │   ├── colors.xml
│           │   │   └── themes.xml
│           │   ├── mipmap-anydpi-v26/   # Ikon launcher (vector)
│           │   ├── mipmap-hdpi/         # Ikon placeholder
│           │   ├── mipmap-mdpi/
│           │   ├── mipmap-xhdpi/
│           │   ├── mipmap-xxhdpi/
│           │   └── mipmap-xxxhdpi/
│           └── java/
│               └── com/app/bypass/pro/
│                   └── MainActivity.kt  # Placeholder activity
├── build.sh                 # Script build otomatis dengan substitusi placeholder
├── config.env.example       # Contoh konfigurasi environment
└── README.md
```

## Cara Pakai di Pterodactyl

### 1. Siapkan Server Pterodactyl
Buat server dengan container yang mendukung:
- **Java JDK 17** (atau lebih baru)
- **Android SDK** (command line tools, build-tools, platform-36)
- **ANDROID_HOME** atau **sdkmanager** terpasang

### 2. Upload & Ekstrak
- Zip folder `worker gradle` ini
- Upload ke GitHub repository (public)
- Ambil link raw dari `build.sh` dan `config.env.example`

### 3. Konfigurasi di Pterodactyl
Di panel Pterodactyl, masuk ke **Variables** / **Environment**, isi:

| Variable | Contoh Nilai | Keterangan |
|----------|-------------|------------|
| `APP_NAME` | `MyApp` | Nama aplikasi yang tampil di launcher |
| `PACKAGE_NAME` | `com.mycompany.myapp` | Package ID aplikasi |
| `VERSION_CODE` | `1` | Version code (angka) |
| `VERSION_NAME` | `1.0.0` | Version name (string) |
| `ICON_URL` | `https://raw.githubusercontent.com/user/repo/main/icon.png` | URL ikon (opsional) |
| `BUILD_TYPE` | `release` | `release` atau `debug` |

### 4. Jalankan Build
Di console/terminal Pterodactyl:

```bash
# Masuk ke direktori worker gradle
cd /home/container/worker\ gradle

# Berikan izin eksekusi
chmod +x gradlew build.sh

# Jalankan build
./build.sh
```

APK hasil build akan ada di:
```
app/build/outputs/apk/release/app-release.apk
```
atau
```
app/build/outputs/apk/debug/app-debug.apk
```

## Contoh config.env

```bash
APP_NAME="My Custom App"
PACKAGE_NAME="com.example.myapp"
VERSION_CODE=1
VERSION_NAME="1.0.0"
BUILD_TYPE=release
```

## Catatan Penting

- Folder ini hanya berisi **sistem build Gradle**, bukan source code lengkap APK 2.
- Untuk mengganti ikon, letakkan file PNG ikon di `app/src/main/res/mipmap-*/ic_launcher.png` atau gunakan `ICON_URL`.
- Semua placeholder menggunakan format `{{NAMA_VARIABLE}}` dan akan diganti otomatis oleh `build.sh`.
- Pastikan Android SDK terpasang di container Pterodactyl sebelum build.
