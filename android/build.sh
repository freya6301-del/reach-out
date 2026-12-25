#!/usr/bin/env bash
set -euo pipefail
umask 077
cd "$(dirname "$0")"
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
: "${sdk:?Set ANDROID_HOME to the Android SDK directory}"
bt="$sdk/build-tools/${BUILD_TOOLS:-34.0.0}"
api="$sdk/platforms/android-34/android.jar"
w=$(mktemp -d)
trap 'rm -rf "$w"' EXIT
mkdir -p build "$w/classes" "$w/gen"
"$bt/aapt2" compile --dir res -o "$w/res.zip"
"$bt/aapt2" link -I "$api" --manifest AndroidManifest.xml --java "$w/gen" -A assets -o "$w/base.apk" "$w/res.zip"
javac -J-Xmx192m --release 8 -encoding UTF-8 -nowarn -classpath "$api" -d "$w/classes" src/*.java "$w/gen/org/example/reachout/R.java"
"$bt/d8" -JXmx224m --min-api 33 --lib "$api" --output "$w" "$w"/classes/org/example/reachout/*.class
(cd "$w" && zip -q base.apk classes.dex)
"$bt/zipalign" -f -p 4 "$w/base.apk" "$w/aligned.apk"
if [[ -n ${REACH_KEYSTORE:-} ]]; then
  "$bt/apksigner" sign --ks "$REACH_KEYSTORE" --ks-key-alias "${REACH_ALIAS:-reach}" --out "$w/app.apk" "$w/aligned.apk"
else
  openssl rand -hex 24 > "$w/pass"
  keytool -genkeypair -keystore "$w/test.p12" -storepass:file "$w/pass" -alias test -keyalg RSA -keysize 2048 -validity 365 -dname "CN=Local Demo"
  "$bt/apksigner" sign --ks "$w/test.p12" --ks-pass "file:$w/pass" --out "$w/app.apk" "$w/aligned.apk"
fi
"$bt/apksigner" verify "$w/app.apk"
"$bt/zipalign" -c -p 4 "$w/app.apk"
cp "$w/app.apk" build/reach-out.apk
echo 'Built build/reach-out.apk'
