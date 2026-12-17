package dev.minechess.arena;

import dev.minechess.render.BoardLayout;
import java.util.ArrayList;
import java.util.List;

/**
 * Shape of a sky platform around one board. Pure Java: the arena service turns the kinds into materials.
 *
 * <p>The board always plays along +z (White at the low end of z). The floor is level with the tiles, the
 * players stand on podiums at both ends so that they look down onto the board.
 */
public final class ArenaGeometry {
    public enum Kind { UNDER, FLOOR, FLOOR_TRIM, FRAME, FRAME_CORNER, LAMP, PODIUM, PILLAR_BASE, PILLAR, RAIL, BARRIER }

    /** An inclusive block box. */
    public record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        public boolean contains(int x, int y, int z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }

        public boolean overlaps(Box other, int margin) {
            return minX - margin <= other.maxX && maxX + margin >= other.minX
                && minY - margin <= other.maxY && maxY + margin >= other.minY
                && minZ - margin <= other.maxZ && maxZ + margin >= other.minZ;
        }

        public long volume() {
            return (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        }
    }

    public record Fill(Box box, Kind kind) {}

    /** Where somebody stands: feet position and view direction. */
    public record Spot(double x, double y, double z, float yaw, float pitch) {}

    public static final int SIDE_MARGIN = 7;
    public static final int END_MARGIN = 8;
    public static final int UNDER_LAYERS = 5;
    public static final int ABOVE = 6;

    private ArenaGeometry() {}

    public static boolean supports(BoardLayout layout) {
        return layout.forwardX() == 0 && layout.forwardZ() == 1;
    }

    public static Box platform(BoardLayout layout) {
        return new Box(layout.minX() - SIDE_MARGIN, layout.y(), layout.minZ() - END_MARGIN,
            layout.maxX() + SIDE_MARGIN, layout.y(), layout.maxZ() + END_MARGIN);
    }

    /** Everything the arena may touch, including the space above and the hanging underside. */
    public static Box bounds(BoardLayout layout) {
        Box floor = platform(layout);
        return new Box(floor.minX(), layout.y() - UNDER_LAYERS, floor.minZ(), floor.maxX(), layout.y() + ABOVE, floor.maxZ());
    }

    public static Spot white(BoardLayout layout) {
        return new Spot(layout.minX() + 4.0, layout.y() + 3, layout.minZ() - 4.0, 0f, 32f);
    }

    public static Spot black(BoardLayout layout) {
        return new Spot(layout.minX() + 4.0, layout.y() + 3, layout.maxZ() + 5.0, 180f, 32f);
    }

    public static Spot spectator(BoardLayout layout) {
        return new Spot(layout.maxX() + 4.5, layout.y() + 1, layout.minZ() + 4.0, 90f, 28f);
    }

    /** All blocks of the platform in the order they have to be placed. */
    public static List<Fill> build(BoardLayout layout) {
        if (!supports(layout)) throw new IllegalArgumentException("Arena-Bretter spielen immer entlang +z");
        List<Fill> fills = new ArrayList<>();
        Box floor = platform(layout);
        int y = layout.y();
        int minX = layout.minX(), maxX = layout.maxX(), minZ = layout.minZ(), maxZ = layout.maxZ();

        // A hanging, stepped underside.
        for (int layer = 1; layer <= UNDER_LAYERS; layer++) {
            int inset = 2 * layer - 1;
            fills.add(new Fill(new Box(floor.minX() + inset, y - layer, floor.minZ() + inset,
                floor.maxX() - inset, y - layer, floor.maxZ() - inset), Kind.UNDER));
        }
        fills.add(new Fill(floor, Kind.FLOOR));
        ring(fills, floor.minX(), floor.minZ(), floor.maxX(), floor.maxZ(), y, y, Kind.FLOOR_TRIM);

        // Frame around the board, with corner pieces.
        ring(fills, minX - 1, minZ - 1, maxX + 1, maxZ + 1, y, y, Kind.FRAME);
        for (int x : new int[] {minX - 1, maxX + 1}) {
            for (int z : new int[] {minZ - 1, maxZ + 1}) {
                fills.add(new Fill(new Box(x, y, z, x, y, z), Kind.FRAME_CORNER));
            }
        }

        // Light in the floor.
        for (int x : new int[] {minX - 4, maxX + 4}) {
            for (int z : new int[] {minZ - 2, minZ + 3, maxZ - 3, maxZ + 2}) lamp(fills, x, y, z);
        }
        for (int x : new int[] {minX + 1, maxX - 1}) {
            for (int z : new int[] {minZ - 7, maxZ + 7}) lamp(fills, x, y, z);
        }

        // Podiums: one step, then a two blocks high deck.
        int podiumFrom = minX + 2, podiumTo = minX + 5;
        fills.add(new Fill(new Box(podiumFrom, y + 1, minZ - 3, podiumTo, y + 1, minZ - 3), Kind.PODIUM));
        fills.add(new Fill(new Box(podiumFrom, y + 1, minZ - 5, podiumTo, y + 2, minZ - 4), Kind.PODIUM));
        fills.add(new Fill(new Box(podiumFrom, y + 1, maxZ + 3, podiumTo, y + 1, maxZ + 3), Kind.PODIUM));
        fills.add(new Fill(new Box(podiumFrom, y + 1, maxZ + 4, podiumTo, y + 2, maxZ + 5), Kind.PODIUM));

        // Corner pillars with a light on top.
        for (int x : new int[] {floor.minX() + 2, floor.maxX() - 2}) {
            for (int z : new int[] {floor.minZ() + 2, floor.maxZ() - 2}) {
                fills.add(new Fill(new Box(x, y + 1, z, x, y + 1, z), Kind.PILLAR_BASE));
                fills.add(new Fill(new Box(x, y + 2, z, x, y + 5, z), Kind.PILLAR));
                fills.add(new Fill(new Box(x, y + 6, z, x, y + 6, z), Kind.LAMP));
            }
        }

        // A low wall around the edge, closed by invisible barriers so nobody jumps off.
        ring(fills, floor.minX(), floor.minZ(), floor.maxX(), floor.maxZ(), y + 1, y + 1, Kind.RAIL);
        ring(fills, floor.minX(), floor.minZ(), floor.maxX(), floor.maxZ(), y + 2, y + 4, Kind.BARRIER);
        return fills;
    }

    private static void lamp(List<Fill> fills, int x, int y, int z) {
        fills.add(new Fill(new Box(x, y, z, x, y, z), Kind.LAMP));
    }

    /** The four sides of a rectangle, without overlaps. */
    private static void ring(List<Fill> fills, int x1, int z1, int x2, int z2, int y1, int y2, Kind kind) {
        fills.add(new Fill(new Box(x1, y1, z1, x2, y2, z1), kind));
        fills.add(new Fill(new Box(x1, y1, z2, x2, y2, z2), kind));
        fills.add(new Fill(new Box(x1, y1, z1 + 1, x1, y2, z2 - 1), kind));
        fills.add(new Fill(new Box(x2, y1, z1 + 1, x2, y2, z2 - 1), kind));
    }
}
