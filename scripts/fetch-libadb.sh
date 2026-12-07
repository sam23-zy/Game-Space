#!/usr/bin/env bash
# Puts the Android `adb` client (static build for Android/bionic) into
#   app/src/main/jniLibs/<abi>/libadb.so
# so the APK can run it from nativeLibraryDir (the "LibADB" core).
#
# Source: GitHub releases of $LIBADB_SOURCE_REPO (default lzhiyong/android-sdk-tools).
# Override per ABI with LIBADB_URL_ARM64_V8A / LIBADB_URL_ARMEABI_V7A / LIBADB_URL_X86_64 / LIBADB_URL_X86
# (URL of a zip/tar archive containing `adb`, or of the raw `adb` binary).
# Binaries already present in jniLibs are kept (you can commit your own).
set -uo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
DEST="$ROOT/app/src/main/jniLibs"
REPO="${LIBADB_SOURCE_REPO:-lzhiyong/android-sdk-tools}"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

AUTH=()
[ -n "${GITHUB_TOKEN:-}" ] && AUTH=(-H "Authorization: Bearer $GITHUB_TOKEN")

RELEASES=$(curl -fsSL "${AUTH[@]}" "https://api.github.com/repos/$REPO/releases?per_page=20" || echo "[]")

declare -A PAT=(
  [arm64-v8a]='aarch64|arm64'
  [armeabi-v7a]='(^|[-_.])(arm|armv7a?|armeabi(-v7a)?|armhf)([-_.]|$)'
  [x86_64]='x86_64|amd64'
  [x86]='(^|[-_.])(x86|i686|i386)([-_.]|$)'
)
declare -A ELF=(
  [arm64-v8a]='aarch64'
  [armeabi-v7a]='ARM, EABI'
  [x86_64]='x86-64'
  [x86]='80386|i386'
)

ok=0
for abi in arm64-v8a armeabi-v7a x86_64 x86; do
  out="$DEST/$abi/libadb.so"
  if [ -s "$out" ]; then echo "[$abi] already present"; ok=$((ok+1)); continue; fi

  var="LIBADB_URL_$(echo "$abi" | tr 'a-z-' 'A-Z_')"
  url="${!var:-}"
  if [ -z "$url" ]; then
    url=$(echo "$RELEASES" | jq -r --arg re "${PAT[$abi]}" --arg abi "$abi" '
      [ .[] | select(.draft|not) | .assets[]
        | select(.name | test("\\.(zip|tar\\.gz|tgz|tar\\.xz)$"))
        | select(.name | test($re))
        | select($abi != "x86" or (.name | test("x86_64|amd64") | not)) ]
      | sort_by(if (.name | test("static")) then 0 else 1 end)
      | .[0].browser_download_url // empty' 2>/dev/null)
  fi
  if [ -z "$url" ]; then echo "::warning::[$abi] no adb archive found"; continue; fi

  echo "[$abi] downloading $url"
  work="$TMP/$abi"; mkdir -p "$work"
  file="$work/$(basename "${url%%\?*}")"
  if ! curl -fsSL -o "$file" "$url"; then echo "::warning::[$abi] download failed"; continue; fi
  case "$file" in
    *.zip) unzip -q -o "$file" -d "$work/x" ;;
    *.tar.gz|*.tgz) mkdir -p "$work/x" && tar -xzf "$file" -C "$work/x" ;;
    *.tar.xz) mkdir -p "$work/x" && tar -xJf "$file" -C "$work/x" ;;
    *) mkdir -p "$work/x" && cp "$file" "$work/x/adb" ;;
  esac
  bin=""
  while IFS= read -r cand; do
    if file -L "$cand" | grep -q "ELF" && file -L "$cand" | grep -qE "${ELF[$abi]}"; then bin="$cand"; break; fi
  done < <(find "$work/x" -type f -name adb)
  if [ -z "$bin" ]; then echo "::warning::[$abi] no matching adb ELF inside archive"; continue; fi
  mkdir -p "$DEST/$abi"
  cp "$bin" "$out" && chmod 755 "$out"
  echo "[$abi] OK -> $(file -b "$out" | cut -c1-80)"
  ok=$((ok+1))
done

echo "libadb.so ready for $ok/4 ABIs"
exit 0
