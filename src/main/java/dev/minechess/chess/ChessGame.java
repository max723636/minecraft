package dev.minechess.chess;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.PieceType;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;
import dev.minechess.render.BoardLayout;
import java.util.*;

/** State of one game. Knows the rules (through Chesslib), but nothing about the server. */
public final class ChessGame {
    /** Stands in for the computer opponent in the player slots. */
    public static final UUID BOT = new UUID(0L, 0L);

    public enum Status { WAITING, ACTIVE, FINISHED }

    /** winner is null for draws and aborted games. */
    public record Outcome(UUID winner, String text) {}

    private final String id;
    private final String world;
    private final BoardLayout layout;
    private final List<String> terrain;
    private final Board board = new Board();
    private final List<String> moves = new ArrayList<>();
    private final Map<String, Integer> seen = new HashMap<>();
    private UUID white;
    private UUID black;
    private Status status = Status.WAITING;
    private ChessClock clock;
    private int botLevel = -1;
    private String selected;
    private UUID drawOffer;
    private long removeAt;

    public ChessGame(String id, String world, BoardLayout layout, List<String> terrain) {
        this.id = id;
        this.world = world;
        this.layout = layout;
        this.terrain = List.copyOf(terrain);
        seen.put(positionKey(), 1);
    }

    public String id() { return id; }
    public String world() { return world; }
    public BoardLayout layout() { return layout; }
    /** Block data that was under the board, a1, b1, ... h8. */
    public List<String> terrain() { return terrain; }
    public UUID white() { return white; }
    public UUID black() { return black; }
    public Status status() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public ChessClock clock() { return clock; }
    public void setClock(ChessClock clock) { this.clock = clock; }
    public int botLevel() { return botLevel; }
    public boolean againstBot() { return botLevel >= 0; }
    public void setBotLevel(int level) { botLevel = level; }
    public String selected() { return selected; }
    public void select(String square) { selected = square; }
    public UUID drawOffer() { return drawOffer; }
    public void offerDraw(UUID player) { drawOffer = player; }
    public long removeAt() { return removeAt; }
    public void setRemoveAt(long time) { removeAt = time; }
    public List<String> moves() { return List.copyOf(moves); }
    public int ply() { return moves.size(); }

    public void seat(UUID player, boolean asWhite) {
        if (asWhite) white = player; else black = player;
    }

    public boolean isParticipant(UUID player) { return player.equals(white) || player.equals(black); }
    public UUID opponent(UUID player) { return player.equals(white) ? black : white; }
    public boolean whiteToMove() { return board.getSideToMove() == Side.WHITE; }
    public UUID playerToMove() { return whiteToMove() ? white : black; }
    public boolean inCheck() { return board.isKingAttacked(); }

    public Piece pieceAt(String square) {
        return board.getPiece(Square.valueOf(square.toUpperCase(Locale.ROOT)));
    }

    public boolean isOwnPiece(String square, UUID player) {
        Piece piece = pieceAt(square);
        if (piece == Piece.NONE) return false;
        return player.equals(piece.getPieceSide() == Side.WHITE ? white : black);
    }

    /** Squares the selected piece may move to. */
    public Set<String> targets() {
        if (selected == null) return Set.of();
        Set<String> targets = new HashSet<>();
        for (Move move : board.legalMoves()) {
            if (name(move.getFrom()).equals(selected)) targets.add(name(move.getTo()));
        }
        return targets;
    }

    public boolean needsPromotion(String from, String to) {
        for (Move move : board.legalMoves()) {
            if (name(move.getFrom()).equals(from) && name(move.getTo()).equals(to)) {
                return move.getPromotion() != Piece.NONE;
            }
        }
        return false;
    }

    /** The legal move written in UCI form (e2e4, e7e8q), or null. */
    public Move findMove(String uci) {
        for (Move move : board.legalMoves()) {
            if (uci(move).equalsIgnoreCase(uci)) return move;
        }
        return null;
    }

    public void apply(Move move) {
        UUID mover = playerToMove();
        String text = uci(move);
        board.doMove(move);
        moves.add(text);
        seen.merge(positionKey(), 1, Integer::sum);
        selected = null;
        // Moving without accepting declines the opponent's offer.
        if (drawOffer != null && !drawOffer.equals(mover)) drawOffer = null;
    }

    /** The result if the position on the board ends the game, otherwise null. */
    public Outcome result() {
        if (board.isMated()) {
            boolean whiteWins = !whiteToMove();
            return new Outcome(whiteWins ? white : black,
                "Schachmatt – " + (whiteWins ? "Weiß" : "Schwarz") + " gewinnt.");
        }
        if (board.isStaleMate()) return new Outcome(null, "Patt – Remis.");
        if (board.isInsufficientMaterial()) return new Outcome(null, "Remis – zu wenig Material.");
        if (board.getHalfMoveCounter() >= 100) return new Outcome(null, "Remis – 50-Züge-Regel.");
        if (seen.getOrDefault(positionKey(), 0) >= 3) {
            return new Outcome(null, "Remis – dreifache Stellungswiederholung.");
        }
        return null;
    }

    /** The side to move ran out of time. A lone king cannot win on time. */
    public Outcome timeout() {
        boolean winnerIsWhite = !whiteToMove();
        Side winnerSide = winnerIsWhite ? Side.WHITE : Side.BLACK;
        for (int rank = 0; rank < 8; rank++) {
            for (int file = 0; file < 8; file++) {
                Piece piece = pieceAt(BoardLayout.square(file, rank));
                if (piece != Piece.NONE && piece.getPieceSide() == winnerSide
                        && piece.getPieceType() != PieceType.KING) {
                    return new Outcome(winnerIsWhite ? white : black,
                        "Zeit abgelaufen – " + (winnerIsWhite ? "Weiß" : "Schwarz") + " gewinnt.");
                }
            }
        }
        return new Outcome(null, "Zeit abgelaufen – Remis, der Gegner kann nicht mattsetzen.");
    }

    /**
     * Two positions count as the same if the pieces, the side to move and the legal moves match.
     * The legal moves cover castling rights and en passant exactly as the FIDE rules ask.
     */
    private String positionKey() {
        StringBuilder key = new StringBuilder(whiteToMove() ? "w" : "b");
        for (int rank = 0; rank < 8; rank++) {
            for (int file = 0; file < 8; file++) {
                key.append(pieceAt(BoardLayout.square(file, rank)).ordinal()).append(',');
            }
        }
        List<String> legal = new ArrayList<>();
        for (Move move : board.legalMoves()) legal.add(uci(move));
        Collections.sort(legal);
        return key.append(String.join(" ", legal)).toString();
    }

    public static String uci(Move move) {
        String text = name(move.getFrom()) + name(move.getTo());
        if (move.getPromotion() == Piece.NONE) return text;
        PieceType type = move.getPromotion().getPieceType();
        return text + (type == PieceType.KNIGHT ? "n" : type.name().substring(0, 1).toLowerCase(Locale.ROOT));
    }

    private static String name(Square square) {
        return square.name().toLowerCase(Locale.ROOT);
    }

    /** Flat representation for games.yml. */
    public Map<String, Object> toRecord(long now) {
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("world", world);
        record.put("x", layout.x());
        record.put("y", layout.y());
        record.put("z", layout.z());
        record.put("forward-x", layout.forwardX());
        record.put("forward-z", layout.forwardZ());
        record.put("white", white == null ? "" : white.toString());
        record.put("black", black == null ? "" : black.toString());
        record.put("status", status.name());
        record.put("bot-level", botLevel);
        record.put("moves", new ArrayList<>(moves));
        record.put("terrain", new ArrayList<>(terrain));
        if (clock != null) {
            record.put("clock-white", clock.remaining(true, now));
            record.put("clock-black", clock.remaining(false, now));
        }
        return record;
    }

    /** Rebuilds a game by replaying its moves, which also restores the repetition history. */
    public static ChessGame fromRecord(String id, Map<String, Object> record, long incrementMillis) {
        BoardLayout layout = new BoardLayout(number(record, "x"), number(record, "y"), number(record, "z"),
            number(record, "forward-x"), number(record, "forward-z"));
        ChessGame game = new ChessGame(id, (String) record.get("world"), layout, strings(record.get("terrain")));
        game.white = uuid((String) record.get("white"));
        game.black = uuid((String) record.get("black"));
        game.status = Status.valueOf((String) record.get("status"));
        game.botLevel = number(record, "bot-level");
        for (String text : strings(record.get("moves"))) {
            Move move = game.findMove(text);
            if (move == null) throw new IllegalStateException("Illegaler Zug im Speicherstand: " + text);
            game.apply(move);
        }
        if (record.get("clock-white") != null) {
            game.clock = new ChessClock(((Number) record.get("clock-white")).longValue(),
                ((Number) record.get("clock-black")).longValue(), incrementMillis);
        }
        return game;
    }

    private static int number(Map<String, Object> record, String key) {
        return ((Number) record.get(key)).intValue();
    }

    private static UUID uuid(String text) {
        return text == null || text.isEmpty() ? null : UUID.fromString(text);
    }

    private static List<String> strings(Object value) {
        List<String> result = new ArrayList<>();
        if (value instanceof List<?> list) for (Object entry : list) result.add(String.valueOf(entry));
        return result;
    }
}
