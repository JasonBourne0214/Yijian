#!/usr/bin/env python3
"""Rerun or verify the fixed comparison using the recorded Android engine and NNUE."""
import argparse
import hashlib
from pathlib import Path
import subprocess
import sys
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
FILES = (
    ("lib/x86_64/libpikafish.so", "jniLibs/x86_64/libpikafish.so", 2132776,
     "376779205b1db9c7b5d77f09fe78ae7033ee325873ccb0270e433baa202bd0ad"),
    ("assets/pikafish.nnue", "assets/pikafish.nnue", 50308806,
     "071aefc0730e124876a97609a4a75624d62fa5d3155858c9646a1a8272e9e458"),
)
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("source", type=Path, help="APK or directory containing the app/ module")
opts = parser.add_mutually_exclusive_group()
opts.add_argument("--match", action="store_true", help="rerun all 16 games and verify them")
opts.add_argument("--check", action="store_true", help="check file identity only")
args = parser.parse_args()

def stage(source, destination, size, digest):
    sha = hashlib.sha256()
    with source, destination.open("wb") as out:
        while out.tell() < size:
            part = source.read(min(1048576, size - out.tell()))
            if not part:
                break
            sha.update(part)
            out.write(part)
        if out.tell() != size or source.read(1) or sha.hexdigest() != digest:
            raise SystemExit("Mismatch against recorded binary or network: "+destination.name)
    print(destination.name, digest, flush=True)

with tempfile.TemporaryDirectory(prefix="test-", dir=str(HERE)) as tmp:
    folder = Path(tmp)
    apk = None
    if not args.source.is_dir():
        apk = zipfile.ZipFile(args.source)
    try:
        for apkname, projectname, size, expected in FILES:
            if apk:
                src = apk.open(apkname)
            else:
                src = (args.source / "app" / "src" / "main" / projectname).open("rb")
            stage(src, folder / Path(apkname).name, size, expected)
    finally:
        if apk:
            apk.close()
    if args.check:
        sys.exit(0)
    exe = folder / "libpikafish.so"
    model = folder / "pikafish.nnue"
    exe.chmod(0o700)
    if args.match:
        subprocess.run(["bash", "play.sh", str(exe), str(model), "120"], cwd=HERE, check=True)
    else:
        subprocess.run([sys.executable,"../verify.py",str(exe),str(model)],cwd=HERE/"recorded",check=True)
