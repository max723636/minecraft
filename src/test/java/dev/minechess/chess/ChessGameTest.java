package dev.minechess.chess;

import static org.junit.jupiter.api.Assertions.*;

import com.github.bhlangonijr.chesslib.move.Move;
import dev.minechess.render.BoardLayout;
import java.util.*;
import org.junit.jupiter.api.Test;

class ChessGameTest {
    static final UUID WHITE = UUID.randomUUID();
    static final UUID BLACK = UUID.randomUUID();

    static ChessGame game(String... moves) {
        ChessGame game = new ChessGame("t", "world", new BoardLayout(0, 64, 0, 0, 1), List.of());
        game.seat(WHITE, true);
        game.seat(BLACK, false);
        game.setStatus(ChessGame.Status.ACTIVE);
        for (String text : moves) {
            Move move = game.findMove(text);
            assertNotNull(move, "Zug sollte legal sein: " + text);
            game.apply(move);
        }
        return game;
    }

    @Test void startPositionHasNoResultAndPawnTargets() {
        ChessGame game = game();
        assertNull(game.result());
        assertTrue(game.whiteToMove());
        assertEquals(WHITE, game.playerToMove());
        game.select("e2");
        assertEquals(Set.of("e3", "e4"), game.targets());
    }

    @Test void illegalMovesAreRejected() {
        ChessGame game = game();
        assertNull(game.findMove("e2e5"));
        assertNull(game.findMove("e7e5"));
        assertNull(game.findMove("a1a3"));
    }

    @Test void foolsMateIsDetected() {
        ChessGame game = game("f2f3", "e7e5", "g2g4", "d8h4");
        ChessGame.Outcome outcome = game.result();
        assertNotNull(outcome);
        assertEquals(BLACK, outcome.winner());
        assertTrue(outcome.text().contains("Schachmatt"), outcome.text());
        assertTrue(game.inCheck());
    }

    @Test void stalemateIsADraw() {
        ChessGame game = game("e2e3", "a7a5", "d1h5", "a8a6", "h5a5", "h7h5", "h2h4", "a6h6", "a5c7", "f7f6",
            "c7d7", "e8f7", "d7b7", "d8d3", "b7b8", "d3h7", "b8c8", "f7g6", "c8e6");
        ChessGame.Outcome outcome = game.result();
        assertNotNull(outcome);
        assertNull(outcome.winner());
        assertTrue(outcome.text().contains("Patt"), outcome.text());
    }

    @Test void threefoldRepetitionIsADraw() {
        ChessGame game = game("g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1");
        assertNull(game.result(), "zweimal ist noch kein Remis");
        game.apply(game.findMove("f6g8"));
        ChessGame.Outcome outcome = game.result();
        assertNotNull(outcome);
        assertNull(outcome.winner());
        assertTrue(outcome.text().contains("Stellungswiederholung"), outcome.text());
    }

    @Test void promotionNeedsAChoice() {
        ChessGame game = game("h2h4", "g7g5", "h4g5", "h7h6", "g5h6", "g8f6", "h6h7", "h8g8");
        assertTrue(game.needsPromotion("h7", "g8"));
        assertFalse(game.needsPromotion("a2", "a3"));
        assertNull(game.findMove("h7g8"), "ohne Figurenwahl ist der Zug unvollständig");
        Move queen = game.findMove("h7g8q");
        assertNotNull(queen);
        assertEquals("h7g8q", ChessGame.uci(queen));
        game.apply(queen);
        assertEquals("QUEEN", game.pieceAt("g8").getPieceType().name());
    }

    @Test void castlingAndEnPassantAreLegal() {
        ChessGame castle = game("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6");
        assertNotNull(castle.findMove("e1g1"));
        ChessGame passant = game("e2e4", "a7a6", "e4e5", "d7d5");
        assertNotNull(passant.findMove("e5d6"));
    }

    @Test void timeoutGivesTheWinToTheOtherSide() {
        ChessGame game = game();
        ChessGame.Outcome outcome = game.timeout();
        assertEquals(BLACK, outcome.winner());
        assertTrue(outcome.text().contains("Zeit"), outcome.text());
    }

    @Test void drawOfferIsDeclinedByMoving() {
        ChessGame game = game("e2e4");
        game.offerDraw(WHITE);
        game.apply(game.findMove("e7e5"));
        assertNull(game.drawOffer(), "ein Zug des Gegners lehnt das Angebot ab");
        game.offerDraw(BLACK);
        game.apply(game.findMove("g1f3"));
        assertNull(game.drawOffer());
    }

    @Test void savedGameComesBackExactly() {
        ChessGame game = game("e2e4", "e7e5", "g1f3", "b8c6", "f1b5");
        game.setClock(new ChessClock(90_000, 80_000, 5_000));
        game.setBotLevel(7);
        Map<String, Object> record = game.toRecord(0);
        ChessGame copy = ChessGame.fromRecord("t", record, 5_000);
        assertEquals(game.moves(), copy.moves());
        assertEquals(game.ply(), copy.ply());
        assertEquals(game.whiteToMove(), copy.whiteToMove());
        assertEquals(WHITE, copy.white());
        assertEquals(BLACK, copy.black());
        assertEquals(7, copy.botLevel());
        assertEquals(ChessGame.Status.ACTIVE, copy.status());
        assertEquals(90_000, copy.clock().remaining(true, 0));
        assertEquals(80_000, copy.clock().remaining(false, 0));
    }

    @Test void repetitionHistorySurvivesASave() {
        ChessGame game = game("g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1");
        ChessGame copy = ChessGame.fromRecord("t", game.toRecord(0), 0);
        copy.apply(copy.findMove("f6g8"));
        assertNotNull(copy.result());
    }

    @Test void botSlotIsNotAParticipantOfOthers() {
        ChessGame game = new ChessGame("t", "world", new BoardLayout(0, 64, 0, 0, 1), List.of());
        game.seat(WHITE, true);
        game.seat(ChessGame.BOT, false);
        assertTrue(game.isParticipant(WHITE));
        assertFalse(game.isParticipant(UUID.randomUUID()));
        assertEquals(ChessGame.BOT, game.opponent(WHITE));
    }
}
