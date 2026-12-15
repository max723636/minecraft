package dev.minechess.chess;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ChessClockTest {
    @Test void runsAddsIncrementAndFlags() {
        ChessClock clock = new ChessClock(60_000, 60_000, 5_000);
        clock.start(true, 0);
        assertTrue(clock.isRunning());
        assertEquals(50_000, clock.remaining(true, 10_000));
        assertEquals(60_000, clock.remaining(false, 10_000));
        clock.press(10_000);
        assertEquals(55_000, clock.remaining(true, 12_000));
        assertEquals(56_000, clock.remaining(false, 14_000));
        clock.press(14_000);
        assertFalse(clock.flagged(20_000));
        assertTrue(clock.flagged(14_000 + 70_000));
    }

    @Test void pausingFreezesBothSides() {
        ChessClock clock = new ChessClock(60_000, 60_000, 0);
        clock.start(false, 0);
        clock.stop(10_000);
        assertFalse(clock.isRunning());
        assertEquals(50_000, clock.remaining(false, 500_000));
        assertFalse(clock.flagged(500_000));
        clock.start(false, 500_000);
        assertEquals(40_000, clock.remaining(false, 510_000));
    }

    @Test void formatsRoundingUp() {
        assertEquals("00:00", ChessClock.format(0));
        assertEquals("00:01", ChessClock.format(1));
        assertEquals("01:01", ChessClock.format(61_000));
        assertEquals("10:00", ChessClock.format(600_000));
    }
}
