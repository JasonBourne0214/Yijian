#!/usr/bin/env bash
set -euo pipefail
samples="$(cd "${1:?请提供录屏及动图样本目录}" && pwd)"
cd "$(dirname "$0")/../.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
javac -encoding UTF-8 -d "$out" app/src/main/java/cn/yiju/xiangqi/{Engine,Vision,Locator,AutoBoard,ColdBoard,GlyphWeights,LastMove,PracticeProbe,PracticeTurns,BoardTurn,BoardReader}.java tests/recognition/*.java
for suite in SwitchReplay VideoReplay ColdReplay; do
    java -Djava.awt.headless=true -ea -cp "$out" "cn.yiju.xiangqi.$suite" "$samples"
done
