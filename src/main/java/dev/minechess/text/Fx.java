package dev.minechess.text;

import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;

/** Small feedback sounds for the player who clicked. */
public final class Fx {
    private Fx() {}

    public static void select(Player player) { play(player, Sound.UI_BUTTON_CLICK, 0.5f, 1.5f); }
    public static void deny(Player player) { play(player, Sound.ENTITY_VILLAGER_NO, 0.5f, 1.0f); }
    public static void ok(Player player) { play(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.4f, 1.3f); }

    private static void play(Player player, Sound sound, float volume, float pitch) {
        if (player == null) return;
        player.playSound(player.getLocation(), sound, SoundCategory.MASTER, volume, pitch);
    }
}
