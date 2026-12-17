package dev.minechess.arena;

import static org.junit.jupiter.api.Assertions.*;

import dev.minechess.arena.ArenaGeometry.Box;
import dev.minechess.arena.ArenaGeometry.Fill;
import dev.minechess.arena.ArenaGeometry.Kind;
import dev.minechess.arena.ArenaGeometry.Spot;
import dev.minechess.render.BoardLayout;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ArenaGeometryTest {
    static final BoardLayout LAYOUT = new BoardLayout(103, 250, 200, 0, 1);
    static final Set<Kind> SOLID = EnumSet.of(Kind.FLOOR, Kind.FLOOR_TRIM, Kind.FRAME, Kind.FRAME_CORNER, Kind.PODIUM, Kind.LAMP);

    private static boolean filled(List<Fill> fills, int x, int y, int z, Set<Kind> kinds) {
        for (Fill fill : fills) if (kinds.contains(fill.kind()) && fill.box().contains(x, y, z)) return true;
        return false;
    }

    @Test void everythingLiesInsideTheBounds() {
        Box bounds = ArenaGeometry.bounds(LAYOUT);
        for (Fill fill : ArenaGeometry.build(LAYOUT)) {
            Box box = fill.box();
            assertTrue(bounds.contains(box.minX(), box.minY(), box.minZ()), fill.toString());
            assertTrue(bounds.contains(box.maxX(), box.maxY(), box.maxZ()), fill.toString());
        }
    }

    @Test void nothingIsBuiltAboveTheBoard() {
        for (Fill fill : ArenaGeometry.build(LAYOUT)) {
            Box box = fill.box();
            boolean overBoard = box.maxY() > LAYOUT.y() && box.maxX() >= LAYOUT.minX() && box.minX() <= LAYOUT.maxX()
                && box.maxZ() >= LAYOUT.minZ() && box.minZ() <= LAYOUT.maxZ();
            assertFalse(overBoard, "Über dem Brett darf nichts stehen: " + fill);
        }
    }

    @Test void thePanelSideStaysFree() {
        // The interface floats up to 3 blocks beside the board; podiums and pillars must not reach there.
        List<Fill> fills = ArenaGeometry.build(LAYOUT);
        for (int x = LAYOUT.minX() - 4; x < LAYOUT.minX(); x++) {
            for (int z = LAYOUT.minZ(); z <= LAYOUT.maxZ(); z++) {
                for (int y = LAYOUT.y() + 1; y <= LAYOUT.y() + 6; y++) {
                    assertFalse(filled(fills, x, y, z, EnumSet.allOf(Kind.class)), "belegt: " + x + " " + y + " " + z);
                }
            }
        }
    }

    @Test void peopleStandOnSolidGroundWithRoomAbove() {
        List<Fill> fills = ArenaGeometry.build(LAYOUT);
        for (Spot spot : List.of(ArenaGeometry.white(LAYOUT), ArenaGeometry.black(LAYOUT), ArenaGeometry.spectator(LAYOUT))) {
            int x = (int) Math.floor(spot.x()), y = (int) Math.floor(spot.y()), z = (int) Math.floor(spot.z());
            assertTrue(filled(fills, x, y - 1, z, SOLID), "kein Boden unter " + spot);
            assertFalse(filled(fills, x, y, z, EnumSet.allOf(Kind.class)), "Füße blockiert: " + spot);
            assertFalse(filled(fills, x, y + 1, z, EnumSet.allOf(Kind.class)), "Kopf blockiert: " + spot);
            assertTrue(ArenaGeometry.bounds(LAYOUT).contains(x, y, z));
        }
    }

    @Test void playersLookDownTheBoardFromBothEnds() {
        Spot white = ArenaGeometry.white(LAYOUT);
        Spot black = ArenaGeometry.black(LAYOUT);
        assertTrue(white.z() < LAYOUT.minZ());
        assertTrue(black.z() > LAYOUT.maxZ());
        assertEquals(0f, white.yaw());
        assertEquals(180f, black.yaw());
        assertEquals(white.x(), black.x());
        // Both stand higher than the board surface.
        assertTrue(white.y() > LAYOUT.y() + 1);
    }

    @Test void theFloorIsClosedAndTheRimHasBarriers() {
        List<Fill> fills = ArenaGeometry.build(LAYOUT);
        Box floor = ArenaGeometry.platform(LAYOUT);
        for (int x = floor.minX(); x <= floor.maxX(); x++) {
            for (int z = floor.minZ(); z <= floor.maxZ(); z++) {
                assertTrue(filled(fills, x, LAYOUT.y(), z, EnumSet.of(Kind.FLOOR, Kind.FLOOR_TRIM)), "Loch im Boden " + x + " " + z);
            }
        }
        assertTrue(filled(fills, floor.minX(), LAYOUT.y() + 4, floor.minZ() + 5, EnumSet.of(Kind.BARRIER)));
        assertTrue(filled(fills, floor.maxX(), LAYOUT.y() + 2, floor.maxZ() - 5, EnumSet.of(Kind.BARRIER)));
    }

    @Test void sizeStaysReasonable() {
        long blocks = 0;
        for (Fill fill : ArenaGeometry.build(LAYOUT)) blocks += fill.box().volume();
        assertTrue(blocks < 4000, "zu viele Blöcke: " + blocks);
    }

    @Test void onlyBoardsAlongPlusZAreSupported() {
        assertTrue(ArenaGeometry.supports(LAYOUT));
        assertFalse(ArenaGeometry.supports(new BoardLayout(0, 64, 0, 1, 0)));
        assertThrows(IllegalArgumentException.class, () -> ArenaGeometry.build(new BoardLayout(0, 64, 0, 1, 0)));
    }

    @Test void overlapDetectionKeepsPlatformsApart() {
        Box a = ArenaGeometry.bounds(LAYOUT);
        Box far = ArenaGeometry.bounds(new BoardLayout(143, 250, 200, 0, 1));
        Box near = ArenaGeometry.bounds(new BoardLayout(113, 250, 200, 0, 1));
        assertFalse(a.overlaps(far, 2));
        assertTrue(a.overlaps(near, 0));
    }
}
