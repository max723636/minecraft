package dev.minechess.engine;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.PieceType;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;
import dev.minechess.chess.ChessGame;
import java.io.IOException;
import java.util.*;

/**
 * Small built-in opponent: negamax with alpha-beta pruning, iterative deepening, a capture search at the
 * leaves, and material plus piece-square scores. Lower levels search less deep and pick randomly among
 * moves that are almost as good as the best one, so they make believable mistakes.
 */
public final class SimpleEngine implements ChessEngine {
    private static final int INF = 1_000_000;
    private static final int MATE = 100_000;
    private static final int QUIESCENCE_DEPTH = 6;
    private static final TimeUp TIME_UP = new TimeUp();

    private static final class TimeUp extends RuntimeException {
        TimeUp() { super("time up", null, false, false); }
    }

    private static final int[][] PAWN = {
        {0, 0, 0, 0, 0, 0, 0, 0}, {50, 50, 50, 50, 50, 50, 50, 50}, {10, 10, 20, 30, 30, 20, 10, 10},
        {5, 5, 10, 25, 25, 10, 5, 5}, {0, 0, 0, 20, 20, 0, 0, 0}, {5, -5, -10, 0, 0, -10, -5, 5},
        {5, 10, 10, -20, -20, 10, 10, 5}, {0, 0, 0, 0, 0, 0, 0, 0}};
    private static final int[][] KNIGHT = {
        {-50, -40, -30, -30, -30, -30, -40, -50}, {-40, -20, 0, 0, 0, 0, -20, -40},
        {-30, 0, 10, 15, 15, 10, 0, -30}, {-30, 5, 15, 20, 20, 15, 5, -30},
        {-30, 0, 15, 20, 20, 15, 0, -30}, {-30, 5, 10, 15, 15, 10, 5, -30},
        {-40, -20, 0, 5, 5, 0, -20, -40}, {-50, -40, -30, -30, -30, -30, -40, -50}};
    private static final int[][] BISHOP = {
        {-20, -10, -10, -10, -10, -10, -10, -20}, {-10, 0, 0, 0, 0, 0, 0, -10},
        {-10, 0, 5, 10, 10, 5, 0, -10}, {-10, 5, 5, 10, 10, 5, 5, -10},
        {-10, 0, 10, 10, 10, 10, 0, -10}, {-10, 10, 10, 10, 10, 10, 10, -10},
        {-10, 5, 0, 0, 0, 0, 5, -10}, {-20, -10, -10, -10, -10, -10, -10, -20}};
    private static final int[][] ROOK = {
        {0, 0, 0, 0, 0, 0, 0, 0}, {5, 10, 10, 10, 10, 10, 10, 5}, {-5, 0, 0, 0, 0, 0, 0, -5},
        {-5, 0, 0, 0, 0, 0, 0, -5}, {-5, 0, 0, 0, 0, 0, 0, -5}, {-5, 0, 0, 0, 0, 0, 0, -5},
        {-5, 0, 0, 0, 0, 0, 0, -5}, {0, 0, 0, 5, 5, 0, 0, 0}};
    private static final int[][] QUEEN = {
        {-20, -10, -10, -5, -5, -10, -10, -20}, {-10, 0, 0, 0, 0, 0, 0, -10},
        {-10, 0, 5, 5, 5, 5, 0, -10}, {-5, 0, 5, 5, 5, 5, 0, -5}, {0, 0, 5, 5, 5, 5, 0, -5},
        {-10, 5, 5, 5, 5, 5, 0, -10}, {-10, 0, 5, 0, 0, 0, 0, -10}, {-20, -10, -10, -5, -5, -10, -10, -20}};
    private static final int[][] KING_MIDDLE = {
        {-30, -40, -40, -50, -50, -40, -40, -30}, {-30, -40, -40, -50, -50, -40, -40, -30},
        {-30, -40, -40, -50, -50, -40, -40, -30}, {-30, -40, -40, -50, -50, -40, -40, -30},
        {-20, -30, -30, -40, -40, -30, -30, -20}, {-10, -20, -20, -20, -20, -20, -20, -10},
        {20, 20, 0, 0, 0, 0, 20, 20}, {20, 30, 10, 0, 0, 10, 30, 20}};
    private static final int[][] KING_END = {
        {-50, -40, -30, -20, -20, -30, -40, -50}, {-30, -20, -10, 0, 0, -10, -20, -30},
        {-30, -10, 20, 30, 30, 20, -10, -30}, {-30, -10, 30, 40, 40, 30, -10, -30},
        {-30, -10, 30, 40, 40, 30, -10, -30}, {-30, -10, 20, 30, 30, 20, -10, -30},
        {-30, -30, 0, 0, 0, 0, -30, -30}, {-50, -30, -30, -30, -30, -30, -30, -50}};

    private static final Square[] SQUARES;
    private static final int[] FILE;
    private static final int[] RANK;

    static {
        List<Square> squares = new ArrayList<>();
        for (Square square : Square.values()) if (square != Square.NONE) squares.add(square);
        SQUARES = squares.toArray(new Square[0]);
        FILE = new int[SQUARES.length];
        RANK = new int[SQUARES.length];
        for (int i = 0; i < SQUARES.length; i++) {
            String name = SQUARES[i].name(); // "E4"
            FILE[i] = name.charAt(0) - 'A';
            RANK[i] = name.charAt(1) - '1';
        }
    }

    private final Random random = new Random();
    private long deadline;
    private boolean timed;
    private long nodes;

    @Override public String name() { return "eingebaute KI"; }
    @Override public void ensureStarted() {}
    @Override public void close() {}

    @Override public synchronized String bestMove(List<String> history, int level, int moveTimeMillis)
            throws IOException {
        Board board = new Board();
        for (String text : history) {
            Move move = find(board, text);
            if (move == null) throw new IOException("Unbekannter Zug in der Partie: " + text);
            board.doMove(move);
        }
        return choose(board, level, moveTimeMillis);
    }

    /** Same, but for a position given as FEN. */
    public synchronized String bestMoveFromFen(String fen, int level, int moveTimeMillis) throws IOException {
        Board board = new Board();
        board.loadFromFen(fen);
        return choose(board, level, moveTimeMillis);
    }

    /** The board is used up by the search; do not reuse it. */
    private String choose(Board board, int level, int moveTimeMillis) throws IOException {
        List<Move> legal = new ArrayList<>(board.legalMoves());
        if (legal.isEmpty()) throw new IOException("Keine legalen Züge.");
        if (legal.size() == 1) return ChessGame.uci(legal.get(0));

        int clamped = Math.clamp(level, 0, 20);
        int maxDepth = clamped <= 2 ? 1 : clamped <= 6 ? 2 : clamped <= 11 ? 3 : clamped <= 16 ? 4 : 5;
        int margin = clamped >= 18 ? 2 : Math.max(2, (int) (300 * Math.pow(0.78, clamped)));
        deadline = System.nanoTime() + Math.max(50, moveTimeMillis) * 1_000_000L;
        nodes = 0;

        List<Move> ordered = ordered(board, legal);
        Move chosen = ordered.get(0);
        for (int depth = 1; depth <= maxDepth; depth++) {
            timed = depth > 1; // depth 1 always completes, so there is always a sound move
            try {
                Root root = searchRoot(board, ordered, depth, margin);
                chosen = root.pick;
                ordered = root.ordered;
                if (Math.abs(root.best) > MATE - 100) break; // a forced mate is known
            } catch (TimeUp ex) {
                break;
            }
        }
        return ChessGame.uci(chosen);
    }

    private record Root(Move pick, List<Move> ordered, int best) {}

    private Root searchRoot(Board board, List<Move> moves, int depth, int margin) {
        int best = -INF;
        List<Move> candidates = new ArrayList<>();
        List<Integer> scores = new ArrayList<>();
        for (Move move : moves) {
            int alpha = best == -INF ? -INF : best - margin - 1;
            board.doMove(move);
            int score = -search(board, depth - 1, -INF, -alpha, 1);
            board.undoMove();
            if (score > alpha) { // inside the window, so the score is exact
                candidates.add(move);
                scores.add(score);
                if (score > best) best = score;
            }
        }
        List<Move> near = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) if (scores.get(i) >= best - margin) near.add(candidates.get(i));
        Move pick = near.get(random.nextInt(near.size()));

        // The best moves go first in the next, deeper round.
        Integer[] index = new Integer[candidates.size()];
        for (int i = 0; i < index.length; i++) index[i] = i;
        Arrays.sort(index, (a, b) -> Integer.compare(scores.get(b), scores.get(a)));
        List<Move> next = new ArrayList<>();
        for (Integer i : index) next.add(candidates.get(i));
        for (Move move : moves) if (!next.contains(move)) next.add(move);
        return new Root(pick, next, best);
    }

    private int search(Board board, int depth, int alpha, int beta, int ply) {
        tick();
        if (depth <= 0) return quiesce(board, alpha, beta, ply, QUIESCENCE_DEPTH);
        if (board.getHalfMoveCounter() >= 100) return 0;
        List<Move> moves = new ArrayList<>(board.legalMoves());
        if (moves.isEmpty()) return board.isKingAttacked() ? -MATE + ply : 0;
        int best = -INF;
        for (Move move : ordered(board, moves)) {
            board.doMove(move);
            int score = -search(board, depth - 1, -beta, -alpha, ply + 1);
            board.undoMove();
            if (score > best) best = score;
            if (best > alpha) alpha = best;
            if (alpha >= beta) break;
        }
        return best;
    }

    /** Only captures and promotions, so the score is not taken in the middle of an exchange. */
    private int quiesce(Board board, int alpha, int beta, int ply, int depthLeft) {
        tick();
        List<Move> moves = new ArrayList<>(board.legalMoves());
        boolean check = board.isKingAttacked();
        if (moves.isEmpty()) return check ? -MATE + ply : 0;
        int best = -INF;
        if (check) {
            if (depthLeft <= 0) return evaluate(board);
        } else {
            best = evaluate(board);
            if (best >= beta || depthLeft <= 0) return best;
            if (best > alpha) alpha = best;
            moves.removeIf(move -> board.getPiece(move.getTo()) == Piece.NONE
                && move.getPromotion() == Piece.NONE);
        }
        for (Move move : ordered(board, moves)) {
            board.doMove(move);
            int score = -quiesce(board, -beta, -alpha, ply + 1, depthLeft - 1);
            board.undoMove();
            if (score > best) best = score;
            if (best > alpha) alpha = best;
            if (alpha >= beta) break;
        }
        return best;
    }

    private void tick() {
        if ((++nodes & 1023) == 0 && timed && System.nanoTime() > deadline) throw TIME_UP;
    }

    /** Captures of valuable pieces by cheap ones first. */
    private List<Move> ordered(Board board, List<Move> moves) {
        List<Move> sorted = new ArrayList<>(moves);
        sorted.sort(Comparator.comparingInt((Move move) -> -orderScore(board, move)));
        return sorted;
    }

    private int orderScore(Board board, Move move) {
        int score = 0;
        Piece victim = board.getPiece(move.getTo());
        if (victim != Piece.NONE) {
            score += 10 * value(victim.getPieceType()) - value(board.getPiece(move.getFrom()).getPieceType()) / 10;
        }
        if (move.getPromotion() != Piece.NONE) score += 800;
        return score;
    }

    /** Score from the point of view of the side to move. */
    private int evaluate(Board board) {
        int score = 0;
        int whiteMaterial = 0, blackMaterial = 0;
        int whiteKing = -1, blackKing = -1;
        Piece[] pieces = new Piece[SQUARES.length];
        for (int i = 0; i < SQUARES.length; i++) {
            Piece piece = board.getPiece(SQUARES[i]);
            pieces[i] = piece;
            if (piece == Piece.NONE) continue;
            PieceType type = piece.getPieceType();
            boolean white = piece.getPieceSide() == Side.WHITE;
            if (type == PieceType.KING) {
                if (white) whiteKing = i; else blackKing = i;
            } else if (type != PieceType.PAWN) {
                if (white) whiteMaterial += value(type); else blackMaterial += value(type);
            }
        }
        boolean endgame = whiteMaterial + blackMaterial <= 2600;
        for (int i = 0; i < SQUARES.length; i++) {
            Piece piece = pieces[i];
            if (piece == Piece.NONE) continue;
            PieceType type = piece.getPieceType();
            boolean white = piece.getPieceSide() == Side.WHITE;
            int row = white ? 7 - RANK[i] : RANK[i];
            int points = value(type) + table(type, endgame)[row][FILE[i]];
            score += white ? points : -points;
        }
        if (endgame && whiteKing >= 0 && blackKing >= 0) {
            // With a clear material lead, drive the lone king to the edge and bring the own king closer.
            if (score > 300) score += mopUp(blackKing, whiteKing);
            else if (score < -300) score -= mopUp(whiteKing, blackKing);
        }
        return board.getSideToMove() == Side.WHITE ? score : -score;
    }

    private static int mopUp(int losingKing, int winningKing) {
        int centre = Math.max(3 - FILE[losingKing], FILE[losingKing] - 4)
            + Math.max(3 - RANK[losingKing], RANK[losingKing] - 4);
        int apart = Math.abs(FILE[losingKing] - FILE[winningKing]) + Math.abs(RANK[losingKing] - RANK[winningKing]);
        return 10 * centre + 4 * (14 - apart);
    }

    private static int[][] table(PieceType type, boolean endgame) {
        return switch (type) {
            case PAWN -> PAWN;
            case KNIGHT -> KNIGHT;
            case BISHOP -> BISHOP;
            case ROOK -> ROOK;
            case QUEEN -> QUEEN;
            default -> endgame ? KING_END : KING_MIDDLE;
        };
    }

    private static int value(PieceType type) {
        return switch (type) {
            case PAWN -> 100;
            case KNIGHT -> 320;
            case BISHOP -> 330;
            case ROOK -> 500;
            case QUEEN -> 900;
            default -> 0;
        };
    }

    private static Move find(Board board, String uci) {
        for (Move move : board.legalMoves()) if (ChessGame.uci(move).equalsIgnoreCase(uci)) return move;
        return null;
    }
}
