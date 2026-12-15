package dev.minechess.render;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BoardLayoutTest {
    @Test void everyFacingGivesSixtyFourDistinctSquaresThatRoundTrip() {
        for (float yaw : new float[] {0, 90, 180, 270, -90, 45.1f, 134.9f, 359f}) {
            for (boolean white : new boolean[] {true, false}) {
                BoardLayout layout = BoardLayout.inFrontOf(100, 64, 200, yaw, white);
                Set<String> blocks = new HashSet<>();
                for (int file = 0; file < 8; file++) {
                    for (int rank = 0; rank < 8; rank++) {
                        int x = layout.blockX(file, rank), z = layout.blockZ(file, rank);
                        assertTrue(blocks.add(x + "," + z));
                        assertEquals(BoardLayout.square(file, rank), layout.squareAt(x, z));
                    }
                }
                assertEquals(64, blocks.size());
                assertNull(layout.squareAt(layout.minX() - 1, layout.minZ()));
                assertEquals(7, layout.maxX() - layout.minX());
                assertEquals(7, layout.maxZ() - layout.minZ());
            }
        }
    }

    @Test void theOwnSideIsNearestAndTwoBlocksAhead() {
        BoardLayout white = BoardLayout.inFrontOf(0, 64, 0, 0f, true); // facing south (+z)
        assertEquals(2, white.blockZ(0, 0));
        assertEquals(2, white.blockZ(7, 0));
        BoardLayout black = BoardLayout.inFrontOf(0, 64, 0, 0f, false);
        assertEquals(2, black.blockZ(0, 7));
        assertEquals(2, black.blockZ(7, 7));
    }

    @Test void overlapNeedsSharedColumnsAndNearbyHeight() {
        BoardLayout a = new BoardLayout(0, 64, 0, 0, 1);
        assertTrue(a.overlaps(new BoardLayout(7, 64, 7, 0, 1)));
        assertFalse(a.overlaps(new BoardLayout(8, 64, 0, 0, 1)));
        assertFalse(a.overlaps(new BoardLayout(0, 70, 0, 0, 1)));
    }
}
