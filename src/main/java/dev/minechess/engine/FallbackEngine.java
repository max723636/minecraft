package dev.minechess.engine;

import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

/** Uses the primary engine and switches to the fallback for good once the primary fails. */
public final class FallbackEngine implements ChessEngine {
    private final ChessEngine primary;
    private final ChessEngine fallback;
    private final Consumer<String> warn;
    private volatile boolean failed;

    public FallbackEngine(ChessEngine primary, ChessEngine fallback, Consumer<String> warn) {
        this.primary = primary;
        this.fallback = fallback;
        this.warn = warn;
    }

    private ChessEngine active() { return failed ? fallback : primary; }

    @Override public String name() { return active().name(); }

    @Override public void ensureStarted() throws IOException {
        if (failed) return;
        try {
            primary.ensureStarted();
        } catch (IOException ex) {
            fail(ex);
        }
    }

    @Override public String bestMove(List<String> moves, int level, int moveTimeMillis) throws IOException {
        if (!failed) {
            try {
                return primary.bestMove(moves, level, moveTimeMillis);
            } catch (IOException ex) {
                fail(ex);
            }
        }
        return fallback.bestMove(moves, level, moveTimeMillis);
    }

    private void fail(IOException ex) {
        failed = true;
        warn.accept(primary.name() + " ist nicht verfügbar (" + ex.getMessage() + "). Es spielt die "
            + fallback.name() + ".");
    }

    @Override public void close() {
        primary.close();
        fallback.close();
    }
}
