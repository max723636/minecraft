package dev.minechess.chess;

/**
 * What a move looks like on the board, for the animations. Piece types are the Chesslib names
 * (PAWN, KNIGHT, ...). The fields for captures, castling and promotion are null if they do not apply.
 */
public record MoveVisual(String from, String to, String piece, boolean white,
                         String captureSquare, String captured,
                         String rookFrom, String rookTo,
                         String promotion, boolean check, boolean mate) {

    public boolean capture() { return captured != null; }
    public boolean castle() { return rookFrom != null; }
    public boolean enPassant() { return captured != null && !to.equals(captureSquare); }

    public MoveVisual withResult(boolean check, boolean mate) {
        return new MoveVisual(from, to, piece, white, captureSquare, captured, rookFrom, rookTo, promotion, check, mate);
    }
}
