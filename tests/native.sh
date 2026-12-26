#!/usr/bin/env bash
# Run the Android UCI executable using Linux's ELF support or qemu-user.
set -euo pipefail
cd "$(dirname "$0")/.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -d "$out" app/src/main/java/cn/yiju/xiangqi/{Engine,Pika,Forecast}.java tests/{EngineTest,PikaTest,ForecastNative}.java
assets="${ASSETS:-$PWD/app/src/main/assets}"
if (( $# == 0 )); then
    if [[ "$(uname -m)" == aarch64 ]]; then abi=arm64-v8a; else abi=x86_64; fi
    set -- "$PWD/app/src/main/jniLibs/$abi/libpikafish.so"
fi
java -cp "$out" cn.yiju.xiangqi.PikaTest "$assets" "$@"
java -cp "$out" cn.yiju.xiangqi.ForecastNative "$assets" "$@"
