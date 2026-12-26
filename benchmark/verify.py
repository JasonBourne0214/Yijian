#!/usr/bin/env python3
"""Run from a directory containing games.tsv and result.txt."""
import collections
import csv
import pathlib
import re
import subprocess
import sys

if not __debug__:
    raise RuntimeError("Run without Python -O, all validation assertions are required")
exe, nnue = [str(pathlib.Path(f).resolve()) for f in sys.argv[1:3]]
with open('games.tsv', encoding="utf-8") as f:
    rows = list(csv.DictReader(f, delimiter='\t'))
with open('result.txt', encoding="utf-8") as f:
    summary = f.read().splitlines()
openings = {}
labels = []
terminals = []
for line in summary:
    if ' -> ' in line:
        line, fen = line.split(' -> ')
        _, seq, moves = line.split(' ', 2)
        openings[int(seq)] = (moves.split(), fen)
    elif '. Final FEN ' in line:
        label, fen = line.split('. Final FEN ')
        labels.append(label)
        terminals.append(fen)
assert len(terminals) == 16 and len(openings) == 8
initial = 'rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1'

def play(fen, move):
    """Independently reconstruct the next complete snapshot, including side to move."""
    def index(file, rank):
        return (9-int(rank))*9 + ord(file)-ord('a')
    squares, color = fen.split()[:2]
    board = list(re.sub(r'[1-9]',lambda m:'.'*int(m[0]),squares.replace('/','')))
    assert len(board) == 90
    a, b = index(*move[:2]), index(*move[2:])
    assert board[a] != '.' and board[a].isupper() == (color == 'w')
    captured = board[b] != '.'
    board[b], board[a] = board[a], '.'
    pieces = '/'.join(''.join(board[i:i+9]) for i in range(0,90,9))
    pieces = re.sub(r'\.+',lambda m:str(len(m[0])),pieces)
    return pieces+(' b' if color == 'w' else ' w')+' - - 0 1', captured

checked = []
for num, (moves, opening) in openings.items():
    pos = initial
    for move in moves:
        checked.append((pos,move))
        pos, capture = play(pos,move)
    assert pos == opening, num
setups = len(checked)
groups = set()
total = 0
for label, terminal in zip(labels,terminals):
    info = re.fullmatch(r'Opening (\d+) .+, Pika (red|black), (\d+) post-opening plies: (.+)',label)
    assert info, label
    seq, color, length, status = info.groups()
    assert (seq,color) not in groups
    groups.add((seq,color))
    moves = [r for r in rows if (r['opening'],r['pikaColor'])==(seq,color)]
    assert len(moves)==int(length)
    total += len(moves)
    pos = openings[int(seq)][1]
    counts = collections.Counter()
    no_capture = 0
    for i, row in enumerate(moves,1):
        assert pos == row['before'], (label,i,pos,row)
        assert row['side'] == ('red' if i%2 else 'black')
        assert row['engine'] == ('Pikafish' if row['side']==color else 'Java')
        assert int(row['ply']) == i
        counts[pos] += 1
        assert counts[pos] < 3 and no_capture < 120 and i <= 180
        checked.append((pos,row['move']))
        pos, capture = play(pos,row['move'])
        no_capture = 0 if capture else no_capture+1
    assert pos == terminal
    if status == 'unresolved: third occurrence':
        assert counts[pos] == 2
    elif status == 'unresolved: 120 plies without capture':
        assert no_capture == 120
    elif status == 'unresolved: ply cap':
        assert len(moves) == 180
    else:
        assert status.split()[0] == moves[-1]['engine']
assert total == len(rows)
assert groups == {(str(i),side) for i in range(1,9) for side in ('red','black')}
print('Replayed 16 games in 8 color-swapped pairs. All FENs, players and stop conditions match.')

commands = ['uci','setoption name Threads value 1','setoption name EvalFile value '+nnue,'isready']
for fen, move in checked:
    commands += ['position fen '+fen, 'go perft 1']
for fen in terminals:
    commands += ['position fen '+fen, 'd', 'go perft 1']
commands += ['quit']
proc = subprocess.run([exe],input='\n'.join(commands)+'\n',stdout=subprocess.PIPE,stderr=subprocess.STDOUT,
                      text=True,timeout=240,check=True)
parts = re.split(r'Nodes searched: [0-9]+',proc.stdout)[:-1]
assert len(parts) == len(checked)+len(terminals), (len(parts),len(rows),proc.stdout[:400])
for index,(fen,move) in enumerate(checked):
    moves = re.findall(r'^([a-i][0-9][a-i][0-9]): 1$',parts[index],re.M)
    assert move in moves, (index, fen, move, moves)
print('Pikafish perft 1 validated',setups,'setup plies and',len(rows),'played plies.')
for part,label in zip(parts[len(checked):],labels):
    moves = re.findall(r'^([a-i][0-9][a-i][0-9]): 1$',part,re.M)
    chk = re.search(r'^Checkers:(.*)$',part,re.M)
    assert chk, part
    checked_king = bool(chk.group(1).strip())
    assert ('unresolved' in label) == bool(moves)
    if not moves:
        assert checked_king == ('checkmate' in label)
    print(label,'legal replies =',len(moves),'checked =',checked_king)
