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
src=app/src/main/java/cn/yiju/xiangqi
compiler=(java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -source 8 -target 8 -Xlint:-options -d "$out")
# Keep Android types at the transport boundary. Match, the scanner and session are production code.
"${compiler[@]}" -cp "$api" "$src"/{Engine,Vision,Locator,Match,PracticeProbe,PracticeTurns,AutoBoard,ColdBoard,GlyphWeights,LastMove,BoardReader,BoardTurn,CaptureTiming}.java
"${compiler[@]}" -cp "$out:$api" tests/session/android/*/*.java tests/session/android/hardware/display/*.java \
    "$src/PracticeSession.java" tests/session/*Test.java
java -Djava.awt.headless=true -ea -cp "$out:$api" cn.yiju.xiangqi.SessionReplayTest
if [[ $# -gt 0 ]]; then
    clips=$1
    shift
    # Optionally vary the capture start offset, in video frames.
    if [[ $# -eq 0 ]]; then set -- 0; fi
    for phase in "$@"; do
        ffmpeg -nostdin -loglevel error -i "$clips/jj-play.mp4" -map 0:v:0 -pix_fmt rgba -f rawvideo pipe:1 |
            java -Djava.awt.headless=true -ea -cp "$out:$api" cn.yiju.xiangqi.SessionVideoTest "$clips/opening.jpg" "$phase"
        for clip in wood rookie; do
            ffmpeg -nostdin -loglevel error -i "$clips/$clip.mp4" -map 0:v:0 -vf scale=540:-2 -fps_mode passthrough -pix_fmt rgba -f rawvideo pipe:1 |
                java -Djava.awt.headless=true -ea -cp "$out:$api" cn.yiju.xiangqi.TianTianVideoTest "$clip" "$phase"
        done
    done
fi
