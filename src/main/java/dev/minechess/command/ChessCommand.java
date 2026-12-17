package dev.minechess.command;

import dev.minechess.MineChessPlugin;
import dev.minechess.chess.ChessGame;
import dev.minechess.chess.ChessManager;
import dev.minechess.text.Msg;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

public final class ChessCommand implements CommandExecutor, TabCompleter {
    private static final String USAGE =
        "MineChess — /chess menu | create [white|black] | bot [0-20] [white|black] | invite <Spieler> | accept | "
        + "join <ID> | watch <ID> | back | draw | leave | info | connect [Chess.com-Name] | disconnect";
    private static final List<String> PLAYER_COMMANDS = List.of("menu", "create", "bot", "invite", "accept", "join",
        "watch", "back", "draw", "resign", "leave", "info", "connect", "disconnect");
    private static final List<String> ADMIN_COMMANDS = List.of("engine", "stockfish", "remove", "selftest");

    private final MineChessPlugin plugin;
    private final ChessManager games;

    public ChessCommand(MineChessPlugin plugin, ChessManager games) {
        this.plugin = plugin;
        this.games = games;
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player) menu(sender); else Msg.info(sender, USAGE);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (ADMIN_COMMANDS.contains(sub)) {
            if (!sender.hasPermission("minechess.admin")) Msg.error(sender, "Keine Berechtigung.");
            else if (sub.equals("stockfish") || sub.equals("engine")) games.testEngine(sender);
            else if (sub.equals("selftest")) dev.minechess.diag.SelfTest.run(plugin, sender);
            else if (args.length < 2) Msg.error(sender, "Nutze /chess remove <ID>");
            else games.removeByAdmin(sender, args[1]);
            return true;
        }
        if (!(sender instanceof Player player)) {
            Msg.error(sender, "Dieser Befehl ist nur im Spiel verfügbar.");
            return true;
        }
        if (!player.hasPermission("minechess.play")) {
            Msg.error(player, "Keine Berechtigung.");
            return true;
        }
        switch (sub) {
            case "create" -> create(player, args);
            case "bot" -> bot(player, args);
            case "invite" -> {
                if (args.length < 2) Msg.error(player, "Nutze /chess invite <Spieler>");
                else games.invite(player, args[1]);
            }
            case "accept" -> games.accept(player);
            case "join" -> {
                if (args.length < 2) Msg.error(player, "Nutze /chess join <ID>");
                else games.join(player, args[1]);
            }
            case "menu", "gui", "help" -> menu(player);
            case "watch" -> {
                if (args.length < 2) Msg.error(player, "Nutze /chess watch <ID>");
                else games.watch(player, args[1]);
            }
            case "back" -> games.back(player);
            case "draw" -> games.draw(player);
            case "leave", "resign" -> games.leave(player);
            case "info" -> info(player);
            case "connect" -> {
                if (args.length < 2) plugin.chessCom().status(player);
                else plugin.chessCom().connect(player, args[1]);
            }
            case "disconnect" -> plugin.chessCom().disconnect(player);
            default -> Msg.info(player, USAGE);
        }
        return true;
    }

    private void create(Player player, String[] args) {
        Boolean white = args.length < 2 ? Boolean.TRUE : color(args[1]);
        if (white == null) {
            Msg.error(player, "Nutze /chess create [white|black]");
            return;
        }
        ChessGame game = games.create(player, white, -1);
        if (game == null) return;
        Msg.ok(player, "Schachbrett erstellt. ID: " + game.id());
        Msg.info(player, "Zweiter Spieler: /chess join " + game.id() + " oder /chess invite <Name>.");
    }

    private void bot(Player player, String[] args) {
        int level = Math.clamp(plugin.getConfig().getInt("bot.skill-level"), 0, 20);
        boolean white = true;
        for (int i = 1; i < args.length; i++) {
            Boolean chosen = color(args[i]);
            if (chosen != null) {
                white = chosen;
                continue;
            }
            try {
                level = Math.clamp(Integer.parseInt(args[i]), 0, 20);
            } catch (NumberFormatException ex) {
                Msg.error(player, "Nutze /chess bot [0-20] [white|black]");
                return;
            }
        }
        ChessGame game = games.create(player, white, level);
        if (game != null) Msg.ok(player, "Partie gegen den Computer (Stufe " + level + ") beginnt.");
    }

    /** A chat menu with clickable buttons. */
    private void menu(CommandSender sender) {
        Msg.ok(sender, "♞ MineChess");
        Msg.buttons(sender, "Neue Partie:", new String[][] {
            {"Gegen den Computer", "/chess bot"}, {"Für einen Freund", "/chess create"}});
        for (ChessGame game : games.games()) {
            if (game.status() == ChessGame.Status.WAITING) {
                Msg.buttons(sender, "Offen (" + game.id() + ", " + describe(game) + "):",
                    new String[][] {{"Beitreten", "/chess join " + game.id()}});
            } else if (game.status() == ChessGame.Status.ACTIVE && game.arena()) {
                Msg.buttons(sender, "Läuft (" + game.id() + ", " + describe(game) + "):",
                    new String[][] {{"Zuschauen", "/chess watch " + game.id()}});
            }
        }
        Msg.buttons(sender, "Sonstiges:", new String[][] {
            {"Zurück zur Welt", "/chess back"}, {"Chess.com", "/chess connect"}});
    }

    private static String describe(ChessGame game) {
        String white = game.whiteName().isEmpty() ? "?" : game.whiteName();
        String black = game.blackName().isEmpty() ? "?" : game.blackName();
        return white + " gegen " + black;
    }

    private void info(Player player) {
        ChessGame own = games.gameOf(player.getUniqueId());
        if (own != null) {
            Msg.info(player, "Deine Partie: " + own.id() + " · Züge: " + String.join(" ", own.moves()));
        }
        String linked = plugin.chessCom().linkedName(player.getUniqueId());
        if (linked != null) Msg.info(player, "Chess.com-Konto: " + linked);
        String open = String.join(", ", openIds());
        Msg.info(player, open.isEmpty() ? "Keine offenen Partien." : "Offene Partien: " + open);
    }

    private List<String> openIds() {
        return games.games().stream()
            .filter(game -> game.status() == ChessGame.Status.WAITING)
            .map(ChessGame::id).toList();
    }

    private static Boolean color(String text) {
        return switch (text.toLowerCase(Locale.ROOT)) {
            case "white", "weiss", "weiß" -> Boolean.TRUE;
            case "black", "schwarz" -> Boolean.FALSE;
            default -> null;
        };
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(PLAYER_COMMANDS);
            if (sender.hasPermission("minechess.admin")) options.addAll(ADMIN_COMMANDS);
        } else {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (args.length == 2 && sub.equals("join")) options.addAll(openIds());
            if (args.length == 2 && sub.equals("watch")) {
                games.games().stream().filter(ChessGame::arena).forEach(game -> options.add(game.id()));
            }
            if (args.length == 2 && sub.equals("remove")) games.games().forEach(game -> options.add(game.id()));
            if (args.length == 2 && sub.equals("invite")) {
                Bukkit.getOnlinePlayers().forEach(player -> options.add(player.getName()));
            }
            if (sub.equals("create") && args.length == 2 || sub.equals("bot") && args.length <= 3) {
                options.addAll(List.of("white", "black"));
            }
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
        return options;
    }
}
