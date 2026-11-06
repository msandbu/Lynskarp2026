#!/usr/bin/env bash
# Bygger BaatRadar.apk uten Gradle/Android Studio.
# Krever (Debian/Ubuntu): android-sdk-platform-23 android-sdk-build-tools dalvik-exchange openjdk
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
OUT=build
VERSION_CODE=${VERSION_CODE:-1}
VERSION_NAME=${VERSION_NAME:-1.0}
rm -rf "$OUT" && mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes"

echo "== Ressurser (aapt2)"
aapt2 compile --dir app/res -o "$OUT/res/res.zip"
aapt2 link -I "$SDK" --manifest app/AndroidManifest.xml -o "$OUT/base.apk" --java "$OUT/gen" \
  --min-sdk-version 21 --target-sdk-version 34 --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  "$OUT/res/res.zip"

echo "== Java (javac)"
javac -nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8 -bootclasspath "$SDK" -d "$OUT/classes" \
  $(find app/src "$OUT/gen" -name '*.java')

echo "== Dex (dx)"
dalvik-exchange --dex --min-sdk-version=21 --output="$OUT/classes.dex" "$OUT/classes"

echo "== Pakking"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT" && zip -q -j unsigned.apk classes.dex)
zipalign -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

KS=${KEYSTORE:-baatradar.keystore}
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -storepass baatradar -keypass baatradar -alias baatradar \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=BaatRadar, O=Privat, C=NO"
fi
apksigner sign --ks "$KS" --ks-pass pass:baatradar --key-pass pass:baatradar --ks-key-alias baatradar \
  --min-sdk-version 21 --out BaatRadar.apk "$OUT/aligned.apk"
apksigner verify --verbose BaatRadar.apk | head -5
ls -la BaatRadar.apk
