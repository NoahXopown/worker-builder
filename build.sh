#!/usr/bin/env bash
# =============================================================================
# Worker Gradle - Auto-install Toolchain + Persiapan Bahan Build APK 2
# -----------------------------------------------------------------------------
# Folder ini HANYA berisi bahan build Gradle (tanpa source .kt / res / manifest).
# Source APK 2 ada di server 2/apk 2 dan di-overlay oleh server 2/builder.js.
#
# Script ini:
#   1. Memuat config.env (JAVA_HOME, ANDROID_HOME/ANDROID_SDK_ROOT, versi).
#   2. Memeriksa kelengkapan 10 bahan build.
#   3. Auto-install JDK 17 bila Java 17+ belum tersedia (default aktif).
#   4. Auto-install Android SDK + platform android-36 + build-tools 36.0.2
#      bila Android SDK lengkap belum tersedia (default aktif).
#   5. Menulis local.properties (sdk.dir) dan chmod +x gradlew.
#   6. (Opsional) --build menjalankan ./gradlew jika source APK sudah di-overlay.
#
# Nonaktifkan auto-install: AUTO_INSTALL_TOOLCHAIN=0 ./build.sh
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

  (tanpa argumen)  Cek + auto-install toolchain (JDK 17 + Android SDK),
                   tulis local.properties, cek 10 bahan build.
  --build          Jalankan ./gradlew setelah pengecekan (hanya jika source
                   APK 2 sudah di-overlay ke app/src/main).
  -h, --help       Tampilkan bantuan ini.

Environment opsional:
  AUTO_INSTALL_TOOLCHAIN=0   Nonaktifkan auto-install JDK/Android SDK.
  TOOLCHAIN_DIR=/path       Folder toolchain managed (default ~/.linex-toolchain).
  LINEX_JDK_URL=...         Override URL download JDK 17.
  LINEX_CMDLINE_TOOLS_URL=... Override URL Android commandline-tools.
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
AUTO_INSTALL_TOOLCHAIN="${AUTO_INSTALL_TOOLCHAIN:-1}"
TOOLCHAIN_DIR="${TOOLCHAIN_DIR:-${LINEX_TOOLCHAIN_DIR:-${HOME:-/tmp}/.linex-toolchain}}"
MANAGED_JDK_DIR="${MANAGED_JDK_DIR:-$TOOLCHAIN_DIR/jdk-17}"
MANAGED_SDK_DIR="${MANAGED_SDK_DIR:-$TOOLCHAIN_DIR/android-sdk}"

auto_install_enabled() {
  case "$(printf '%s' "$AUTO_INSTALL_TOOLCHAIN" | tr '[:upper:]' '[:lower:]')" in
    0|false|no|off) return 1 ;;
    *) return 0 ;;
  esac
}

JDK_ARCH=""
case "$(uname -m 2>/dev/null || printf 'x86_64')" in
  x86_64|amd64) JDK_ARCH="x64" ;;
  aarch64|arm64) JDK_ARCH="aarch64" ;;
  armv7l|armv6l) JDK_ARCH="arm" ;;
  *) JDK_ARCH="$(uname -m 2>/dev/null || printf 'x64')" ;;
esac
JDK_DOWNLOAD_URL="${JDK_DOWNLOAD_URL:-${LINEX_JDK_URL:-${RAT_BUILDER_JDK_URL:-https://api.adoptium.net/v3/binary/latest/17/ga/linux/${JDK_ARCH}/jdk/hotspot/normal/eclipse}}}"
CMDLINE_TOOLS_URL="${CMDLINE_TOOLS_URL:-${LINEX_CMDLINE_TOOLS_URL:-${RAT_BUILDER_CMDLINE_TOOLS_URL:-https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip}}}"

# --- Helper: toolchain ---
java_major_from_bin() {
  local bin="$1" line version major rest
  [ -x "$bin" ] || return 0
  line="$("$bin" -version 2>&1 | head -n 1 || true)"
  version="$(printf '%s\n' "$line" | sed -n 's/.*version "\([^"]*\)".*/\1/p')"
  if [ -z "$version" ]; then
    version="$(printf '%s\n' "$line" | awk '{print $2}')"
  fi
  major="${version%%.*}"
  if [ "$major" = "1" ]; then
    rest="${version#1.}"
    major="${rest%%.*}"
  fi
  case "$major" in
    ''|*[!0-9]*) printf '' ;;
    *) printf '%s' "$major" ;;
  esac
}

download_file() {
  local url="$1" dest="$2" label="$3"
  local part="${dest}.part"
  mkdir -p "$(dirname "$dest")"
  rm -f "$part"
  log_info "Mengunduh $label ..."
  log_info "  $url"
  if command -v curl >/dev/null 2>&1; then
    if ! curl -fL --retry 3 --retry-delay 2 --connect-timeout 20 --max-time 1800 \
      -A "LineX-Worker-Gradle/2.2" -o "$part" "$url"; then
      rm -f "$part"
      log_error "Gagal mengunduh $label dari $url"
      return 1
    fi
  elif command -v wget >/dev/null 2>&1; then
    if ! wget --tries=3 --timeout=30 -O "$part" "$url"; then
      rm -f "$part"
      log_error "Gagal mengunduh $label dari $url"
      return 1
    fi
  else
    log_error "Butuh curl atau wget untuk mengunduh $label."
    return 1
  fi
  if [ ! -s "$part" ]; then
    rm -f "$part"
    log_error "Hasil unduhan $label kosong."
    return 1
  fi
  mv -f "$part" "$dest"
  log_info "$label terunduh: $dest"
}

extract_zip() {
  local archive="$1" dest="$2" java_bin="${3:-}"
  mkdir -p "$dest"
  if command -v unzip >/dev/null 2>&1; then
    unzip -q -o "$archive" -d "$dest"
    return 0
  fi
  if [ -n "$java_bin" ]; then
    local jar_bin
    jar_bin="$(dirname "$java_bin")/jar"
    if [ -x "$jar_bin" ]; then
      ( cd "$dest" && "$jar_bin" xf "$archive" )
      return 0
    fi
  fi
  if command -v python3 >/dev/null 2>&1; then
    python3 -m zipfile -e "$archive" "$dest"
    return 0
  fi
  if command -v busybox >/dev/null 2>&1; then
    busybox unzip -q -o "$archive" -d "$dest"
    return 0
  fi
  log_error "Tidak ada unzip/jar/python3/busybox untuk mengekstrak $archive."
  return 1
}

find_java_home_in() {
  local root="$1" candidate
  if [ -x "$root/bin/java" ]; then
    printf '%s' "$root"
    return 0
  fi
  while IFS= read -r candidate; do
    [ -n "$candidate" ] || continue
    printf '%s' "$(dirname "$(dirname "$candidate")")"
    return 0
  done < <(find "$root" -maxdepth 3 -type f -path '*/bin/java' 2>/dev/null | head -n 1 || true)
  return 0
}

install_managed_jdk() {
  local tmp_root archive extract_dir java_home installed
  log_info "Auto-install JDK 17 ke $MANAGED_JDK_DIR"
  if ! command -v tar >/dev/null 2>&1; then
    log_error "Perintah tar tidak ditemukan; tidak bisa mengekstrak JDK."
    return 1
  fi
  mkdir -p "$TOOLCHAIN_DIR"
  tmp_root="$(mktemp -d "$TOOLCHAIN_DIR/.tmp-jdk.XXXXXX")"
  archive="$tmp_root/jdk17.tar.gz"
  extract_dir="$tmp_root/extract"
  mkdir -p "$extract_dir"
  if ! download_file "$JDK_DOWNLOAD_URL" "$archive" "JDK 17"; then
    rm -rf "$tmp_root"
    return 1
  fi
  log_info "Mengekstrak JDK 17..."
  if ! tar -xzf "$archive" -C "$extract_dir"; then
    rm -rf "$tmp_root"
    log_error "Gagal mengekstrak arsip JDK."
    return 1
  fi
  java_home="$(find_java_home_in "$extract_dir")"
  if [ -z "$java_home" ]; then
    rm -rf "$tmp_root"
    log_error "Arsip JDK tidak berisi bin/java."
    return 1
  fi
  rm -rf "$MANAGED_JDK_DIR"
  mkdir -p "$(dirname "$MANAGED_JDK_DIR")"
  mv "$java_home" "$MANAGED_JDK_DIR"
  rm -rf "$tmp_root"
  installed="$(java_major_from_bin "$MANAGED_JDK_DIR/bin/java")"
  if [ -z "$installed" ] || [ "$installed" -lt 17 ]; then
    log_error "JDK hasil ekstrak tidak valid di $MANAGED_JDK_DIR."
    return 1
  fi
  log_info "JDK 17 terpasang: $MANAGED_JDK_DIR ($("$MANAGED_JDK_DIR/bin/java" -version 2>&1 | head -n 1 || true))"
  return 0
}

sdk_dir_complete() {
  local dir="$1"
  [ -f "$dir/platforms/android-$COMPILE_SDK/android.jar" ] || return 1
  [ -f "$dir/build-tools/$BUILD_TOOLS_VERSION/aapt2" ] || [ -f "$dir/build-tools/$BUILD_TOOLS_VERSION/aapt" ] || return 1
  return 0
}

find_complete_sdk() {
  local candidates=() c
  if [ -n "${ANDROID_HOME:-}" ]; then candidates+=("$ANDROID_HOME"); fi
  if [ -n "${ANDROID_SDK_ROOT:-}" ]; then candidates+=("$ANDROID_SDK_ROOT"); fi
  candidates+=(
    "$MANAGED_SDK_DIR"
    "/opt/android-sdk"
    "/opt/android"
    "/opt/android-sdk-linux"
    "/usr/lib/android-sdk"
    "/android-sdk"
    "${HOME:-/nonexistent}/Android/Sdk"
  )
  for c in "${candidates[@]}"; do
    [ -n "$c" ] || continue
    [ -d "$c" ] || continue
    if sdk_dir_complete "$c"; then
      printf '%s' "$c"
      return 0
    fi
  done
  return 1
}

detect_any_sdk() {
  local candidates=() c
  if [ -n "${ANDROID_HOME:-}" ]; then candidates+=("$ANDROID_HOME"); fi
  if [ -n "${ANDROID_SDK_ROOT:-}" ]; then candidates+=("$ANDROID_SDK_ROOT"); fi
  candidates+=(
    "$MANAGED_SDK_DIR"
    "/opt/android-sdk"
    "/opt/android"
    "/opt/android-sdk-linux"
    "/usr/lib/android-sdk"
    "/android-sdk"
    "${HOME:-/nonexistent}/Android/Sdk"
  )
  for c in "${candidates[@]}"; do
    [ -n "$c" ] || continue
    [ -d "$c" ] || continue
    if [ -d "$c/platforms" ] || [ -d "$c/build-tools" ] || [ -d "$c/cmdline-tools" ]; then
      printf '%s' "$c"
      return 0
    fi
  done
  return 1
}

feed_yes() {
  local i=0
  while [ "$i" -lt 200 ]; do
    printf 'y\n'
    i=$((i + 1))
  done
}

install_managed_android_sdk() {
  local java_bin="$1"
  local sdk="$MANAGED_SDK_DIR"
  local tools_root="$sdk/cmdline-tools"
  local latest="$tools_root/latest"
  local sdkmanager="$latest/bin/sdkmanager"
  local tmp_root archive extract_dir extracted_tools candidate

  if sdk_dir_complete "$sdk"; then
    log_info "Android SDK managed sudah lengkap: $sdk"
    return 0
  fi
  if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    export JAVA_HOME
    export PATH="$JAVA_HOME/bin:$PATH"
  else
    JAVA_HOME="$(cd "$(dirname "$java_bin")/.." && pwd)"
    export JAVA_HOME
    export PATH="$JAVA_HOME/bin:$PATH"
  fi

  mkdir -p "$sdk"
  if [ ! -x "$sdkmanager" ]; then
    if [ -f "$sdkmanager" ]; then chmod +x "$sdkmanager" || true; fi
  fi
  if [ ! -x "$sdkmanager" ]; then
    log_info "Android commandline-tools belum ada; mengunduh ke $sdk..."
    mkdir -p "$TOOLCHAIN_DIR"
    tmp_root="$(mktemp -d "$TOOLCHAIN_DIR/.tmp-sdk.XXXXXX")"
    archive="$tmp_root/cmdline-tools.zip"
    extract_dir="$tmp_root/extract"
    mkdir -p "$extract_dir"
    if ! download_file "$CMDLINE_TOOLS_URL" "$archive" "Android commandline-tools"; then
      rm -rf "$tmp_root"
      return 1
    fi
    log_info "Mengekstrak Android commandline-tools..."
    if ! extract_zip "$archive" "$extract_dir" "$java_bin"; then
      rm -rf "$tmp_root"
      return 1
    fi
    extracted_tools="$(find "$extract_dir" -maxdepth 3 -type f -path '*/bin/sdkmanager' 2>/dev/null | head -n 1 || true)"
    if [ -z "$extracted_tools" ]; then
      rm -rf "$tmp_root"
      log_error "Arsip commandline-tools tidak berisi bin/sdkmanager."
      return 1
    fi
    extracted_tools="$(dirname "$(dirname "$extracted_tools")")"
    rm -rf "$latest"
    mkdir -p "$tools_root"
    mv "$extracted_tools" "$latest"
    rm -rf "$tmp_root"
    chmod +x "$latest/bin/"* 2>/dev/null || true
  fi

  if [ ! -x "$sdkmanager" ]; then
    log_error "sdkmanager tidak ditemukan / tidak executable di $sdkmanager"
    return 1
  fi

  log_info "Menerima lisensi Android SDK..."
  (
    set +o pipefail
    feed_yes | "$sdkmanager" --sdk_root="$sdk" --licenses >/dev/null 2>&1
  ) || true

  log_info "Menginstal platforms;android-$COMPILE_SDK dan build-tools;$BUILD_TOOLS_VERSION ..."
  if ! (
    set +o pipefail
    feed_yes | "$sdkmanager" --sdk_root="$sdk" --install \
      "platforms;android-$COMPILE_SDK" "build-tools;$BUILD_TOOLS_VERSION"
  ); then
    log_error "sdkmanager gagal menginstal paket Android SDK."
    return 1
  fi

  if ! sdk_dir_complete "$sdk"; then
    log_error "Android SDK belum lengkap setelah instalasi di $sdk."
    return 1
  fi
  log_info "Android SDK terpasang: $sdk"
  return 0
}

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

# --- 2) Cek / auto-install Java 17+ ---
JAVA_BIN=""
JAVA_FALLBACK_BIN=""

try_java_candidate() {
  local candidate="$1" major=""
  [ -n "$candidate" ] || return 1
  [ -x "$candidate" ] || return 1
  major="$(java_major_from_bin "$candidate")"
  [ -n "$major" ] || return 1
  if [ "$major" -ge 17 ]; then
    JAVA_BIN="$candidate"
    return 0
  fi
  if [ -z "$JAVA_FALLBACK_BIN" ]; then
    JAVA_FALLBACK_BIN="$candidate"
  fi
  return 1
}

JAVA_CANDIDATES=()
if [ -n "${JAVA_HOME:-}" ]; then
  JAVA_CANDIDATES+=("$JAVA_HOME/bin/java")
fi
JAVA_CANDIDATES+=("$MANAGED_JDK_DIR/bin/java")
if command -v java >/dev/null 2>&1; then
  JAVA_CANDIDATES+=("$(command -v java)")
fi

for candidate in "${JAVA_CANDIDATES[@]}"; do
  if try_java_candidate "$candidate"; then
    break
  fi
done

if [ -z "$JAVA_BIN" ]; then
  if auto_install_enabled; then
    log_warn "Java 17+ belum tersedia; menjalankan auto-install JDK 17..."
    if ! install_managed_jdk; then
      log_error "Auto-install JDK 17 gagal."
      exit 1
    fi
    JAVA_BIN="$MANAGED_JDK_DIR/bin/java"
    if ! try_java_candidate "$JAVA_BIN"; then
      log_error "JDK hasil auto-install tidak valid: $JAVA_BIN"
      exit 1
    fi
  elif [ -n "$JAVA_FALLBACK_BIN" ]; then
    log_error "Versi Java tidak didukung: $("$JAVA_FALLBACK_BIN" -version 2>&1 | head -n 1 || true). Butuh Java 17+."
    exit 1
  else
    log_error "Java tidak ditemukan. Pasang JDK 17+ atau aktifkan AUTO_INSTALL_TOOLCHAIN=1."
    exit 1
  fi
fi

_java_real="$(readlink -f "$JAVA_BIN" 2>/dev/null || printf '%s' "$JAVA_BIN")"
_java_home_candidate="$(cd "$(dirname "$_java_real")/.." 2>/dev/null && pwd || true)"
if [ -n "$_java_home_candidate" ] && [ -x "$_java_home_candidate/bin/java" ]; then
  JAVA_HOME="$_java_home_candidate"
fi
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"
if [ -x "$JAVA_HOME/bin/java" ]; then
  JAVA_BIN="$JAVA_HOME/bin/java"
fi

JAVA_VERSION_LINE="$("$JAVA_BIN" -version 2>&1 | head -n 1 || true)"
JAVA_MAJOR="$(java_major_from_bin "$JAVA_BIN")"
if [ -z "$JAVA_MAJOR" ]; then
  log_error "Tidak bisa membaca versi Java dari: $JAVA_VERSION_LINE"
  exit 1
fi
if [ "$JAVA_MAJOR" -lt 17 ]; then
  log_error "Java tidak didukung: $JAVA_VERSION_LINE. Gradle $GRADLE_VERSION / AGP $AGP_VERSION membutuhkan Java 17+."
  exit 1
fi
log_info "Java OK: $JAVA_VERSION_LINE"
log_info "  JAVA_HOME = $JAVA_HOME"

# --- 3) Cek / auto-install Android SDK (platform android-36 + build-tools 36.0.2) ---
SDK_HOME="$(find_complete_sdk || true)"
if [ -z "$SDK_HOME" ]; then
  SDK_HOME="$(detect_any_sdk || true)"
fi

if [ -z "$SDK_HOME" ] || ! sdk_dir_complete "$SDK_HOME"; then
  if auto_install_enabled; then
    if [ -n "$SDK_HOME" ]; then
      log_warn "Android SDK di $SDK_HOME belum lengkap; auto-install SDK managed..."
    else
      log_warn "Android SDK belum tersedia; menjalankan auto-install Android SDK..."
    fi
    if ! install_managed_android_sdk "$JAVA_BIN"; then
      log_error "Auto-install Android SDK gagal."
      exit 1
    fi
    SDK_HOME="$MANAGED_SDK_DIR"
  else
    if [ -z "$SDK_HOME" ]; then
      log_error "Android SDK tidak ditemukan. Set ANDROID_HOME/ANDROID_SDK_ROOT atau aktifkan AUTO_INSTALL_TOOLCHAIN=1."
    else
      log_error "Android SDK di $SDK_HOME belum lengkap (butuh platforms/android-$COMPILE_SDK dan build-tools/$BUILD_TOOLS_VERSION)."
    fi
    exit 1
  fi
fi

if ! sdk_dir_complete "$SDK_HOME"; then
  log_error "Android SDK masih belum lengkap di $SDK_HOME."
  exit 1
fi
ANDROID_HOME="$SDK_HOME"
ANDROID_SDK_ROOT="$SDK_HOME"
export ANDROID_HOME ANDROID_SDK_ROOT
log_info "Platform OK: $SDK_HOME/platforms/android-$COMPILE_SDK"
log_info "Build-tools OK: $SDK_HOME/build-tools/$BUILD_TOOLS_VERSION"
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
