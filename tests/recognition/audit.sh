#!/usr/bin/env bash
set -euo pipefail
samples="$(cd "${1:?请指定包含 rookie.mp4 的目录}" && pwd)"
api=${ANDROID_JAR:-"${ANDROID_HOME:-}/platforms/android-35/android.jar"}
[[ "$api" == /* ]] || api="$PWD/$api"
if [[ ! -r "$api" ]]; then
    echo "请设置 ANDROID_JAR 或 ANDROID_HOME，使用 Android 35 的 android.jar。" >&2
    exit 2
fi
cd "$(dirname "$0")/../.."
src=${AUDIT_SRC:-app/src/main/java/cn/yiju/xiangqi}
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT

# Observe the same simulated clock and callbacks as tests/session/run.sh. Only
# copies in the temporary build directory get logging calls. Keep all decisions
# and assertions intact, including the existing checks of board, seat and turn.
sed -e 's/int state=frame.state;/MissAudit.sample(frame); int state=frame.state;/' \
    -e 's/int turn=BoardTurn.infer(m.board,path,mark);/& MissAudit.turn(path,mark,turn);/' \
    -e 's/confirm=m;confirmTurn=turn;/MissAudit.note("wait"); &/' \
    "$src/PracticeSession.java" > "$out/PracticeSession.java"
sed -e 's/VirtualDisplay display=new VirtualDisplay();/MissAudit.start(boards,keys); &/' \
    -e 's/video.readFully(pixels);/& MissAudit.frame(frame,pixels);/' \
    -e 's/last=i;seen.add(i);/& MissAudit.publish(i);/' \
    -e 's/void lost(String why){}/void lost(String why){MissAudit.note("lost");}/' \
    -e 's/unknown++;/& MissAudit.note("unknown");/' \
    -e 's/session.close();Handler.flush();/& MissAudit.finish(requests);/' \
    tests/session/TianTianVideoTest.java > "$out/TianTianVideoTest.java"
if [[ $(grep -c 'MissAudit[.]' "$out/PracticeSession.java") != 3 ||
      $(grep -c 'MissAudit[.]' "$out/TianTianVideoTest.java") != 6 ]]; then
    echo "采样代码有变动，请核对临时日志插入点。" >&2
    exit 2
fi

extra=()
if [[ -f "$src/ColdBoard.java" ]]; then
    extra=("$src/ColdBoard.java" "$src/GlyphWeights.java")
fi
javac -encoding UTF-8 -cp "$api" -d "$out" ${extra[@]+"${extra[@]}"} \
    "$src"/{Engine,Vision,Locator,Match,PracticeProbe,PracticeTurns,AutoBoard,LastMove,BoardReader,BoardTurn,CaptureTiming}.java
javac -encoding UTF-8 -cp "$out:$api" -d "$out" \
    tests/session/android/*/*.java tests/session/android/hardware/display/*.java \
    tests/recognition/MissAudit.java "$out"/{PracticeSession,TianTianVideoTest}.java
ffmpeg -nostdin -loglevel error -i "$samples/rookie.mp4" -map 0:v:0 \
    -vf scale=540:-2 -fps_mode passthrough -pix_fmt rgba -f rawvideo pipe:1 |
    java -Djava.awt.headless=true -ea -cp "$out:$api" cn.yiju.xiangqi.TianTianVideoTest rookie "${2:-0}"
