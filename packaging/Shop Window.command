#!/bin/bash
# Opens the window that makes a shop's copy. For the software company only.
cd "$(dirname "$0")/.." || exit 1
MVN="${MVN:-/Applications/IntelliJ IDEA CE.app/Contents/plugins/maven/lib/maven3/bin/mvn}"
echo "Opening, please wait..."
"$MVN" -q compile || { read -r -p "Could not build. Press Enter to close."; exit 1; }
# a copy, because making zips rebuilds target while the window is open
CLASSES="$(mktemp -d)"
trap 'rm -rf "$CLASSES"' EXIT
cp -R target/classes/. "$CLASSES"
java -cp "$CLASSES" packaging/ShopWindow.java
