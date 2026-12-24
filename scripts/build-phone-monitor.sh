#!/usr/bin/env bash
# Build the phone-monitor APK.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
PROJ="$ROOT/src/phone-monitor"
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

cd "$PROJ"
OUT="$PROJ/build"
rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/gen"

"$AAPT" package -f \
    -M AndroidManifest.xml \
    -S res \
    -I "$ANDROID_JAR" \
    -J "$OUT/gen" \
    -F "$OUT/resources.apk"

javac -source 8 -target 8 \
    -classpath "$ANDROID_JAR" \
    -d "$OUT/classes" \
    $(find src "$OUT/gen" -name '*.java')

"$D8" --min-api 21 --lib "$ANDROID_JAR" \
    --output "$OUT/dex" \
    $(find "$OUT/classes" -name '*.class')

python3 - "$OUT" <<'PY'
import os, sys, zipfile
out = sys.argv[1]
res = os.path.join(out, "resources.apk")
merged = os.path.join(out, "unsigned.apk")
with zipfile.ZipFile(res) as zin, zipfile.ZipFile(merged, "w") as zout:
    for item in zin.infolist():
        if item.filename == "classes.dex":
            continue
        zout.writestr(item, zin.read(item.filename))
    zout.write(os.path.join(out, "dex", "classes.dex"), "classes.dex")
PY

"$ZIPALIGN" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

if [ -n "${KEYSTORE:-}" ]; then
    "$APKSIGNER" sign \
        --ks "$KEYSTORE" \
        --ks-key-alias "${KEY_ALIAS:-androiddebugkey}" \
        --ks-pass "pass:${KEY_PASS:-android}" \
        --key-pass "pass:${STORE_PASS:-${KEY_PASS:-android}}" \
        --out "$OUT/phone-monitor.apk" \
        "$OUT/aligned.apk"
    "$APKSIGNER" verify --verbose "$OUT/phone-monitor.apk"
else
    cp "$OUT/aligned.apk" "$OUT/phone-monitor-unsigned.apk"
    echo "no KEYSTORE set; wrote $OUT/phone-monitor-unsigned.apk"
fi
