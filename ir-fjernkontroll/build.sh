#!/usr/bin/env bash
# Bygger IR-Fjernkontroll.apk uten Gradle.
# Krever (Ubuntu/Debian): apt install android-sdk android-sdk-platform-23 apksigner openjdk-17-jdk
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_SDK:-/usr/lib/android-sdk}
BT=$(ls -d "$SDK"/build-tools/*/ | grep -v debian | sort -V | tail -1)
JAR=$(ls "$SDK"/platforms/android-*/android.jar | sort -V | tail -1)
OUT=build
rm -rf "$OUT" && mkdir -p "$OUT/gen" "$OUT/classes"

"$BT/aapt" package -f -m -J "$OUT/gen" -M AndroidManifest.xml -S res -I "$JAR" -F "$OUT/unsigned.apk"
javac --release 8 -nowarn -classpath "$JAR" -d "$OUT/classes" \
  $(find src "$OUT/gen" -name '*.java')
"$BT/dx" --dex --output="$OUT/classes.dex" "$OUT/classes"
(cd "$OUT" && "$BT/aapt" add unsigned.apk classes.dex >/dev/null)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

if [ ! -f signing.keystore ]; then
  keytool -genkeypair -keystore signing.keystore -storepass android -keypass android \
    -alias irremote -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=IR Fjernkontroll" >/dev/null 2>&1
fi
apksigner sign --ks signing.keystore --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias irremote --out IR-Fjernkontroll.apk "$OUT/aligned.apk"
apksigner verify IR-Fjernkontroll.apk
echo "Ferdig: $(pwd)/IR-Fjernkontroll.apk"
