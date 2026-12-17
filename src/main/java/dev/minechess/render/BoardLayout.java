package dev.minechess.render;

/**
 * Maps chess squares to block coordinates. (x, y, z) is the tile of a1 and
 * forward is the direction White plays in. Pure Java, testable without a server.
 */
public record BoardLayout(int x, int y, int z, int forwardX, int forwardZ) {
    public int rightX() { return -forwardZ; }
    public int rightZ() { return forwardX; }
    public int blockX(int file, int rank) { return x + rightX() * file + forwardX * rank; }
    public int blockZ(int file, int rank) { return z + rightZ() * file + forwardZ * rank; }
    public int minX() { return Math.min(blockX(0, 0), blockX(7, 7)); }
    public int maxX() { return Math.max(blockX(0, 0), blockX(7, 7)); }
    public int minZ() { return Math.min(blockZ(0, 0), blockZ(7, 7)); }
    public int maxZ() { return Math.max(blockZ(0, 0), blockZ(7, 7)); }

    /**
     * Continuous board coordinates: u runs across the files (file f has its centre at u = f + 0.5), v runs
     * along the ranks. The board occupies 0..8 in both directions.
     */
    public double worldX(double u, double v) { return x + 0.5 + rightX() * (u - 0.5) + forwardX * (v - 0.5); }
    public double worldZ(double u, double v) { return z + 0.5 + rightZ() * (u - 0.5) + forwardZ * (v - 0.5); }

    public static String square(int file, int rank) {
        return "" + (char) ('a' + file) + (rank + 1);
    }

    /** Square under the given block column, or null if the column is off the board. */
    public String squareAt(int blockX, int blockZ) {
        int dx = blockX - x, dz = blockZ - z;
        int file = dx * rightX() + dz * rightZ();
        int rank = dx * forwardX + dz * forwardZ;
        return file < 0 || file > 7 || rank < 0 || rank > 7 ? null : square(file, rank);
    }

    public boolean overlaps(BoardLayout other) {
        return Math.abs(y - other.y) <= 3
            && minX() <= other.maxX() && maxX() >= other.minX()
            && minZ() <= other.maxZ() && maxZ() >= other.minZ();
    }

    /** A board two blocks in front of a player, with the player's own side nearest. */
    public static BoardLayout inFrontOf(int px, int py, int pz, float yaw, boolean playerIsWhite) {
        int quarter = Math.floorMod(Math.round(yaw / 90f), 4);
        int fx = quarter == 1 ? -1 : quarter == 3 ? 1 : 0;
        int fz = quarter == 0 ? 1 : quarter == 2 ? -1 : 0;
        int rx = -fz, rz = fx;
        if (playerIsWhite) {
            return new BoardLayout(px + 2 * fx - 3 * rx, py - 1, pz + 2 * fz - 3 * rz, fx, fz);
        }
        // Black sits near, so a1 is in the far right corner and White plays towards the player.
        return new BoardLayout(px + 9 * fx + 4 * rx, py - 1, pz + 9 * fz + 4 * rz, -fx, -fz);
    }
}
