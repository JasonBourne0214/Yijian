#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
if (( $# < 2 || $# > 3 )); then
    echo "Usage: bash play.sh ../engine/pikafish ../engine/pikafish.nnue [milliseconds]" >&2
    echo "Relative paths are resolved from the script's directory." >&2
    exit 2
fi
test -x "$1" && test -r "$2" || { echo 'Engine or model unavailable' >&2; exit 2; }
sha256sum --check baseline.sha256
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -d . Engine.java MatchBench.java
mkdir -p rerun
binary=$(realpath --relative-to=rerun "$1")
network=$(realpath --relative-to=rerun "$2")
cd rerun
sha256sum "$binary" "$network" > engines.sha256
java -Xms96m -Xmx256m -XX:ActiveProcessorCount=2 -cp .. cn.yiju.xiangqi.MatchBench "$binary" "$network" "${3:-120}" | tee result.txt
python3 ../verify.py "$binary" "$network" | tee verified.txt
