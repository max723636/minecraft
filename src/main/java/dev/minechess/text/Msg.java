package dev.minechess.text;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;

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
}
