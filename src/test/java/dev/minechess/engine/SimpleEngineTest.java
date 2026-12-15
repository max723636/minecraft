package dev.minechess.engine;

import static org.junit.jupiter.api.Assertions.*;

import dev.minechess.chess.ChessGame;
import dev.minechess.render.BoardLayout;
import java.io.IOException;
import java.util.*;
import org.junit.jupiter.api.Test;

class SimpleEngineTest {
    private final SimpleEngine engine = new SimpleEngine();

    private static ChessGame replay(List<String> moves) {
        ChessGame game = new ChessGame("t", "world", new BoardLayout(0, 64, 0, 0, 1), List.of());
        game.seat(UUID.randomUUID(), true);
        game.seat(UUID.randomUUID(), false);
        for (String text : moves) game.apply(Objects.requireNonNull(game.findMove(text), text));
        return game;
    }

    @Test void takesMateInOne() throws IOException {
        assertEquals("d8h4", engine.bestMove(List.of("f2f3", "e7e5", "g2g4"), 20, 3000));
    }

    @Test void findsScholarsMate() throws IOException {
        List<String> moves = List.of("e2e4", "e7e5", "d1h5", "b8c6", "f1c4", "g8f6");
        assertEquals("h5f7", engine.bestMove(moves, 20, 3000));
    }

    @Test void takesAFreeQueen() throws IOException {
        // 1.e4 d5 2.Bb5+ c6?? is a blunder because of 3.Bxc6+ ... use a clear one instead:
        // 1.e4 e5 2.Nf3 Qh4?? 3.Nxh4 wins the queen outright.
        List<String> moves = List.of("e2e4", "e7e5", "g1f3", "d8h4");
        assertEquals("f3h4", engine.bestMove(moves, 20, 3000));
    }

    @Test void alwaysAnswersLegallyAtEveryLevel() throws IOException {
        for (int level = 0; level <= 20; level += 4) {
            List<String> moves = List.of("e2e4", "c7c5", "g1f3");
            long start = System.nanoTime();
            String reply = engine.bestMove(moves, level, 400);
            long millis = (System.nanoTime() - start) / 1_000_000;
            assertNotNull(replay(moves).findMove(reply), "Stufe " + level + " lieferte " + reply);
            assertTrue(millis < 3000, "Stufe " + level + " brauchte " + millis + " ms");
        }
    }

    @Test void playsAWholeGameAgainstItselfWithoutIllegalMoves() throws IOException {
        List<String> moves = new ArrayList<>();
        for (int ply = 0; ply < 60; ply++) {
            ChessGame game = replay(moves);
            if (game.result() != null) break;
            String reply = engine.bestMove(moves, 6, 80);
            assertNotNull(game.findMove(reply), "Zug " + ply + ": " + reply);
            moves.add(reply);
        }
        assertFalse(moves.isEmpty());
    }

    @Test void findsMateInOneWithQueenAndKing() throws IOException {
        // Black king h8, White king f6, White queen g1: Qg7 is mate.
        assertEquals("g1g7", engine.bestMoveFromFen("7k/8/5K2/8/8/8/8/6Q1 w - - 0 1", 20, 2000));
    }

    @Test void drivesALoneKingIntoMateWithoutStalemate() throws IOException {
        // White: king and queen against a king that moves at random. The engine must mate within 40 moves.
        com.github.bhlangonijr.chesslib.Board board = new com.github.bhlangonijr.chesslib.Board();
        board.loadFromFen("8/8/8/4k3/8/8/8/KQ6 w - - 0 1");
        Random random = new Random(42);
        for (int move = 0; move < 40; move++) {
            String reply = engine.bestMoveFromFen(board.getFen(), 20, 300);
            var chosen = board.legalMoves().stream().filter(m -> ChessGame.uci(m).equals(reply)).findFirst();
            assertTrue(chosen.isPresent(), "legal: " + reply);
            board.doMove(chosen.get());
            assertFalse(board.isStaleMate(), "Patt nach " + reply);
            if (board.isMated()) return;
            var answers = board.legalMoves();
            board.doMove(answers.get(random.nextInt(answers.size())));
        }
        fail("kein Matt innerhalb von 40 Zügen");
    }

    @Test void refusesAnImpossibleHistory() {
        assertThrows(IOException.class, () -> engine.bestMove(List.of("e2e5"), 5, 100));
    }

    @Test void finishedGamesHaveNoMove() {
        assertThrows(IOException.class,
            () -> engine.bestMove(List.of("f2f3", "e7e5", "g2g4", "d8h4"), 5, 100));
    }
}
