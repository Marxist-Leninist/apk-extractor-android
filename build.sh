#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/opt/android-sdk}}"
PLATFORM="${ANDROID_PLATFORM:-36}"
TARGET_SDK="${ANDROID_TARGET_SDK:-36}"
BUILD_TOOLS_VERSION="${ANDROID_BUILD_TOOLS:-36.0.0}"
BUILD_TOOLS="$SDK/build-tools/$BUILD_TOOLS_VERSION"
ANDROID_JAR="$SDK/platforms/android-$PLATFORM/android.jar"
AAPT2="$BUILD_TOOLS/aapt2"
D8="$BUILD_TOOLS/d8"
ZIPALIGN="$BUILD_TOOLS/zipalign"
APKSIGNER="$BUILD_TOOLS/apksigner"
BUILD="$PROJECT_DIR/build"
VERSION_CODE="${APK_INSTALLER_VERSION_CODE:-${APK_EXTRACTOR_VERSION_CODE:-3}}"
VERSION_NAME="${APK_INSTALLER_VERSION_NAME:-${APK_EXTRACTOR_VERSION_NAME:-2.0.0}}"
OUTPUT_APK="$BUILD/APK-Installer-v${VERSION_NAME}.apk"
HOME_DIR="${HOME:-/root}"
KEYSTORE="${APK_INSTALLER_KEYSTORE:-${APK_EXTRACTOR_KEYSTORE:-$HOME_DIR/.android/debug.keystore}}"
KEY_ALIAS="${APK_INSTALLER_KEY_ALIAS:-${APK_EXTRACTOR_KEY_ALIAS:-androiddebugkey}}"
KEYSTORE_PASSWORD="${APK_INSTALLER_KEYSTORE_PASSWORD:-${APK_EXTRACTOR_KEYSTORE_PASSWORD:-android}}"
KEY_PASSWORD="${APK_INSTALLER_KEY_PASSWORD:-${APK_EXTRACTOR_KEY_PASSWORD:-android}}"

for required in "$ANDROID_JAR" "$AAPT2" "$D8" "$ZIPALIGN" "$APKSIGNER"; do
  if [[ ! -e "$required" ]]; then
    echo "Missing Android build component: $required" >&2
    exit 1
  fi
done

if [[ ! -f "$KEYSTORE" ]]; then
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass "$KEYSTORE_PASSWORD" \
    -alias "$KEY_ALIAS" \
    -keypass "$KEY_PASSWORD" \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -dname "CN=APK Installer, OU=Android, O=OpenTransformers, L=Tamworth, C=GB"
fi

rm -rf "$BUILD"
mkdir -p "$BUILD/generated" "$BUILD/classes" "$BUILD/dex"

"$AAPT2" compile --dir "$PROJECT_DIR/res" -o "$BUILD/resources.zip"
"$AAPT2" link \
  -o "$BUILD/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$PROJECT_DIR/AndroidManifest.xml" \
  --java "$BUILD/generated" \
  --min-sdk-version 23 \
  --target-sdk-version "$TARGET_SDK" \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  "$BUILD/resources.zip"

find "$PROJECT_DIR/src" "$BUILD/generated" -name '*.java' -print > "$BUILD/sources.list"
javac \
  -source 8 \
  -target 8 \
  -encoding UTF-8 \
  -bootclasspath "$ANDROID_JAR" \
  -d "$BUILD/classes" \
  @"$BUILD/sources.list"

jar cf "$BUILD/classes.jar" -C "$BUILD/classes" .
"$D8" --min-api 23 --lib "$ANDROID_JAR" --output "$BUILD/dex" "$BUILD/classes.jar"
cp "$BUILD/unsigned.apk" "$BUILD/unaligned.apk"
(
  cd "$BUILD/dex"
  zip -q "$BUILD/unaligned.apk" classes*.dex
)
"$ZIPALIGN" -f -p 4 "$BUILD/unaligned.apk" "$BUILD/aligned.apk"
"$APKSIGNER" sign \
  --ks "$KEYSTORE" \
  --ks-key-alias "$KEY_ALIAS" \
  --ks-pass "pass:$KEYSTORE_PASSWORD" \
  --key-pass "pass:$KEY_PASSWORD" \
  --out "$OUTPUT_APK" \
  "$BUILD/aligned.apk"
"$APKSIGNER" verify --verbose --print-certs "$OUTPUT_APK"

echo
ls -lh "$OUTPUT_APK"
sha256sum "$OUTPUT_APK"
