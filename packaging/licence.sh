#!/bin/bash
# Keys and licences.
#   packaging/licence.sh features                                  what can be sold
#   packaging/licence.sh keys                                      once: makes your keys
#   packaging/licence.sh make <short-name> "<Shop Name>" <FEATURE,FEATURE,...|ALL> [factory=Name] [cafe=Name] [snacks=Name]
#        [cafecounter=Name at the top of café pages] [snackscounter=...for snacks pages] [folder=DataFolderName]
#        NO_<OPTION> in the features leaves out an option inside a screen, such as NO_SNACK_HOLD (model/Extra)
#   A logo for the shop: licences/<short-name>.png or .jpg
#   packaging/licence.sh check licences/<short-name>.licence
set -euo pipefail
cd "$(dirname "$0")/.."

MVN="${MVN:-/Applications/IntelliJ IDEA CE.app/Contents/plugins/maven/lib/maven3/bin/mvn}"
PRIVATE="${LICENCE_KEY:-$HOME/.billing-licence/private.key}"
PUBLIC=src/main/resources/licence/public.key

"$MVN" -q compile
tool() { java -cp target/classes com.example.billing.licence.LicenceTool "$@"; }

case "${1:-}" in
  keys) tool keys "$PRIVATE" "$PUBLIC" ;;
  make) tool make "$PRIVATE" "$3" "$4" "licences/$2.licence" "${@:5}" ;;
  check) tool check "$PUBLIC" "$2" ;;
  *) tool features ;;
esac
