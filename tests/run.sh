#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -source 8 -target 8 -Xlint:-options -encoding UTF-8 -d "$out" app/src/main/java/cn/yiju/xiangqi/{Engine,Vision,Locator,Pika,Forecast,ReplyGrade,PracticeProbe,PracticeTurns,AutoBoard,ColdBoard,GlyphWeights,LastMove,BoardReader,BoardTurn}.java tests/*Test.java
run_test(){
    java -Djava.awt.headless=true -cp "$out" "cn.yiju.xiangqi.$1" "${@:2}"
}
for suite in EngineTest VisionTest PikaTest ForecastTest ReplyGradeTest PracticeTurnsTest PracticeProbeTest BoardTurnTest BoardReaderTest; do
    run_test "$suite"
done
run_test AutoBoardTest "${@:1:1}"
run_test LastMoveTest "$@"
