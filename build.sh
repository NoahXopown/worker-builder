#!/usr/bin/env bash
# =============================================================================
# Worker Gradle - Persiapan Toolchain & Bahan Build APK 2
# -----------------------------------------------------------------------------
# Folder ini HANYA berisi bahan build Gradle (tanpa source .kt / res / manifest).
# Source APK 2 ada di server 2/apk 2 dan di-overlay oleh server 2/builder.js.
#
# Script ini:
#   1. Memuat config.env (JAVA_HOME, ANDROID_HOME/ANDROID_SDK_ROOT, versi).
#   2. Memeriksa Java 17+.
#   3. Memeriksa Android SDK (platform android-36 + build-tools).
#   4. Menulis local.properties (sdk.dir) dan chmod +x gradlew.
#   5. Memeriksa kelengkapan 10 bahan build.
#   6. (Opsional) --build menjalankan ./gradlew jika source APK sudah di-overlay.
# =============================================================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m'

log_info()  { printf '%b[INFO]%b  %s\n' "$GREEN" "$NC" "$1"; }
log_warn()  { printf '%b[WARN]%b  %s\n' "$YELLOW" "$NC" "$1"; }
log_error() { printf '%b[ERROR]%b %s\n' "$RED" "$NC" "$1"; }

usage() {
  cat <<'USAGE'
Penggunaan: ./build.sh [--build]

  (tanpa argumen)  Cek toolchain + bahan build, tulis local.properties.
  --build          Jalankan ./gradlew setelah pengecekan (hanya jika source
                   APK 2 sudah di-overlay ke app/src/main).
  -h, --help       Tampilkan bantuan ini.
USAGE
}

DO_BUILD=0
for arg in "$@"; do
  case "$arg" in
    --build) DO_BUILD=1 ;;
    -h|--help) usage; exit 0 ;;
    *)
      log_error "Argumen tidak dikenal: $arg"
      usage
      exit 2
      ;;
  esac
done

printf '%b========================================%b\n' "$BLUE" "$NC"
printf '%b  Worker Gradle - Persiapan Build APK 2%b\n' "$BLUE" "$NC"
printf '%b========================================%b\n' "$BLUE" "$NC"

# --- Muat config.env jika ada ---
if [ -f "config.env" ]; then
  log_info "Memuat config.env..."
  set -a
  # shellcheck disable=SC1091
  . ./config.env
  set +a
else
  log_warn "config.env tidak ditemukan; memakai nilai default / environment host."
fi

COMPILE_SDK="${COMPILE_SDK:-36}"
BUILD_TOOLS_VERSION="${BUILD_TOOLS_VERSION:-36.0.2}"
BUILD_TYPE="${BUILD_TYPE:-release}"
GRADLE_VERSION="${GRADLE_VERSION:-8.11.1}"
AGP_VERSION="${AGP_VERSION:-8.5.2}"
KOTLIN_VERSION="${KOTLIN_VERSION:-2.0.21}"

# --- 1) Cek kelengkapan bahan build ---
REQUIRED_FILES=(
  "gradlew"
  "gradlew.bat"
  "gradle/wrapper/gradle-wrapper.jar"
  "gradle/wrapper/gradle-wrapper.properties"
  "build.gradle.kts"
  "settings.gradle.kts"
  "gradle.properties"
  "gradle/libs.versions.toml"
  "app/build.gradle.kts"
  "app/proguard-rules.pro"
)

log_info "Memeriksa bahan build..."
missing_materials=0
for file in "${REQUIRED_FILES[@]}"; do
  if [ ! -f "$file" ]; then
    log_error "Bahan build hilang: $file"
    missing_materials=1
  fi
done
if [ "$missing_materials" -ne 0 ]; then
  log_error "Folder worker gradle tidak lengkap. Pastikan 10 bahan build ada."
  exit 1
fi
log_info "Semua 10 bahan build tersedia."

# --- 2) Cek Java 17+ ---
JAVA_BIN=""
if [ -n "${JAVA_HOME:-}" ]; then
  if [ -x "$JAVA_HOME/bin/java" ]; then
    JAVA_BIN="$JAVA_HOME/bin/java"
  else
    log_warn "JAVA_HOME diset tetapi $JAVA_HOME/bin/java tidak ditemukan; mencoba java di PATH."
  fi
fi
if [ -z "$JAVA_BIN" ]; then
  if command -v java >/dev/null 2>&1; then
    JAVA_BIN="$(command -v java)"
    if [ -z "${JAVA_HOME:-}" ]; then
      _java_real="$(readlink -f "$JAVA_BIN" 2>/dev/null || printf '%s' "$JAVA_BIN")"
      _java_home_candidate="$(cd "$(dirname "$_java_real")/.." 2>/dev/null && pwd || true)"
      if [ -n "$_java_home_candidate" ] && [ -x "$_java_home_candidate/bin/java" ]; then
        JAVA_HOME="$_java_home_candidate"
        export JAVA_HOME
      fi
    fi
  fi
fi
if [ -z "$JAVA_BIN" ] || [ ! -x "$JAVA_BIN" ]; then
  log_error "Java tidak ditemukan. Pasang JDK 17+ lalu set JAVA_HOME atau pastikan 'java' ada di PATH."
  exit 1
fi

JAVA_VERSION_LINE="$("$JAVA_BIN" -version 2>&1 | head -n 1 || true)"
JAVA_VERSION="$(printf '%s\n' "$JAVA_VERSION_LINE" | sed -n 's/.*version "\([^"]*\)".*/\1/p')"
if [ -z "$JAVA_VERSION" ]; then
  JAVA_VERSION="$(printf '%s\n' "$JAVA_VERSION_LINE" | awk '{print $2}')"
fi
JAVA_MAJOR="${JAVA_VERSION%%.*}"
if [ "$JAVA_MAJOR" = "1" ]; then
  _java_rest="${JAVA_VERSION#1.}"
  JAVA_MAJOR="${_java_rest%%.*}"
fi
case "$JAVA_MAJOR" in
  ''|*[!0-9]*)
    log_error "Tidak bisa membaca versi Java dari: $JAVA_VERSION_LINE"
    exit 1
    ;;
esac
if [ "$JAVA_MAJOR" -lt 17 ]; then
  log_error "Java $JAVA_VERSION tidak didukung. Gradle $GRADLE_VERSION / AGP $AGP_VERSION membutuhkan Java 17+."
  exit 1
fi
log_info "Java OK: $JAVA_VERSION_LINE"
log_info "  JAVA_HOME = ${JAVA_HOME:-<java di PATH: $JAVA_BIN>}"

# --- 3) Cek Android SDK ---
SDK_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK_HOME" ]; then
  for candidate in \
    "/opt/android-sdk" \
    "/opt/android" \
    "/opt/android-sdk-linux" \
    "/usr/lib/android-sdk" \
    "/android-sdk" \
    "$HOME/Android/Sdk"; do
    if [ -d "$candidate" ] && { [ -d "$candidate/platforms" ] || [ -d "$candidate/build-tools" ] || [ -d "$candidate/cmdline-tools" ]; }; then
      SDK_HOME="$candidate"
      break
    fi
  done
fi
if [ -z "$SDK_HOME" ] || [ ! -d "$SDK_HOME" ]; then
  log_error "Android SDK tidak ditemukan. Set ANDROID_HOME atau ANDROID_SDK_ROOT ke folder Android SDK."
  exit 1
fi
ANDROID_HOME="$SDK_HOME"
ANDROID_SDK_ROOT="$SDK_HOME"
export ANDROID_HOME ANDROID_SDK_ROOT

sdk_problems=0
PLATFORM_DIR="$SDK_HOME/platforms/android-$COMPILE_SDK"
if [ -d "$PLATFORM_DIR" ]; then
  log_info "Platform OK: $PLATFORM_DIR"
else
  log_error "Platform android-$COMPILE_SDK tidak ditemukan di $SDK_HOME/platforms."
  sdk_problems=1
fi

if [ ! -d "$SDK_HOME/build-tools" ]; then
  log_error "Folder build-tools tidak ditemukan di $SDK_HOME/build-tools."
  sdk_problems=1
else
  build_tools_list="$(find "$SDK_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d -printf '%f\n' 2>/dev/null | sort -V | tr '\n' ' ' || true)"
  if [ -z "$build_tools_list" ]; then
    log_error "Folder build-tools kosong di $SDK_HOME/build-tools."
    sdk_problems=1
  elif [ -d "$SDK_HOME/build-tools/$BUILD_TOOLS_VERSION" ]; then
    log_info "Build-tools OK: $BUILD_TOOLS_VERSION"
  else
    log_warn "Build-tools $BUILD_TOOLS_VERSION tidak ada; tersedia: $build_tools_list"
  fi
fi
if [ "$sdk_problems" -ne 0 ]; then
  log_error "Android SDK belum lengkap untuk compileSdk $COMPILE_SDK."
  exit 1
fi
log_info "  ANDROID_HOME = $SDK_HOME"

# --- 4) Tulis local.properties + izin gradlew ---
_sdk_escaped="${SDK_HOME//\\/\\\\}"
printf 'sdk.dir=%s\n' "$_sdk_escaped" > local.properties
log_info "local.properties ditulis (sdk.dir=$SDK_HOME)."
chmod +x gradlew

WRAPPER_URL="$(grep '^distributionUrl=' gradle/wrapper/gradle-wrapper.properties | head -n 1 | cut -d= -f2- || true)"
if printf '%s' "$WRAPPER_URL" | grep -q "gradle-${GRADLE_VERSION}-"; then
  log_info "Gradle wrapper OK: $GRADLE_VERSION"
else
  log_warn "Wrapper tidak cocok dengan GRADLE_VERSION=$GRADLE_VERSION ($WRAPPER_URL)."
fi
log_info "AGP $AGP_VERSION | Kotlin $KOTLIN_VERSION | compileSdk $COMPILE_SDK"

printf '%b========================================%b\n' "$BLUE" "$NC"
log_info "Persiapan toolchain selesai."
log_info "Source APK 2 tidak ada di folder ini; source ada di server 2/apk 2 dan di-overlay oleh server 2/builder.js."

if [ "$DO_BUILD" -eq 0 ]; then
  log_info "Gunakan './build.sh --build' hanya setelah source APK 2 di-overlay ke app/src/main."
  exit 0
fi

# --- 5) Opsional: build Gradle jika source sudah di-overlay ---
if [ ! -f "app/src/main/AndroidManifest.xml" ]; then
  log_error "app/src/main/AndroidManifest.xml tidak ditemukan."
  log_error "Folder worker gradle hanya berisi bahan build. Overlay dulu source dari server 2/apk 2 (dilakukan otomatis oleh server 2/builder.js)."
  exit 1
fi

case "$BUILD_TYPE" in
  release) GRADLE_TASK="assembleRelease" ;;
  debug)   GRADLE_TASK="assembleDebug" ;;
  *)
    log_error "BUILD_TYPE tidak valid: $BUILD_TYPE (gunakan release atau debug)."
    exit 1
    ;;
esac

log_info "Menjalankan ./gradlew $GRADLE_TASK --no-daemon --console=plain ..."
printf '%b========================================%b\n' "$BLUE" "$NC"
./gradlew "$GRADLE_TASK" --no-daemon --console=plain
printf '%b========================================%b\n' "$BLUE" "$NC"

APK_FILE="$(find app/build/outputs/apk -type f -name '*.apk' 2>/dev/null | head -n 1 || true)"
if [ -z "$APK_FILE" ]; then
  log_error "Build selesai tetapi file APK tidak ditemukan."
  exit 1
fi
log_info "BUILD BERHASIL: $APK_FILE"
