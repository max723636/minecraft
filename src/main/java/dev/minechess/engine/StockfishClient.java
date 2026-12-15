package dev.minechess.engine;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** UCI process wrapper. All calls block: never use them on the server's main thread. */
public final class StockfishClient implements ChessEngine {
    private static final String END = "<end of engine output>";
    private static final long HANDSHAKE_MILLIS = 5_000;

    private final String path;
    private volatile Process process;
    private volatile boolean closed;
    private BufferedWriter writer;
    private BlockingQueue<String> lines;

    public StockfishClient(String path) { this.path = path; }

    @Override public String name() { return "Stockfish"; }

    @Override public synchronized void ensureStarted() throws IOException {
        if (closed) throw new IOException("Engine wurde beendet.");
        if (process != null && process.isAlive()) return;
        Process started = new ProcessBuilder(path).redirectErrorStream(true).start();
        process = started;
        writer = new BufferedWriter(new OutputStreamWriter(started.getOutputStream(), StandardCharsets.UTF_8));
        BlockingQueue<String> queue = new LinkedBlockingQueue<>();
        lines = queue;
        Thread reader = new Thread(() -> drain(started, queue), "MineChess-Stockfish-output");
        reader.setDaemon(true);
        reader.start();
        try {
            send("uci");
            await("uciok", HANDSHAKE_MILLIS);
            send("isready");
            await("readyok", HANDSHAKE_MILLIS);
        } catch (IOException ex) {
            kill();
            throw ex;
        }
    }

    /**
     * @param moves all moves from the start position in UCI notation
     * @return the engine's move in UCI notation
     */
    @Override public synchronized String bestMove(List<String> moves, int skill, int moveTimeMillis) throws IOException {
        ensureStarted();
        try {
            send("setoption name Skill Level value " + skill);
            send("isready");
            await("readyok", HANDSHAKE_MILLIS);
            send(moves.isEmpty() ? "position startpos" : "position startpos moves " + String.join(" ", moves));
            send("go movetime " + moveTimeMillis);
            String[] answer = await("bestmove", moveTimeMillis + HANDSHAKE_MILLIS).split("\\s+");
            if (answer.length < 2 || answer[1].equals("(none)")) throw new IOException("Engine hat keinen Zug.");
            return answer[1];
        } catch (IOException ex) {
            kill(); // the next call starts a fresh process
            throw ex;
        }
    }

    private static void drain(Process source, BlockingQueue<String> queue) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(source.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) queue.add(line);
        } catch (IOException ignored) {
            // The process was killed.
        } finally {
            queue.add(END);
        }
    }

    private void send(String command) throws IOException {
        writer.write(command);
        writer.newLine();
        writer.flush();
    }

    private String await(String keyword, long timeoutMillis) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        try {
            while (true) {
                String line = lines.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
                if (line == null) throw new IOException("Zeitüberschreitung beim Warten auf " + keyword);
                if (line.equals(END)) throw new IOException("Engine-Prozess wurde beendet.");
                if (line.equals(keyword) || line.startsWith(keyword + " ")) return line;
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Unterbrochen.", ex);
        }
    }

    private void kill() {
        Process current = process;
        if (current != null) current.destroyForcibly();
        process = null;
    }

    /** Not synchronized on purpose: it must be able to interrupt a running search. */
    @Override public void close() {
        closed = true;
        Process current = process;
        if (current != null) current.destroyForcibly();
    }
}
