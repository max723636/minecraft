package dev.minechess.chess;

import static dev.minechess.chess.ChessGameTest.game;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class ChessGameNotationTest {
    @Test void notationOfCapturesPromotionAndCastling() {
        ChessGame game = game("h2h4", "g7g5", "h4g5", "h7h6", "g5h6", "g8f6", "h6h7", "h8g8", "h7g8q", "f6g8");
        assertEquals(List.of("h4", "g5", "hxg5", "h6", "gxh6", "Nf6", "h7", "Rg8", "hxg8=Q", "Nxg8"), game.sans());
        ChessGame castle = game("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "f8c5", "e1g1");
        assertEquals("O-O", castle.sans().get(6));
        assertTrue(castle.lastVisual().castle());
        assertEquals("h1", castle.lastVisual().rookFrom());
        assertEquals("f1", castle.lastVisual().rookTo());
    }

    @Test void checkAndMateMarkers() {
        ChessGame game = game("f2f3", "e7e5", "g2g4", "d8h4");
        assertEquals("Qh4#", game.sans().get(3));
        assertTrue(game.lastVisual().mate());
        assertTrue(game.lastVisual().check());
        ChessGame check = game("e2e4", "f7f6", "d1h5");
        assertEquals("Qh5+", check.sans().get(2));
        assertTrue(check.lastVisual().check());
        assertFalse(check.lastVisual().mate());
    }

    @Test void enPassantAndCapturedPieces() {
        ChessGame game = game("e2e4", "a7a6", "e4e5", "d7d5", "e5d6");
        assertEquals("exd6", game.sans().get(4));
        assertTrue(game.lastVisual().enPassant());
        assertEquals("d5", game.lastVisual().captureSquare());
        assertEquals(List.of("PAWN"), game.capturedByWhite());
        assertEquals(1, game.materialBalance());
    }

    @Test void twoRooksOnTheSameTargetAreToldApart() {
        ChessGame game = game("a2a4", "a7a5", "h2h4", "h7h5", "a1a3", "a8a6", "h1h3", "h8h6", "a3e3", "h6e6", "h3f3");
        assertEquals("Rae3", game.sans().get(8));
        assertEquals("Rhe6", game.sans().get(9));
        assertEquals("Rhf3", game.sans().get(10));
    }

    @Test void visualOfNormalMove() {
        ChessGame game = game("e2e4");
        MoveVisual visual = game.lastVisual();
        assertEquals("e2", visual.from());
        assertEquals("e4", visual.to());
        assertEquals("PAWN", visual.piece());
        assertTrue(visual.white());
        assertFalse(visual.capture());
        assertFalse(visual.castle());
        assertNull(visual.promotion());
    }

    @Test void promotionPendingIsClearedByTheMove() {
        ChessGame game = game("h2h4", "g7g5", "h4g5", "h7h6", "g5h6", "g8f6", "h6h7", "h8g8");
        game.setPromotion("h7", "g8");
        assertTrue(game.promotionPending());
        game.apply(game.findMove("h7g8q"));
        assertFalse(game.promotionPending());
        assertEquals("QUEEN", game.lastVisual().promotion());
        assertEquals("ROOK", game.lastVisual().captured());
    }

    @Test void kingSquareFollowsTheKing() {
        ChessGame game = game("e2e4", "e7e5", "e1e2");
        assertEquals("e2", game.kingSquare(true));
        assertEquals("e8", game.kingSquare(false));
    }
}
