package dev.minechess.chess;

/** Two-sided chess clock. Times are passed in, so it can be tested without waiting. */
public final class ChessClock {
    private final long incrementMillis;
    private long whiteMillis;
    private long blackMillis;
    private boolean running;
    private boolean whiteToMove;
    private long since;

    public ChessClock(long whiteMillis, long blackMillis, long incrementMillis) {
        this.whiteMillis = whiteMillis;
        this.blackMillis = blackMillis;
        this.incrementMillis = incrementMillis;
    }

    public boolean isRunning() { return running; }

    public void start(boolean whiteToMove, long now) {
        this.whiteToMove = whiteToMove;
        this.since = now;
        this.running = true;
    }

    public void stop(long now) {
        if (!running) return;
        whiteMillis = remaining(true, now);
        blackMillis = remaining(false, now);
        running = false;
    }

    /** The side to move has moved: book the time, add the increment, switch sides. */
    public void press(long now) {
        if (!running) return;
        long left = remaining(whiteToMove, now) + incrementMillis;
        if (whiteToMove) whiteMillis = left; else blackMillis = left;
        whiteToMove = !whiteToMove;
        since = now;
    }

    public long remaining(boolean white, long now) {
        long stored = white ? whiteMillis : blackMillis;
        if (running && white == whiteToMove) stored -= now - since;
        return Math.max(0, stored);
    }

    public boolean flagged(long now) {
        return running && remaining(whiteToMove, now) == 0;
    }

    public static String format(long millis) {
        long seconds = (millis + 999) / 1000;
        return String.format("%02d:%02d", seconds / 60, seconds % 60);
    }
}
