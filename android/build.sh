#!/usr/bin/env bash
set -euo pipefail
umask 077
cd "$(dirname "$0")"
root=$PWD
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
: "${sdk:?Set ANDROID_HOME to the Android SDK directory}"
bt="$sdk/build-tools/${BUILD_TOOLS:-34.0.0}"
api="$sdk/platforms/android-34/android.jar"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p build
# One ephemeral identity per pair. No release keystore is used.
openssl rand -hex 24 > "$tmp/key.pass"
keytool -genkeypair -keystore "$tmp/debug.p12" -storepass:file "$tmp/key.pass" \
  -alias sample -keyalg RSA -keysize 2048 -validity 365 -dname "CN=Local Demo"
for app in silver desk; do
  w="$tmp/$app"
  mkdir -p "$w/classes" "$w/gen"
  "$bt/aapt2" compile --dir "$app/res" -o "$w/res.zip"
  "$bt/aapt2" link -I "$api" --manifest "$app/AndroidManifest.xml" \
    --java "$w/gen" -o "$w/base.apk" "$w/res.zip"
  javac -J-Xmx192m -source 8 -target 8 -encoding UTF-8 -nowarn \
    -bootclasspath "$api" -classpath "$api" -d "$w/classes" \
    "$app"/src/*.java "$w/gen/org/example/reachout/$app/R.java"
  "$bt/d8" -JXmx192m --min-api 33 --lib "$api" --output "$w" "$w"/classes/org/example/reachout/"$app"/*.class
  (cd "$w" && zip -q base.apk classes.dex)
  "$bt/zipalign" -f -p 4 "$w/base.apk" "$w/aligned.apk"
  "$bt/apksigner" sign --ks "$tmp/debug.p12" --ks-pass "file:$tmp/key.pass" \
    --out "$w/$app.apk" "$w/aligned.apk"
  "$bt/apksigner" verify "$w/$app.apk"
done
for app in silver desk; do cp "$tmp/$app/$app.apk" "$root/build/$app.apk"; done
echo 'Built build/silver.apk and build/desk.apk'
