#!/bin/bash
# =============================================================================
# Worker Gradle - APK Builder Script
# Didesain untuk dijalankan di panel Pterodactyl (container Linux)
# =============================================================================

set -e

# Warna output
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m' # No Color

echo -e "${BLUE}========================================${NC}"
echo -e "${BLUE}  Worker Gradle - APK Builder${NC}"
echo -e "${BLUE}========================================${NC}"

# --- Fungsi bantu ---
log_info()  { echo -e "${GREEN}[INFO]${NC}  $1"; }
log_warn()  { echo -e "${YELLOW}[WARN]${NC}  $1"; }
log_error() { echo -e "${RED}[ERROR]${NC} $1"; }

# --- Muat config.env jika ada ---
if [ -f "config.env" ]; then
    log_info "Memuat config.env..."
    set -a
    . ./config.env
    set +a
elif [ -f "config.env.example" ]; then
    log_warn "config.env tidak ditemukan, gunakan config.env.example sebagai referensi."
fi

# --- Ambil nilai dari environment variable atau default ---
APP_NAME="${APP_NAME:-My Custom App}"
PACKAGE_NAME="${PACKAGE_NAME:-com.example.myapp}"
VERSION_CODE="${VERSION_CODE:-1}"
VERSION_NAME="${VERSION_NAME:-1.0.0}"
BUILD_TYPE="${BUILD_TYPE:-release}"
ICON_URL="${ICON_URL:-}"

# Validasi package name (tidak boleh ada spasi atau karakter aneh)
if ! echo "$PACKAGE_NAME" | grep -qE '^[a-zA-Z_][a-zA-Z0-9_]*(\.[a-zA-Z_][a-zA-Z0-9_]*)*$'; then
    log_error "PACKAGE_NAME tidak valid: $PACKAGE_NAME"
    log_error "Harus format: com.contoh.namaapp (hanya huruf, angka, underscore, titik)"
    exit 1
fi

log_info "Konfigurasi build:"
log_info "  APP_NAME      = $APP_NAME"
log_info "  PACKAGE_NAME  = $PACKAGE_NAME"
log_info "  VERSION_CODE  = $VERSION_CODE"
log_info "  VERSION_NAME  = $VERSION_NAME"
log_info "  BUILD_TYPE    = $BUILD_TYPE"

# --- Fungsi substitusi placeholder ---
replace_placeholders() {
    local file="$1"
    if [ -f "$file" ]; then
        sed -i \
            -e "s/{{APP_NAME}}/$APP_NAME/g" \
            -e "s/{{PACKAGE_NAME}}/$PACKAGE_NAME/g" \
            -e "s/{{VERSION_CODE}}/$VERSION_CODE/g" \
            -e "s/{{VERSION_NAME}}/$VERSION_NAME/g" \
            "$file"
        log_info "  Diperbarui: $file"
    fi
}

log_info ""
log_info "Mengganti placeholder di semua file build..."

# Substitusi di file-file kunci
replace_placeholders "app/build.gradle.kts"
replace_placeholders "app/src/main/AndroidManifest.xml"
replace_placeholders "app/src/main/res/values/strings.xml"

# Substitusi di semua file Kotlin di bawah src/main/java
find app/src/main/java -type f -name "*.kt" -print0 | while IFS= read -r -d '' f; do
    replace_placeholders "$f"
done

# --- Handle ikon (ICON_URL) ---
if [ -n "$ICON_URL" ]; then
    log_info ""
    log_info "Mengunduh ikon dari: $ICON_URL"
    if command -v curl &> /dev/null; then
        curl -L -o app/src/main/res/drawable/ic_launcher.png "$ICON_URL" || log_warn "Gagal unduh ikon, gunakan placeholder bawaan."
    elif command -v wget &> /dev/null; then
        wget -O app/src/main/res/drawable/ic_launcher.png "$ICON_URL" || log_warn "Gagal unduh ikon, gunakan placeholder bawaan."
    else
        log_warn "curl/wget tidak tersedia, ikon placeholder akan digunakan."
    fi
fi

# --- Periksa Android SDK ---
log_info ""
log_info "Memeriksa Android SDK..."
if [ -z "$ANDROID_HOME" ] && [ -z "$ANDROID_SDK_ROOT" ]; then
    log_warn "ANDROID_HOME / ANDROID_SDK_ROOT tidak diatur."
    log_warn "Pastikan Android SDK terpasang di container Pterodactyl."
else
    SDK_HOME="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"
    log_info "Android SDK ditemukan di: $SDK_HOME"
fi

# --- Periksa Java ---
log_info ""
log_info "Memeriksa Java..."
if command -v java &> /dev/null; then
    JAVA_VER=$(java -version 2>&1 | head -n 1)
    log_info "Java: $JAVA_VER"
else
    log_error "Java tidak ditemukan! Pastikan JDK 17+ terpasang."
    exit 1
fi

# --- Berikan izin eksekusi pada gradlew ---
chmod +x gradlew

# --- Jalankan Gradle build ---
log_info ""
log_info "Memulai build Gradle (tipe: $BUILD_TYPE)..."
echo -e "${BLUE}========================================${NC}"

./gradlew assemble"$BUILD_TYPE" --no-daemon

echo -e "${BLUE}========================================${NC}"

# --- Cari APK hasil build ---
APK_PATH="app/build/outputs/apk/$BUILD_TYPE/app-${BUILD_TYPE}.apk"

if [ -f "$APK_PATH" ]; then
    APK_SIZE=$(du -h "$APK_PATH" | cut -f1)
    log_info ""
    log_info "${GREEN}BUILD BERHASIL!${NC}"
    log_info "  File APK: $APK_PATH"
    log_info "  Ukuran:   $APK_SIZE"
    log_info ""
    log_info "Silakan unduh file APK dari panel Pterodactyl."
else
    # Coba cari APK dengan nama lain
    FOUND_APK=$(find app/build/outputs/apk -name "*.apk" -type f 2>/dev/null | head -n 1)
    if [ -n "$FOUND_APK" ]; then
        APK_SIZE=$(du -h "$FOUND_APK" | cut -f1)
        log_info ""
        log_info "${GREEN}BUILD BERHASIL!${NC}"
        log_info "  File APK: $FOUND_APK"
        log_info "  Ukuran:   $APK_SIZE"
    else
        log_error "Build selesai tetapi file APK tidak ditemukan."
        log_error "Periksa log Gradle di atas untuk detail error."
        exit 1
    fi
fi

# --- Opsional: Simpan APK ke GitHub Raw (NoahXopown/worker-builder) ---
if [ -n "$GITHUB_PAT" ]; then
    log_info ""
    log_info "Menyimpan APK ke GitHub Raw..."

    # Buat folder output di root repo
    mkdir -p outputs
    cp "$APK_PATH" outputs/app-${BUILD_TYPE}.apk

    # Konfigurasi git untuk push
    git config user.email "builder@worker.local"
    git config user.name "Worker Builder"
    git remote set-url origin "https://x-access-token:${GITHUB_PAT}@github.com/NoahXopown/worker-builder.git"

    # Commit dan push
    git add outputs/app-${BUILD_TYPE}.apk
    git commit -m "Build APK: ${APP_NAME} v${VERSION_NAME} (${BUILD_TYPE})" || log_warn "Tidak ada perubahan untuk commit"
    git push origin main || log_error "Gagal push APK ke GitHub"

    RAW_URL="https://raw.githubusercontent.com/NoahXopown/worker-builder/main/outputs/app-${BUILD_TYPE}.apk"
    log_info "${GREEN}APK tersimpan di GitHub Raw:${NC}"
    log_info "  $RAW_URL"
else
    log_warn "GITHUB_PAT tidak diatur. APK tidak diupload ke GitHub Raw."
    log_warn "Setel env GITHUB_PAT di panel Pterodactyl untuk otomatis menyimpan APK ke raw."
fi
