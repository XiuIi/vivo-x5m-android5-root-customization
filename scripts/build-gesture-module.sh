#!/usr/bin/env bash
# Build the Xposed gesture module APK.
#
# Environment:
#   ANDROID_HOME or ANDROID_SDK_ROOT  Android SDK root
#   ANDROID_JAR                       android.jar (default: platform 34)
#   BUILD_TOOLS                       build-tools dir (default: 34.0.0)
#   KEYSTORE / KEY_ALIAS / KEY_PASS / STORE_PASS  signing options (optional)
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
PROJ="$ROOT/src/gesture-module"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
ANDROID_JAR="${ANDROID_JAR:-$SDK/platforms/android-34/android.jar}"
BUILD_TOOLS="${BUILD_TOOLS:-$SDK/build-tools/34.0.0}"

AAPT="$BUILD_TOOLS/aapt"
D8="$BUILD_TOOLS/d8"
ZIPALIGN="$BUILD_TOOLS/zipalign"
APKSIGNER="$BUILD_TOOLS/apksigner"

for tool in "$AAPT" "$D8" "$ZIPALIGN" "$APKSIGNER"; do
    [ -x "$tool" ] || { echo "missing build tool: $tool" >&2; exit 1; }
done
[ -f "$ANDROID_JAR" ] || { echo "missing android.jar: $ANDROID_JAR" >&2; exit 1; }

OUT="$PROJ/build"
rm -rf "$OUT"
mkdir -p "$OUT/stubs" "$OUT/classes" "$OUT/dex"

cd "$PROJ"

javac -source 8 -target 8 -classpath "$ANDROID_JAR" -d "$OUT/stubs" \
    $(find stubs -name '*.java')

javac -source 8 -target 8 \
    -classpath "$ANDROID_JAR:$OUT/stubs" \
    -d "$OUT/classes" \
    $(find src -name '*.java')

"$D8" --min-api 21 --lib "$ANDROID_JAR" \
    --output "$OUT/dex" \
    $(find "$OUT/classes" -name '*.class')

"$AAPT" package -f -M AndroidManifest.xml -I "$ANDROID_JAR" \
    -F "$OUT/base.apk"

python3 - "$OUT" "$PROJ" <<'PY'
import os, sys, zipfile
out, proj = sys.argv[1], sys.argv[2]
base = os.path.join(out, "base.apk")
merged = os.path.join(out, "unsigned.apk")
with zipfile.ZipFile(base) as zin, zipfile.ZipFile(merged, "w") as zout:
    for item in zin.infolist():
        if item.filename == "assets/xposed_init":
            continue
        zout.writestr(item, zin.read(item.filename))
    zout.write(os.path.join(out, "dex", "classes.dex"), "classes.dex")
    with open(os.path.join(proj, "assets", "xposed_init"), "rb") as f:
        zout.writestr("assets/xposed_init", f.read())
PY

"$ZIPALIGN" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

if [ -n "${KEYSTORE:-}" ]; then
    "$APKSIGNER" sign \
        --ks "$KEYSTORE" \
        --ks-key-alias "${KEY_ALIAS:-androiddebugkey}" \
        --ks-pass "pass:${KEY_PASS:-android}" \
        --key-pass "pass:${STORE_PASS:-${KEY_PASS:-android}}" \
        --out "$OUT/GestureControl.apk" \
        "$OUT/aligned.apk"
    "$APKSIGNER" verify --verbose "$OUT/GestureControl.apk"
else
    cp "$OUT/aligned.apk" "$OUT/GestureControl-unsigned.apk"
    echo "no KEYSTORE set; wrote $OUT/GestureControl-unsigned.apk"
fi
