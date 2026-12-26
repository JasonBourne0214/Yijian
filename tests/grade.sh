#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -d "$out" app/src/main/java/cn/yiju/xiangqi/{Engine,Pika,PracticeTurns,ReplyGrade}.java tests/ReplyGradeTest.java
java -cp "$out" cn.yiju.xiangqi.ReplyGradeTest
