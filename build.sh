#!/bin/bash
# Build Termux:Dsh with a local Android SDK and a keystore that is kept
# outside this repository. No signing secrets are stored in the tree.
set -euo pipefail
cd "$(dirname "$0")"

ANDROID_JAR="${ANDROID_JAR:-/root/uk/sdk/platforms/android-33/android.jar}"
LAMBDA_STUBS="${LAMBDA_STUBS:-/root/uk/sdk/build-tools/35.0.0/core-lambda-stubs.jar}"
R8_JAR="${R8_JAR:-/root/android-tools/r8.jar}"
KEYSTORE="${DSH_KEYSTORE:-../termux-dsh-signing/termux-dsh.keystore}"
KEY_ALIAS="${DSH_KEY_ALIAS:-termuxdsh}"
KEYSTORE_PASS="${DSH_KEYSTORE_PASS:?Set DSH_KEYSTORE_PASS to the keystore password}"
KEY_PASS="${DSH_KEY_PASS:-$KEYSTORE_PASS}"
VERSION_CODE="${VERSION_CODE:-58}"
VERSION_NAME="${VERSION_NAME:-2.2.54}"

for f in "$ANDROID_JAR" "$LAMBDA_STUBS" "$R8_JAR" "$KEYSTORE"; do
  if [ ! -f "$f" ]; then
    echo "missing required file: $f" >&2
    exit 1
  fi
done
for tool in aapt2 javac zip zipalign apksigner; do
  command -v "$tool" >/dev/null || { echo "missing tool: $tool" >&2; exit 1; }
done

rm -rf build dist
mkdir -p build/gen build/obj build/dex dist

aapt2 compile --dir res -o build/res.zip
aapt2 link -I "$ANDROID_JAR" --manifest AndroidManifest.xml -o build/unsigned.apk build/res.zip \
  -A assets --java build/gen --min-sdk-version 24 --target-sdk-version 28 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME"

javac -source 8 -target 8 -bootclasspath "$ANDROID_JAR:$LAMBDA_STUBS" \
  -classpath "build/gen:libs/webviewup.jar" -d build/obj \
  $(find java build/gen -name '*.java') 2>build/javac.log || {
    cat build/javac.log
    exit 1
  }
grep -v 'obsolete\|suppress warnings\|deprecat' build/javac.log || true

java -cp "$R8_JAR" com.android.tools.r8.D8 --min-api 24 --lib "$ANDROID_JAR" \
  --output build/dex $(find build/obj -name '*.class') libs/webviewup.jar

cp build/unsigned.apk build/app.apk
(cd build && zip -q -j app.apk dex/classes.dex)
zipalign -f 4 build/app.apk build/app-aligned.apk

apksigner sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" \
  --ks-pass "pass:$KEYSTORE_PASS" --key-pass "pass:$KEY_PASS" \
  --out "dist/TermuxDsh-${VERSION_NAME}.apk" build/app-aligned.apk
echo "built $(pwd)/dist/TermuxDsh-${VERSION_NAME}.apk"
