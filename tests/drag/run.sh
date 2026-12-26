#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -d "$out" android/*/*.java cn/yiju/xiangqi/*.java ../../app/src/main/java/cn/yiju/xiangqi/FloatingBar.java
java -ea -cp "$out" cn.yiju.xiangqi.Driver
