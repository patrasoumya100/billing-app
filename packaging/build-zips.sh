#!/bin/bash
# Makes dist/<name>-windows.zip and dist/<name>-mac.zip, each with its own Java.
# Needs internet the first time, to download Java into ~/.cache/tribeni-jre.
#
# With a shop's licence (made by packaging/licence.sh) it is built into that shop's zips:
#   packaging/build-zips.sh licences/<short-name>.licence
set -euo pipefail
LICENCE="${1:-}"
[ -z "$LICENCE" ] || LICENCE="$(cd "$(dirname "$LICENCE")" && pwd)/$(basename "$LICENCE")"
cd "$(dirname "$0")/.."
NAME=ShopBilling

MVN="${MVN:-/Applications/IntelliJ IDEA CE.app/Contents/plugins/maven/lib/maven3/bin/mvn}"
CACHE="$HOME/.cache/tribeni-jre"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

"$MVN" -q clean package
JAR="$PWD/$(ls target/billing-app-*.jar)"

if [ -n "$LICENCE" ]; then
  # refuse a licence this app would not accept
  java -cp target/classes com.example.billing.licence.LicenceTool check src/main/resources/licence/public.key "$LICENCE"
  mkdir -p "$WORK/licensed/BOOT-INF/classes/licence"
  cp "$LICENCE" "$WORK/licensed/BOOT-INF/classes/licence/shop.licence"
  cp "$JAR" "$WORK/licensed/app.jar"
  # the shop's logo, if there is one beside its licence
  for ext in png jpg; do
    logo="${LICENCE%.licence}.$ext"
    if [ -f "$logo" ]; then
      mkdir -p "$WORK/licensed/BOOT-INF/classes/static/images"
      cp "$logo" "$WORK/licensed/BOOT-INF/classes/static/images/shop-logo.$ext"
      break
    fi
  done
  (cd "$WORK/licensed" && zip -qr app.jar BOOT-INF)
  JAR="$WORK/licensed/app.jar"
  NAME="$(basename "$LICENCE" .licence)"
  SHOP="$(sed -n 's/^shop=//p' "$LICENCE" | tr -d '\r')"
fi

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

# The folder in the zip and the start files carry the shop's name
TITLE="Shop Billing"
START="Start Shop Billing"
[ -z "$LICENCE" ] || { TITLE="$(printf '%s' "$SHOP" | sed 's/[\/:*?"<>|%!^]//g; s/&/and/g')"; START="Start $TITLE"; }

# name_files <from> <to>: copies a start file or read me, with the shop's names in it
name_files() {
  if [ -z "$LICENCE" ]; then cp "$1" "$2"; return; fi
  TITLE="$TITLE" python3 -I - "$1" "$2" <<'PY'
import os, sys
title = os.environ["TITLE"]
text = open(sys.argv[1], encoding="utf-8", newline="").read()
for old, new in (("SHOP BILLING", title.upper()), ("Shop Billing", title)):
    text = text.replace(old, new)
open(sys.argv[2], "w", encoding="utf-8", newline="").write(text)
PY
  [ ! -x "$1" ] || chmod +x "$2"
}

mkdir -p dist
rm -f "dist/$NAME-windows.zip" "dist/$NAME-mac.zip"

WIN="$WORK/$TITLE"
mkdir -p "$WIN"
cp "$JAR" "$WIN/app.jar"
name_files packaging/Start.bat "$WIN/$START.bat"
name_files packaging/README-windows.txt "$WORK/readme"
sed 's/$/\r/' "$WORK/readme" > "$WIN/Read me.txt"
fetch windows x64 "$WIN/java"
(cd "$WORK" && zip -qry "$OLDPWD/dist/$NAME-windows.zip" "$TITLE")
rm -rf "$WIN"

MAC="$WORK/$TITLE"
mkdir -p "$MAC"
cp "$JAR" "$MAC/app.jar"
name_files packaging/Start.command "$MAC/$START.command"
name_files packaging/README-mac.txt "$MAC/Read me.txt"
fetch mac aarch64 "$MAC/java-apple"
fetch mac x64 "$MAC/java-intel"
(cd "$WORK" && zip -qry "$OLDPWD/dist/$NAME-mac.zip" "$TITLE")

ls -lh dist/*.zip
