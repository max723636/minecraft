package dev.minechess.render;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/** Runs actions at given ticks, one tick at a time, and a final action when everything has run. */
final class Timeline {
    private record Step(int tick, Runnable action) {}

    private final Plugin plugin;
    private final List<Step> steps = new ArrayList<>();
    private BukkitTask task;
    private Runnable whenDone;
    private int tick;
    private boolean finished;

    Timeline(Plugin plugin) { this.plugin = plugin; }

    Timeline at(int tick, Runnable action) {
        steps.add(new Step(Math.max(0, tick), action));
        return this;
    }

    void start(Runnable whenDone) {
        this.whenDone = whenDone;
        steps.sort((a, b) -> Integer.compare(a.tick(), b.tick()));
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::run, 0L, 1L);
    }

    boolean running() { return !finished; }

    private void run() {
        while (!steps.isEmpty() && steps.get(0).tick() <= tick) {
            Step step = steps.remove(0);
            try {
                step.action().run();
            } catch (RuntimeException ex) {
                plugin.getLogger().log(Level.WARNING, "Animationsschritt fehlgeschlagen", ex);
            }
        }
        if (steps.isEmpty()) complete(); else tick++;
    }

    private void complete() {
        if (finished) return;
        finished = true;
        if (task != null) task.cancel();
        if (whenDone != null) whenDone.run();
    }

    /** Skips the remaining steps; the final action brings the board into its end state. */
    void finishNow() {
        steps.clear();
        complete();
    }

    /** Stops without the final action, for when the board goes away. */
    void cancel() {
        steps.clear();
        finished = true;
        if (task != null) task.cancel();
    }
}
