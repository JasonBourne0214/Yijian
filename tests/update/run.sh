#!/usr/bin/env bash
set -euo pipefail
api=${ANDROID_JAR:-"${ANDROID_HOME:-}/platforms/android-35/android.jar"}
if [[ ! -r "$api" ]]; then
    echo "请设置 ANDROID_JAR 或 ANDROID_HOME，使用 Android 35 的 android.jar。" >&2
    exit 2
fi
[[ "$api" == /* ]] || api="$PWD/$api"
cd "$(dirname "$0")/../.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp "$api" -d "$out" \
    app/src/main/java/cn/yiju/xiangqi/UpdateCheck.java tests/update/UpdateCheckTest.java
java -ea -cp "$out:$api" cn.yiju.xiangqi.UpdateCheckTest
