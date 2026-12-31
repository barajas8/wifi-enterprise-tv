#!/usr/bin/env bash
# Compila el APK sin Gradle, usando solo las herramientas del Android SDK.
#
# Requisitos:
#   - JDK 8 o superior (javac, jar)
#   - Android SDK con "platforms;android-28" y "build-tools" (aapt2, d8, zipalign, apksigner)
#
# Uso:
#   ANDROID_HOME=/ruta/al/sdk ./scripts/build-sdk.sh            -> APK de depuración (clave debug)
#   KEYSTORE=mi-clave.jks KEY_ALIAS=release ./scripts/build-sdk.sh  -> APK firmado con tu clave
set -euo pipefail

cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Define ANDROID_HOME con la ruta del Android SDK}"

BT_DIR="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)"
ANDROID_JAR="$ANDROID_HOME/platforms/android-28/android.jar"
[ -f "$ANDROID_JAR" ] || { echo "Falta $ANDROID_JAR (instala platforms;android-28)"; exit 1; }

SRC=app/src/main
OUT=build/sdk
rm -rf "$OUT" && mkdir -p "$OUT/compiled" "$OUT/classes" "$OUT/dex" "$OUT/gen"

echo "==> Recursos"
"$BT_DIR/aapt2" compile --dir "$SRC/res" -o "$OUT/compiled/res.zip"
"$BT_DIR/aapt2" link -I "$ANDROID_JAR" --manifest "$SRC/AndroidManifest.xml" \
  -o "$OUT/base.apk" "$OUT/compiled/res.zip" --java "$OUT/gen" \
  --min-sdk-version 21 --target-sdk-version 28

echo "==> Java"
# -parameters evita un fallo de d8 (build-tools 34) con las clases anónimas compiladas por JDK 21.
javac -nowarn -Xlint:none -parameters -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" \
  -d "$OUT/classes" $(find "$SRC/java" "$OUT/gen" -name '*.java')
(cd "$OUT/classes" && jar cf ../classes.jar .)

echo "==> DEX"
"$BT_DIR/d8" --release --min-api 21 --lib "$ANDROID_JAR" --output "$OUT/dex" "$OUT/classes.jar"

echo "==> Empaquetado"
cp "$OUT/base.apk" "$OUT/unaligned.apk"
(cd "$OUT/dex" && zip -q -X ../unaligned.apk classes.dex)
"$BT_DIR/zipalign" -f -p 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"

echo "==> Firma"
if [ -n "${KEYSTORE:-}" ]; then
  "$BT_DIR/apksigner" sign --ks "$KEYSTORE" --ks-key-alias "${KEY_ALIAS:-release}" \
    --out "$OUT/WiFiEnterpriseTV.apk" "$OUT/aligned.apk"
else
  DEBUG_KS="$HOME/.android/debug.keystore"
  if [ ! -f "$DEBUG_KS" ]; then
    mkdir -p "$HOME/.android"
    keytool -genkeypair -keystore "$DEBUG_KS" -storepass android -keypass android \
      -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug"
  fi
  "$BT_DIR/apksigner" sign --ks "$DEBUG_KS" --ks-pass pass:android --ks-key-alias androiddebugkey \
    --out "$OUT/WiFiEnterpriseTV-debug.apk" "$OUT/aligned.apk"
fi

echo "Listo: $(ls "$OUT"/WiFiEnterpriseTV*.apk)"
