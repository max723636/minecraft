package dev.minechess.text;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import java.time.Duration;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Chat messages in the plugin's colours. */
public final class Msg {
    private Msg() {}

    public static void ok(CommandSender to, String text) { send(to, text, NamedTextColor.GREEN); }
    public static void info(CommandSender to, String text) { send(to, text, NamedTextColor.GRAY); }
    public static void warn(CommandSender to, String text) { send(to, text, NamedTextColor.YELLOW); }
    public static void error(CommandSender to, String text) { send(to, text, NamedTextColor.RED); }

    private static void send(CommandSender to, String text, NamedTextColor color) {
        if (to != null) to.sendMessage(Component.text(text, color));
    }

    /** A line ending in a clickable button that runs a command. */
    public static void button(CommandSender to, String text, String label, String command) {
        if (to == null) return;
        to.sendMessage(Component.text(text + " ", NamedTextColor.YELLOW)
            .append(Component.text("[" + label + "]", NamedTextColor.GREEN)
                .clickEvent(ClickEvent.runCommand(command))));
    }

    /** A big title in the middle of the screen; only players see it. */
    public static void title(CommandSender to, String main, String sub) {
        if (!(to instanceof Player player)) return;
        player.showTitle(Title.title(Component.text(main, NamedTextColor.GOLD), Component.text(sub, NamedTextColor.GRAY),
            Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(700))));
    }

    /** A line with several clickable buttons. */
    public static void buttons(CommandSender to, String text, String[][] buttons) {
        if (to == null) return;
        Component line = Component.text(text + " ", NamedTextColor.YELLOW);
        for (String[] button : buttons) {
            line = line.append(Component.text("[" + button[0] + "] ", NamedTextColor.GREEN)
                .clickEvent(ClickEvent.runCommand(button[1])));
        }
        to.sendMessage(line);
    }
}
