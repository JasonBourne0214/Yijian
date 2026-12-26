#!/usr/bin/env bash
# Rebuild Yiju's two Android UCI executables on Linux x86_64.
# Use unmodified Pikafish 745875989f50623d11feb921240cc3b584350255
# (2026-12-24 UTC), NDK r29, GNU make, bash, coreutils and awk.
# Usage: ANDROID_NDK_HOME=/path/to/android-ndk-r29 bash build.sh \
#   /path/to/unpacked-pikafish /path/to/pikafish.nnue /path/to/output
# Keep the .nnue file as an external runtime asset. Do not load these
# executables via JNI. Launch them with the asset's directory as cwd.
set -euo pipefail
export LC_ALL=C TZ=UTC
src=$(realpath "${1:?Pikafish source tree required}")
net=$(realpath "${2:?pikafish.nnue required}")
dest=${3:-"$PWD/out"}
mkdir -p "$dest"
dest=$(realpath "$dest")
bin=$(realpath "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the r29 directory}/toolchains/llvm/prebuilt/linux-x86_64/bin")
export PATH="$bin:$PATH"
[[ -f "$src/src/Makefile" && -f "$src/scripts/net.sh" && -x "$bin/llvm-strip" ]]
sha=071aefc0730e124876a97609a4a75624d62fa5d3155858c9646a1a8272e9e458
[[ $(sha256sum "$net" | cut -d' ' -f1) == "$sha" ]] || { echo 'Unexpected network weights' >&2; exit 1; }
work=$(mktemp -d "${TMPDIR:-/tmp}/yiju-pikafish.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
export GIT_CEILING_DIRECTORIES="$work"
build_abi() {
    local abi=$1 arch=$2 compiler=$3
    local flags="-Wl,-z,max-page-size=16384"
    # arm64-universal's final link already sets -static.
    [[ $abi == arm64-v8a ]] || flags="$flags -static"
    mkdir -p "$work/$abi" "$dest/$abi"
    cp -a "$src/src" "$src/scripts" "$work/$abi/"
    ln -sfn "$net" "$work/$abi/src/pikafish.nnue"
    make -j"${JOBS:-4}" -C "$work/$abi/src" build ARCH="$arch" COMP=ndk CXX="$compiler" \
        GIT_SHA=74587598 GIT_DATE=20261224 GIT_DIFFINDEX= EXTRALDFLAGS="$flags"
    local target="$work/$abi/libpikafish.so"
    llvm-strip --strip-all -o "$target" "$work/$abi/src/pikafish"
    local headers=()
    mapfile -t headers < <(llvm-readelf -lW "$target" | awk '$1=="LOAD" {print $NF}')
    (( ${#headers[@]} > 0 ))
    for align in "${headers[@]}"; do (( align >= 16384 )); done
    if llvm-readelf -lW -d "$target" | grep -E 'INTERP|NEEDED'; then
        echo "Expected a static executable for $abi" >&2
        exit 1
    fi
    install -m755 "$target" "$dest/$abi/libpikafish.so"
    sha256sum "$dest/$abi/libpikafish.so"
}
build_abi arm64-v8a arm64-universal aarch64-linux-android26-clang++
build_abi x86_64 x86-64 x86_64-linux-android26-clang++
