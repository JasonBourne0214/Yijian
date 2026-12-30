#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK path}"
BT=${BT:-"$ANDROID_HOME/build-tools/35.0.0"}
API=${API:-"$ANDROID_HOME/platforms/android-35/android.jar"}
SRC=app/src/main
mkdir -p build/local
D=$(mktemp -d build/local/work.XXXXXXXX)
trap 'rm -rf -- "$D"' EXIT
OUT=build/local/Yijian-0.8.1.apk
mkdir -p "$D"/{gen,classes,dex}
sed 's#<manifest #<manifest package="cn.yiju.xiangqi" #' "$SRC/AndroidManifest.xml" > "$D/AndroidManifest.xml"
"$BT/aapt2" compile --dir "$SRC/res" -o "$D/res.zip"
"$BT/aapt2" link -I "$API" -o "$D/app.zip" --java "$D/gen" --min-sdk-version 26 --target-sdk-version 35 --rename-manifest-package cn.yiju.xiangqi.next --version-code 9 -A "$SRC/assets" -A web -0 nnue --version-name 0.8.1 --manifest "$D/AndroidManifest.xml" "$D/res.zip"
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -source 8 -target 8 -bootclasspath "$API:$BT/core-lambda-stubs.jar" -d "$D/classes" $(find "$SRC/java" "$D/gen" -name '*.java')
java -m jdk.jartool/sun.tools.jar.Main cf "$D/classes.jar" -C "$D/classes" .
"$BT/d8" --min-api 26 --lib "$API" --output "$D/dex" "$D/classes.jar"
(cd "$D/dex" && zip -q -0 ../app.zip classes*.dex)
mkdir -p "$D/native/lib"
cp -a "$SRC/jniLibs/." "$D/native/lib/"
(cd "$D/native" && zip -q -r ../app.zip lib -i "*.so")
"$BT/zipalign" -f 4 "$D/app.zip" "$D/aligned.apk"
# A private workspace may already have a signing identity. Never package it.
if [[ -z "${KEYSTORE:-}" && -z "${KS_PASS:-}" && -f .local/yijian-next.jks && -f .local/pass ]]; then
    KEYSTORE="$PWD/.local/yijian-next.jks"
    export KS_PASS="$(cat .local/pass)"
fi
: "${KEYSTORE:=$HOME/.android/yijian-next.jks}"
: "${KS_PASS:?Set KS_PASS for the local signing key}"
if [ ! -e "$KEYSTORE" ]; then
    mkdir -p "$(dirname "$KEYSTORE")"
    keytool -genkeypair -keystore "$KEYSTORE" -alias yijian -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Yijian Local" -storepass:env KS_PASS -keypass:env KS_PASS
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass env:KS_PASS --out "$OUT" "$D/aligned.apk"
"$BT/apksigner" verify --verbose "$OUT"
"$BT/zipalign" -c 4 "$OUT"
echo "Built: $OUT"
