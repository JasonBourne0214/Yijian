#!/usr/bin/env bash
set -euo pipefail
samples="${1:?请指定含有 opening.jpg、middle1.gif、middle2.gif、middle3.gif 的样本目录}"
samples="$(cd "$samples" && pwd)"
cd "$(dirname "$0")/../.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
javac -encoding UTF-8 -d "$out" app/src/main/java/cn/yiju/xiangqi/{Vision,PracticeProbe,Engine,PracticeTurns}.java tests/jj/JjBoardTest.java
java -Djava.awt.headless=true -cp "$out" cn.yiju.xiangqi.JjBoardTest "$samples"/{opening.jpg,middle1.gif,middle2.gif,middle3.gif}
