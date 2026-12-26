#!/usr/bin/env bash
set -euo pipefail
api=${ANDROID_JAR:-"${ANDROID_HOME:-}/platforms/android-35/android.jar"}
if [[ ! -r "$api" ]]; then
    echo "请设置 ANDROID_JAR 指向 android.jar，或设置 ANDROID_HOME 并安装 Android 35 平台。" >&2
    exit 2
fi
[[ "$api" == /* ]] || api="$PWD/$api"
cd "$(dirname "$0")/../.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
src=app/src/main/java/cn/yiju/xiangqi
tests=tests/study
compiler=(java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -source 8 -target 8 -Xlint:-options -d "$out")
# Compile Match against the full SDK. Only the panel uses the headless UI and fake worker.
"${compiler[@]}" -cp "$api" "$src"/{Engine,Vision,Locator,AutoBoard,ColdBoard,GlyphWeights,Pika,Match}.java
"${compiler[@]}" -cp "$out:$api" "$src/StudyPanel.java" "$tests/StudyPanelTest.java" \
  "$tests"/stubs/android/*/*.java "$tests"/stubs/cn/yiju/xiangqi/*.java
java -ea -cp "$out:$api" cn.yiju.xiangqi.StudyPanelTest
