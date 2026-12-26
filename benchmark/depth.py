#!/usr/bin/env python3
"""Print fixed-depth decisions on reproducible positions. Pass the UCI command as arguments."""
from pathlib import Path
import csv, sys, subprocess
root = Path(__file__).resolve().parent
if len(sys.argv) < 2:
    sys.exit("usage: python3 depth.py /absolute/path/to/engine [arguments]")
directory = root.parent / 'app/src/main/assets'
with (root/'recorded/games.tsv').open(encoding='utf-8') as games:
    cases = [(int(r['opening']), 'start' if r['ply']=='1' else r['pikaColor'], r['before'])
             for r in csv.DictReader(games, delimiter='\t')
             if (r['pikaColor']=='red' and r['ply']=='1') or r['ply']=='16']
assert len(cases)==24
proc = subprocess.Popen(sys.argv[1:], cwd=directory, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                        text=True, errors='replace', stderr=subprocess.STDOUT)
def command(text, marker):
    print(text, file=proc.stdin, flush=True)
    pv = None
    for line in proc.stdout:
        if line.startswith('info depth 12 ') and ' pv ' in line:
            pv = line.split()
        if line.startswith(marker):
            return line.split(), pv
    raise RuntimeError("UCI process quit")
try:
    command('uci','uciok')
    command('setoption name Threads value 1\nsetoption name Hash value 16\nisready','readyok')
    print('opening\tcase\tbestmove\tscore\tnodes\tfen', flush=True)
    for opening, label, fen in sorted(cases):
        command('ucinewgame\nisready','readyok')
        best, info = command('position fen '+fen+'\ngo depth 12','bestmove')
        if info is None or best[1]!=info[info.index('pv')+1]:
            raise ValueError('Invalid response for '+fen)
        score = info.index('score')
        print(opening,label,best[1],' '.join(info[score+1:score+3]),info[info.index('nodes')+1],fen,sep='\t',flush=True)
    print('quit', file=proc.stdin, flush=True)
    assert proc.wait(timeout=10)==0
finally:
    if proc.poll() is None:
        proc.kill()
        proc.wait()
