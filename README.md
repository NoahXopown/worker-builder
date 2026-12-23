# Worker Gradle — Bahan Build APK 2

Folder ini **hanya berisi bahan build Gradle + persiapan toolchain** untuk
pembangunan APK 2. **Tidak ada source code APK** di sini: tidak ada file `.kt`,
`AndroidManifest.xml`, resource `res/`, atau isi APK 2 lainnya.

Sumber tunggal APK 2 ada di:

```
A ( LineX V3 )/server 2/apk 2/app/src/main
```

`server 2/builder.js` mengambil 10 bahan build dari folder ini (raw GitHub
`NoahXopown/worker-builder@main`), lalu meng-overlay `apk 2/app/src/main`,
menerapkan patch, dan menjalankan `./gradlew` di workspace server.

## Isi Folder

```
worker gradle/
├── gradlew                              # Gradle wrapper Linux/Mac
├── gradlew.bat                          # Gradle wrapper Windows
├── gradle/
│   ├── wrapper/
│   │   ├── gradle-wrapper.properties    # Gradle 8.11.1
│   │   └── gradle-wrapper.jar
│   └── libs.versions.toml               # AGP 8.5.2, Kotlin 2.0.21
├── build.gradle.kts                     # Root build config
├── settings.gradle.kts                  # Project settings
├── gradle.properties                    # Gradle JVM & Android settings
├── app/
│   ├── build.gradle.kts                 # Template app module (di-generate ulang oleh builder.js)
│   └── proguard-rules.pro               # Aturan R8/Proguard dasar
├── build.sh                             # Cek toolchain + siapkan local.properties
├── config.env                           # JAVA_HOME / Android SDK / versi (aktif)
├── config.env.example                   # Contoh nilai config.env
├── worker.manifest.json                 # Manifest bahan build
└── README.md
```

Tidak ada `app/src/` di folder ini. Folder tersebut dibuat di workspace server
oleh `builder.js` dari `server 2/apk 2`.

## Toolchain

| Komponen | Versi / Lokasi |
|----------|----------------|
| Java | JDK 17+; auto-install bila belum ada |
| Android SDK | auto-install bila belum lengkap |
| Platform | `platforms/android-36` |
| Build-tools | `build-tools/36.0.2` |
| Gradle wrapper | 8.11.1 |
| AGP | 8.5.2 |
| Kotlin | 2.0.21 |
| compileSdk / targetSdk / minSdk | 36 / 36 / 23 |

Build nyata berjalan di GitHub Actions runner Ubuntu. JDK 17 dan Android SDK hanya dipasang di runner GitHub;
Pterodactyl tidak menginstal atau menyimpan toolchain tersebut. `server 2` membuat branch temporary,
memicu workflow `build-apk.yml`, mengambil artifact APK, lalu menghapus branch temporary.

## Konfigurasi

Salin `config.env.example` menjadi `config.env` (atau sesuaikan `config.env`):

```bash
JAVA_HOME="/usr/lib/jvm/java-17-openjdk-amd64"
ANDROID_HOME="/home/container/android-sdk"
ANDROID_SDK_ROOT="/home/container/android-sdk"
GRADLE_VERSION=8.11.1
AGP_VERSION=8.5.2
KOTLIN_VERSION=2.0.21
COMPILE_SDK=36
BUILD_TOOLS_VERSION=36.0.2
BUILD_TYPE=release
```

Tidak ada `APP_NAME`, `PACKAGE_NAME`, `VERSION_*`, atau `ICON_URL` di sini.
Semua identitas APK dikirim dari aplikasi (RAT BUILDER) ke endpoint server 2:

- `POST /api/build/trigger` (alias `POST /api/rat/build`)
- `GET  /api/build/status/:jobId`
- `GET  /api/build/download/:jobId`
- `GET  /api/build/config`

## Cara Pakai

Di folder `worker gradle`:

```bash
chmod +x gradlew build.sh
./build.sh
```

Tanpa argumen, `build.sh` akan:

1. Memuat `config.env`.
2. Memeriksa kelengkapan 10 bahan build.
3. Auto-install JDK 17 jika Java 17+ belum tersedia.
4. Auto-install Android commandline-tools, `platforms;android-36`, dan `build-tools;36.0.2` jika SDK belum lengkap.
5. Menulis `local.properties` berisi `sdk.dir`.
6. Memberi izin eksekusi `gradlew`.

Nonaktifkan provisioning dengan `AUTO_INSTALL_TOOLCHAIN=0 ./build.sh`.

Build Gradle hanya dijalankan bila source APK 2 sudah di-overlay ke
`app/src/main` (dilakukan otomatis oleh `server 2/builder.js`):

```bash
./build.sh --build
```

Karena folder ini sengaja tanpa source, `./build.sh --build` akan menolak
berjalan bila `app/src/main/AndroidManifest.xml` belum ada.

## Catatan Raw GitHub

Jika folder ini diunggah ke repo `NoahXopown/worker-builder` (branch `main`),
`builder.js` **hanya** mengunduh 10 file bahan build berikut dan mengabaikan
file lain (termasuk `app/src/main/**`, `README.md`, `build.sh`, `config.env`):

1. `gradlew`
2. `gradlew.bat`
3. `gradle/wrapper/gradle-wrapper.jar`
4. `gradle/wrapper/gradle-wrapper.properties`
5. `build.gradle.kts`
6. `settings.gradle.kts`
7. `gradle.properties`
8. `gradle/libs.versions.toml`
9. `app/build.gradle.kts`
10. `app/proguard-rules.pro`

`build.sh` lama yang berisi `GITHUB_PAT` / push ke GitHub sudah dihapus dan
tidak pernah dijalankan oleh server builder.
