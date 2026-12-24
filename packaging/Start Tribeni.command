#!/bin/bash
cd "$(dirname "$0")" || exit 1
echo "Starting Tribeni Bakery, please wait..."
if [ "$(uname -m)" = "arm64" ]; then JAVA=java-apple; else JAVA=java-intel; fi
if ! "$JAVA/Contents/Home/bin/java" -jar app.jar --app.desktop=true; then
  echo
  read -r -p "The app stopped with an error. Send a photo of this window for help. Press Enter to close."
fi
