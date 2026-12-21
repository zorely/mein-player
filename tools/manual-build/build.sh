#!/usr/bin/env bash
# Manual APK build without Gradle (VM blocks the Gradle daemon's TCP socket).
# Pipeline: aapt2 (resources) -> kotlinc (Compose) -> d8 (dex) -> zipalign -> apksigner.
set -euo pipefail
cd "$(dirname "$0")/../.."
ROOT=$PWD
export JAVA_HOME=${JAVA_HOME:-$HOME/workspace/tools/jdk-kotlin/jdk-21.0.13.1+2}
export PATH="$JAVA_HOME/bin:$PATH"
ANDROID_HOME=${ANDROID_HOME:-$HOME/workspace/tools/android-sdk}
BT=$ANDROID_HOME/build-tools/35.0.0
ANDROID_JAR=$ANDROID_HOME/platforms/android-35/android.jar
KOTLINC=$HOME/workspace/tools/jdk-kotlin/kotlinc/bin/kotlinc
OUT=$ROOT/build-manual
rm -rf "$OUT"
mkdir -p "$OUT/aar" "$OUT/flat" "$OUT/gen" "$OUT/classes"

echo "== extract AARs"
for aar in .deps/main/*.aar; do
  name=$(basename "$aar" .aar)
  mkdir -p "$OUT/aar/$name"
  (cd "$OUT/aar/$name" && unzip -qo "$ROOT/$aar")
done

echo "== aapt2 compile resources"
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/flat/app.zip"
FLATS=("$OUT/flat/app.zip")
for d in "$OUT"/aar/*/res; do
  [ -d "$d" ] || continue
  name=$(basename "$(dirname "$d")")
  # media3-session values duplicate androidx.media values (AGP merger dedupes;
  # aapt2 link cannot). Keep only session's strings, drop duplicated
  # color/integer/style entries; media's res provides the rest.
  if [ "$name" = "media3-session-1.5.1" ]; then
    python3 - "$d" <<'PYEOF'
import pathlib, sys, xml.etree.ElementTree as ET
for f in pathlib.Path(sys.argv[1]).glob('values*/values*.xml'):
    tree = ET.parse(f); root = tree.getroot()
    for child in list(root):
        if child.tag != 'string':
            root.remove(child)
    tree.write(f, encoding='utf-8', xml_declaration=True)
PYEOF
  fi
  if [ -n "$(find "$d" -type f | head -1)" ]; then
    "$BT/aapt2" compile --dir "$d" -o "$OUT/flat/$name.zip" 2>"$OUT/flat/$name.err" || {
      echo "aapt2 compile failed for $name"; cat "$OUT/flat/$name.err"; exit 1; }
    FLATS+=("$OUT/flat/$name.zip")
  fi
done

echo "== aapt2 link"
"$BT/aapt2" link \
  -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  --java "$OUT/gen" \
  --custom-package com.meinmusicplayer \
  --min-sdk-version 26 --target-sdk-version 35 \
  --version-code 1 --version-name 1.0.0 \
  --auto-add-overlay \
  -o "$OUT/resources.apk" \
  "${FLATS[@]}"

echo "== classpath"
CP="$ANDROID_JAR"
for j in .deps/main/*.jar; do CP="$CP:$ROOT/$j"; done
for j in "$OUT"/aar/*/classes.jar; do [ -f "$j" ] && CP="$CP:$j"; done
# AAR libs/*.jar
for j in "$OUT"/aar/*/libs/*.jar; do [ -f "$j" ] && CP="$CP:$j"; done
echo "$CP" > "$OUT/classpath.txt"

echo "== kotlinc"
find app/src/main/java -name '*.kt' > "$OUT/sources.txt"
find "$OUT/gen" -name '*.java' >> "$OUT/sources.txt"
"$JAVA_HOME/bin/java" -Xmx1600m -Dfile.encoding=UTF-8 \
  -cp "$ROOT/.deps/kotlin-compiler-embeddable-2.0.21.jar:$ROOT/.deps/trove4j.jar:$ROOT/.deps/kotlin-stdlib-2.0.21.jar:$ROOT/.deps/main/kotlinx-coroutines-core-jvm-1.9.0.jar:$ROOT/.deps/main/annotations-23.0.0.jar" \
  org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -classpath "$CP" \
  -Xplugin="$ROOT/.deps/kotlin-compose-compiler-plugin-embeddable-2.0.21.jar" \
  -P plugin:androidx.compose.compiler.plugins.kotlin:suppressKotlinVersionCompatibilityCheck=true \
  -jvm-target 17 -no-stdlib -no-reflect \
  -d "$OUT/classes" \
  @"$OUT/sources.txt"

echo "== d8"
(cd "$OUT/classes" && zip -qr "$OUT/app-classes.jar" .)
DEX_INPUTS=("$OUT/app-classes.jar")
for j in .deps/main/*.jar; do DEX_INPUTS+=("$ROOT/$j"); done
for j in "$OUT"/aar/*/classes.jar; do [ -f "$j" ] && DEX_INPUTS+=("$j"); done
for j in "$OUT"/aar/*/libs/*.jar; do [ -f "$j" ] && DEX_INPUTS+=("$j"); done
mkdir -p "$OUT/dex"
JAVA_OPTS="-Xmx1600m" "$BT/d8" --min-api 26 --lib "$ANDROID_JAR" \
  --output "$OUT/dex" "${DEX_INPUTS[@]}" 2> "$OUT/d8.log" || { tail -40 "$OUT/d8.log"; exit 1; }
ls "$OUT/dex"

echo "== package"
cp "$OUT/resources.apk" "$OUT/unsigned.apk"
mkdir -p "$OUT/pkg/lib/arm64-v8a"
for so in "$OUT"/aar/*/jni/arm64-v8a/*.so; do
  [ -f "$so" ] && cp "$so" "$OUT/pkg/lib/arm64-v8a/"
done
cp "$OUT"/dex/*.dex "$OUT/pkg/"
(cd "$OUT/pkg" && zip -qr "$OUT/unsigned.apk" classes*.dex lib)
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "== sign (debug key, sideload)"
KS=$OUT/debug.keystore
if [ ! -f "$KS" ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/Mein-Player-Android-ARM64-v1.0.0.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --print-certs "$OUT/Mein-Player-Android-ARM64-v1.0.0.apk" | head -3
"$BT/aapt2" dump badging "$OUT/Mein-Player-Android-ARM64-v1.0.0.apk" | head -8
"$BT/aapt2" dump permissions "$OUT/Mein-Player-Android-ARM64-v1.0.0.apk"
ls -la "$OUT/Mein-Player-Android-ARM64-v1.0.0.apk"
sha256sum "$OUT/Mein-Player-Android-ARM64-v1.0.0.apk"
