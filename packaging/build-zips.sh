#!/bin/bash
# Makes dist/TribeniBakery-windows.zip and dist/TribeniBakery-mac.zip, each with its own Java.
# Needs internet the first time, to download Java into ~/.cache/tribeni-jre.
set -euo pipefail
cd "$(dirname "$0")/.."

MVN="${MVN:-/Applications/IntelliJ IDEA CE.app/Contents/plugins/maven/lib/maven3/bin/mvn}"
CACHE="$HOME/.cache/tribeni-jre"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

"$MVN" -q clean package
JAR=$(ls target/billing-app-*.jar)

# fetch <os> <arch> <folder>: a Java 17 runtime from Eclipse Temurin, checked against its checksum
fetch() {
  local os=$1 arch=$2 into=$3 info link sum file
  mkdir -p "$CACHE"
  info=$(curl -fsS "https://api.adoptium.net/v3/assets/latest/17/hotspot?architecture=$arch&image_type=jre&os=$os&vendor=eclipse")
  read -r link sum <<<"$(printf '%s' "$info" | python3 -I -c 'import json,sys; p=json.load(sys.stdin)[0]["binary"]["package"]; print(p["link"], p["checksum"])')"
  file="$CACHE/${link##*/}"
  [ -f "$file" ] || curl -fL -sS -o "$file" "$link"
  echo "$sum  $file" | shasum -a 256 -c - >/dev/null
  local out="$WORK/unpack-$os-$arch"
  mkdir -p "$out"
  case "$file" in
    *.zip) unzip -q "$file" -d "$out" ;;
    *) tar -xzf "$file" -C "$out" ;;
  esac
  mv "$out"/* "$into"
}

mkdir -p dist
rm -f dist/TribeniBakery-windows.zip dist/TribeniBakery-mac.zip

WIN="$WORK/Tribeni Bakery"
mkdir -p "$WIN"
cp "$JAR" "$WIN/app.jar"
cp "packaging/Start Tribeni.bat" "$WIN/"
sed 's/$/\r/' packaging/README-windows.txt > "$WIN/Read me.txt" 2>/dev/null || cp packaging/README-windows.txt "$WIN/Read me.txt"
fetch windows x64 "$WIN/java"
(cd "$WORK" && zip -qry "$OLDPWD/dist/TribeniBakery-windows.zip" "Tribeni Bakery")
rm -rf "$WIN"

MAC="$WORK/Tribeni Bakery"
mkdir -p "$MAC"
cp "$JAR" "$MAC/app.jar"
cp "packaging/Start Tribeni.command" "$MAC/"
cp packaging/README-mac.txt "$MAC/Read me.txt"
fetch mac aarch64 "$MAC/java-apple"
fetch mac x64 "$MAC/java-intel"
(cd "$WORK" && zip -qry "$OLDPWD/dist/TribeniBakery-mac.zip" "Tribeni Bakery")

ls -lh dist/*.zip
