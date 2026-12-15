package dev.minechess.engine;

import java.io.IOException;
import java.util.List;

/** A computer opponent. Calls block, so never use them on the server's main thread. */
public interface ChessEngine extends AutoCloseable {
    String name();

    /** Starts the engine if needed; fails with an IOException if it cannot run. */
    void ensureStarted() throws IOException;

    /**
     * @param moves all moves from the start position in UCI notation
     * @param level 0 (weak) to 20 (strong)
     * @return the chosen move in UCI notation
     */
    String bestMove(List<String> moves, int level, int moveTimeMillis) throws IOException;

    @Override void close();
}
