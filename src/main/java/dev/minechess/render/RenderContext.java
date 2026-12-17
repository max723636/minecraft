package dev.minechess.render;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;

/** Settings and keys a board scene needs, read from the config when the scene is created. */
record RenderContext(Plugin plugin, NamespacedKey boardKey, NamespacedKey targetKey, Theme theme,
                     PieceModels.Detail detail, boolean animations, double speed, boolean sounds, boolean hud) {

    /** Scales a duration in ticks by the animation speed; never less than one tick. */
    int ticks(int base) {
        return Math.max(1, (int) Math.round(base / Math.max(0.25, speed)));
    }
}
