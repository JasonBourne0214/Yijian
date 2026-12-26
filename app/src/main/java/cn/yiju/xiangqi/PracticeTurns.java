package cn.yiju.xiangqi;

/** Match two clean, normalized boards (black at top) during local practice. */
public final class PracticeTurns {
    private PracticeTurns() {}

    /**
     * Return 0 for an unchanged board, 1 or 2 for a unique legal path of that
     * length, and -1 for invalid, ambiguous or unrecognized transitions.
     * Only consecutive stable observations should be supplied: a longer game
     * that returns to the same endpoint cannot be detected from two snapshots.
     */
    public static int advance(char[] before, boolean redToMove, char[] after) {
        return Math.max(-1, paths(before, redToMove, after));
    }

    // A single missing or ambiguous piece of the active color cannot be a
    // legal move. Let the caller keep sampling without committing this image
    // or fabricating a piece. Two uncertain squares require normal rejection.
    static boolean possibleLift(char[] before,boolean red,char[] after,boolean[] unsure) {
        boolean one=false;
        for(int i=0;i<90;i++){
            if(!unsure[i] && before[i]==after[i])continue;
            if(one || before[i]=='.' || Character.isUpperCase(before[i])!=red)return false;
            if(!unsure[i] && after[i]!='.')return false;
            one=true;
        }
        return one;
    }

    // Only the vacated, previously occupied square may be uncertain. Reject
    // even a *different* legal endpoint with any piece on the doubtful square.
    static int source(char[] before, boolean red, char[] after, boolean[] unsure) {
        if (unsure == null || unsure.length != 90 || paths(before,red,after) <= 0) return -1;
        int at = -1;
        for (int i = 0; i < 90; i++) if (unsure[i]) {
            if (at >= 0 || after[i] != '.' || before[i] == '.') return -1;
            at = i;
        }
        if (at < 0) return -1;
        char[] other = after.clone();
        for (char piece : "rnbackpRNBACKP".toCharArray()) {
            other[at] = piece;
            if (paths(before,red,other) != -1) return -1;
        }
        return at;
    }

    private static int paths(char[] before, boolean redToMove, char[] after) {
        return paths(before,redToMove,after,null);
    }

    // -2 distinguishes multiple paths from impossible boards internally.
    // The caller may use the first move only if the final path count is unique.
    static int paths(char[] before, boolean redToMove, char[] after, int[] firstMove) {
        if (after == null || after.length != 90 || Engine.validate(before, redToMove) != null)
            return -1;
        int changes = 0;
        for (int i = 0; i < 90; i++) {
            if (before[i] != after[i] && ++changes > 4) return -1;
        }
        if (changes < 2) return changes == 0 ? 0 : -1;

        Engine.Position pos = new Engine.Position(before);
        int side = redToMove ? 1 : -1;
        int[] moves = new int[128], replies = new int[128];
        int n = pos.generate(side, moves, false);
        int answer = -1;
        for (int i = 0; i < n; i++) {
            int move = moves[i], from = move >> 7, to = move & 127;
            // The first source is vacated or occupied by an opponent. The
            // destination stays occupied, even if the moving piece is taken.
            if (before[from] == after[from] || after[to] == '.') continue;
            // Don't require a change at 'to': a recapture by another piece
            // of the same type can restore its original appearance exactly.
            int reply = diffAfterFirst(before, after, from, to);
            if (reply < 0) continue;
            int captured = pos.make(move);
            boolean valid = !pos.inCheck(side) &&
                    (reply == 0 || legalReply(pos, -side, reply, replies));
            pos.undo(move, captured);
            if (valid) {
                if (answer != -1) return -2;
                answer = reply == 0 ? 1 : 2;
                if(firstMove!=null) firstMove[0]=move;
            }
        }
        return answer;
    }

    // Compare the hypothetical intermediate board to the final one. A legal
    // reply has exactly one new vacancy and one destination with that piece.
    private static int diffAfterFirst(char[] before, char[] after, int from, int to) {
        int source = -1, target = -1;
        char piece = '.';
        for (int i = 0; i < 90; i++) {
            char mid = i == from ? '.' : i == to ? before[from] : before[i];
            if (mid == after[i]) continue;
            if (after[i] == '.') {
                if (source >= 0) return -1;
                source = i;
                piece = mid;
            } else {
                if (target >= 0) return -1;
                target = i;
            }
        }
        if (source < 0 && target < 0) return 0;
        if (source < 0 || target < 0 || after[target] != piece) return -1;
        return (source << 7) | target;
    }

    private static boolean legalReply(Engine.Position pos, int side, int move, int[] buffer) {
        int n = pos.generate(side, buffer, false);
        for (int i = 0; i < n; i++) {
            if (buffer[i] != move) continue;
            int captured = pos.make(move);
            boolean legal = !pos.inCheck(side);
            pos.undo(move, captured);
            return legal;
        }
        return false;
    }
}
