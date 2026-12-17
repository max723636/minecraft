package dev.minechess.diag;

import com.github.bhlangonijr.chesslib.Piece;
import dev.minechess.MineChessPlugin;
import dev.minechess.arena.ArenaGeometry;
import dev.minechess.chess.ChessGame;
import dev.minechess.chess.ChessManager;
import dev.minechess.render.BoardLayout;
import dev.minechess.render.BoardRenderer;
import dev.minechess.render.PieceModels;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;

/**
 * Plays several games on throw-away boards with stand-in players and checks what ends up in the world:
 * the sky platforms, the pieces, the click boxes, the interface, the animations and the clean-up.
 * Run it with /chess selftest.
 */
public final class SelfTest {
    private SelfTest() {}

    private record Match(String name, ChessGame game, Player white, Player black) {}

    public static void run(MineChessPlugin plugin, CommandSender sender) {
        List<String> problems = new ArrayList<>();
        try {
            start(plugin, sender, problems);
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.SEVERE, "Selbsttest abgestürzt", ex);
            report(plugin, sender, "SELFTEST FAILED: Ausnahme " + ex);
        }
    }

    private static void start(MineChessPlugin plugin, CommandSender sender, List<String> problems) {
        World world = plugin.arena().enabled() ? plugin.arena().world() : Bukkit.getWorlds().get(0);
        Location spawn = world.getSpawnLocation();
        Location at = new Location(world, spawn.getBlockX() + 0.5, spawn.getY(), spawn.getBlockZ() + 0.5, 0f, 0f);
        ChessManager games = plugin.games();
        BoardRenderer renderer = plugin.renderer();
        List<Player> standIns = new ArrayList<>();

        // Three games between two people, one against the computer; all stand on their own platform.
        Match rapid = pair(games, sender, world, at, standIns, "Schnell");
        Match slow = pair(games, sender, world, at, standIns, "Langsam");
        Match mate = pair(games, sender, world, at, standIns, "Matt");
        Player solo = standIn(sender, world, at, "Solo");
        standIns.add(solo);
        ChessGame bot = games.create(solo, true, 5);
        if (rapid == null || slow == null || mate == null || bot == null) {
            finishUp(plugin, sender, problems, standIns, "Bretter konnten nicht erstellt werden (siehe Meldungen oben).");
            return;
        }
        List<ChessGame> all = List.of(rapid.game(), slow.game(), mate.game(), bot);

        // The platforms and what stands on them.
        for (ChessGame game : all) {
            check(problems, game.arena() == plugin.arena().enabled(), game.id() + ": Arena-Kennzeichen falsch");
            check(problems, countSquares(world, renderer, game) == 64,
                game.id() + ": 64 Klickflächen erwartet, gefunden " + countSquares(world, renderer, game));
            check(problems, countTargets(world, renderer, game, "btn:") >= 2, game.id() + ": Buttons fehlen");
            if (game.arena()) {
                check(problems, plugin.arena().isBuilt(world, game.layout()), game.id() + ": Plattform fehlt");
                check(problems, game.layout().y() > 100, game.id() + ": Brett ist nicht hoch genug: " + game.layout().y());
            }
        }
        for (int a = 0; a < all.size(); a++) {
            for (int b = a + 1; b < all.size(); b++) {
                if (all.get(a).arena() && all.get(b).arena()) {
                    check(problems, !ArenaGeometry.bounds(all.get(a).layout()).overlaps(ArenaGeometry.bounds(all.get(b).layout()), 0),
                        "Plattformen überlappen: " + all.get(a).id() + " und " + all.get(b).id());
                }
            }
        }
        check(problems, !world.getEntitiesByClass(TextDisplay.class).isEmpty(), "Keine Tafeln der Oberfläche gefunden");
        check(problems, countParts(renderer, rapid.game()) == expectedParts(plugin, rapid.game()),
            "Figurenteile: erwartet " + expectedParts(plugin, rapid.game()) + ", gefunden " + countParts(renderer, rapid.game()));

        // Click e2: it is selected and the targets show up. Then e4.
        games.click(solo, bot, "e2");
        check(problems, "e2".equals(bot.selected()), "e2 wurde nicht gewählt");
        check(problems, bot.targets().contains("e3") && bot.targets().contains("e4"), "e3/e4 sind keine Ziele");
        games.click(solo, bot, "e4");
        check(problems, bot.ply() >= 1 && bot.moves().get(0).equals("e2e4"), "Zug e2e4 wurde nicht gespielt: " + bot.moves());

        // Game 1, fast: captures, en passant not needed here, a promotion with the choice, and a capture of the new queen.
        String[] rapidMoves = {"h2h4", "g7g5", "h4g5", "h7h6", "g5h6", "g8f6", "h6h7", "h8g8", "h7g8q", "f6g8"};
        for (int i = 0; i < rapidMoves.length; i++) {
            Player mover = i % 2 == 0 ? rapid.white() : rapid.black();
            move(games, renderer, world, rapid.game(), mover, rapidMoves[i], problems);
        }
        // Game 3, fast: Fool's mate; the king falls over.
        String[] mateMoves = {"f2f3", "e7e5", "g2g4", "d8h4"};
        for (int i = 0; i < mateMoves.length; i++) {
            Player mover = i % 2 == 0 ? mate.white() : mate.black();
            move(games, renderer, world, mate.game(), mover, mateMoves[i], problems);
        }
        check(problems, mate.game().status() == ChessGame.Status.FINISHED, "Schachmatt wurde nicht erkannt");

        // Game 2, slowly: every animation runs to its end; castling and en passant included.
        String[] slowMoves = {"e2e4", "a7a6", "e4e5", "d7d5", "e5d6", "g8f6", "g1f3", "b8c6", "f1c4", "e7d6", "e1g1"};
        for (int i = 0; i < slowMoves.length; i++) {
            int index = i;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                try {
                    Player mover = index % 2 == 0 ? slow.white() : slow.black();
                    move(games, renderer, world, slow.game(), mover, slowMoves[index], problems);
                } catch (Throwable ex) {
                    problems.add("Ausnahme im Zug " + slowMoves[index] + ": " + ex);
                }
            }, 8L + index * 32L);
        }

        long done = 8L + slowMoves.length * 32L + 90L;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try {
                finalChecks(plugin, world, renderer, rapid, slow, mate, bot, problems);
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.SEVERE, "Selbsttest", ex);
                problems.add("Ausnahme: " + ex);
            }
            for (ChessGame game : all) games.removeByAdmin(sender, game.id());
            try {
                leftovers(plugin, world, all, problems);
            } catch (Throwable ex) {
                problems.add("Ausnahme beim Aufräumen: " + ex);
            }
            finishUp(plugin, sender, problems, standIns, null);
        }, done);
    }


    private static void finalChecks(MineChessPlugin plugin, World world, BoardRenderer renderer, Match rapid, Match slow,
                                    Match mate, ChessGame bot, List<String> problems) {
        check(problems, rapid.game().sans().equals(List.of("h4", "g5", "hxg5", "h6", "gxh6", "Nf6", "h7", "Rg8", "hxg8=Q", "Nxg8")),
            "Notation Spiel 1: " + rapid.game().sans());
        check(problems, mate.game().sans().equals(List.of("f3", "e5", "g4", "Qh4#")), "Notation Matt: " + mate.game().sans());
        check(problems, slow.game().sans().equals(List.of("e4", "a6", "e5", "d5", "exd6", "Nf6", "Nf3", "Nc6", "Bc4", "exd6", "O-O")),
            "Notation Spiel 2: " + slow.game().sans());
        check(problems, bot.ply() == 2, "Der Computer hat nicht geantwortet, Züge: " + bot.moves());
        check(problems, rapid.game().capturedByWhite().equals(List.of("PAWN", "PAWN", "ROOK"))
                && rapid.game().capturedByBlack().equals(List.of("QUEEN")),
            "Geschlagene Figuren falsch: " + rapid.game().capturedByWhite() + " / " + rapid.game().capturedByBlack());
        for (ChessGame game : List.of(rapid.game(), slow.game(), mate.game(), bot)) {
            for (String problem : renderer.verify(game)) problems.add(game.id() + ": " + problem);
            check(problems, countSquares(world, renderer, game) == 64, game.id() + ": Klickflächen nach den Zügen: " + countSquares(world, renderer, game));
            check(problems, countParts(renderer, game) == expectedParts(plugin, game),
                game.id() + ": Figurenteile erwartet " + expectedParts(plugin, game) + ", gefunden " + countParts(renderer, game));
        }
    }

    /** After everything is removed: no entity of the plugin and no block of a platform may be left. */
    private static void leftovers(MineChessPlugin plugin, World world, List<ChessGame> all, List<String> problems) {
        int displays = world.getEntitiesByClass(BlockDisplay.class).size() + world.getEntitiesByClass(TextDisplay.class).size();
        int boxes = world.getEntitiesByClass(Interaction.class).size();
        check(problems, displays == 0 && boxes == 0, "Entitäten nach dem Entfernen übrig: " + displays + " Anzeigen, " + boxes + " Klickflächen");
        for (ChessGame game : all) {
            if (!game.arena()) continue;
            ArenaGeometry.Box box = ArenaGeometry.bounds(game.layout());
            int blocks = 0;
            for (int x = box.minX(); x <= box.maxX(); x++) {
                for (int z = box.minZ(); z <= box.maxZ(); z++) {
                    for (int y = box.minY(); y <= box.maxY(); y++) if (!world.getBlockAt(x, y, z).getType().isAir()) blocks++;
                }
            }
            check(problems, blocks == 0, game.id() + ": " + blocks + " Blöcke der Plattform übrig");
        }
    }

    private static void finishUp(MineChessPlugin plugin, CommandSender sender, List<String> problems, List<Player> standIns,
                                 String failure) {
        for (Player player : standIns) plugin.arena().discard(player.getUniqueId());
        if (failure != null) problems.add(failure);
        report(plugin, sender, problems.isEmpty() ? "SELFTEST OK" : "SELFTEST FAILED: " + String.join("; ", problems));
    }

    private static Match pair(ChessManager games, CommandSender console, World world, Location at, List<Player> standIns, String name) {
        Player white = standIn(console, world, at, name + "-Weiss");
        Player black = standIn(console, world, at, name + "-Schwarz");
        standIns.add(white);
        standIns.add(black);
        ChessGame game = games.create(white, true, -1);
        if (game == null) return null;
        games.join(black, game.id());
        return game.status() == ChessGame.Status.ACTIVE ? new Match(name, game, white, black) : null;
    }

    /** Clicks the two squares of a move like a player would, and the piece if there is a promotion. */
    private static void move(ChessManager games, BoardRenderer renderer, World world, ChessGame game, Player player,
                             String uci, List<String> problems) {
        int before = game.ply();
        games.click(player, game, uci.substring(0, 2));
        check(problems, uci.substring(0, 2).equals(game.selected()), game.id() + ": " + uci + " wurde nicht gewählt");
        games.click(player, game, uci.substring(2, 4));
        if (uci.length() == 5) {
            check(problems, game.promotionPending(), game.id() + ": Umwandlung wurde nicht angeboten");
            check(problems, countTargets(world, renderer, game, "promo:") == 4, game.id() + ": Auswahlfiguren fehlen");
            games.promote(player, game, uci.substring(4));
        }
        check(problems, game.ply() == before + 1, game.id() + ": Zug " + uci + " wurde nicht gespielt: " + game.moves());
    }

    private static void check(List<String> problems, boolean ok, String message) {
        if (!ok) problems.add(message);
    }

    private static void report(MineChessPlugin plugin, CommandSender sender, String text) {
        plugin.getLogger().info(text);
        if (sender != null) sender.sendMessage(Component.text(text));
    }

    private static int countSquares(World world, BoardRenderer renderer, ChessGame game) {
        int count = 0;
        for (Interaction entity : world.getEntitiesByClass(Interaction.class)) {
            BoardRenderer.Hit hit = renderer.hit(entity);
            if (hit != null && hit.gameId().equals(game.id()) && hit.isSquare()) count++;
        }
        return count;
    }

    private static int countTargets(World world, BoardRenderer renderer, ChessGame game, String prefix) {
        int count = 0;
        for (Interaction entity : world.getEntitiesByClass(Interaction.class)) {
            BoardRenderer.Hit hit = renderer.hit(entity);
            if (hit != null && hit.gameId().equals(game.id()) && hit.target().startsWith(prefix)) count++;
        }
        return count;
    }

    private static int countParts(BoardRenderer renderer, ChessGame game) { return renderer.pieceParts(game); }

    private static int expectedParts(MineChessPlugin plugin, ChessGame game) {
        PieceModels.Detail detail = PieceModels.Detail.parse(plugin.getConfig().getString("pieces.detail", "medium"));
        int parts = 0;
        for (int rank = 0; rank < 8; rank++) {
            for (int file = 0; file < 8; file++) {
                Piece piece = game.pieceAt(BoardLayout.square(file, rank));
                if (piece != Piece.NONE) parts += PieceModels.of(piece.getPieceType().name(), detail).size();
            }
        }
        return parts;
    }

    /** A player object that is not connected: it answers every question with a neutral value. */
    private static Player standIn(CommandSender console, World world, Location at, String name) {
        UUID id = UUID.randomUUID();
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getUniqueId": return id;
                    case "getName": return name;
                    case "getWorld": return world;
                    case "getLocation": return at.clone();
                    case "hashCode": return System.identityHashCode(proxy);
                    case "equals": return proxy == args[0];
                    case "toString": return "SelfTest-" + name;
                    case "hasPermission": return true;
                    case "sendMessage":
                        if (console != null && args != null && args.length == 1 && args[0] instanceof Component text) {
                            console.sendMessage(text);
                        }
                        return null;
                    default:
                        Class<?> type = method.getReturnType();
                        if (type == boolean.class) return false;
                        if (type == int.class) return 0;
                        if (type == long.class) return 0L;
                        if (type == double.class) return 0.0;
                        if (type == float.class) return 0f;
                        if (type == short.class) return (short) 0;
                        if (type == byte.class) return (byte) 0;
                        if (type == char.class) return (char) 0;
                        return null;
                }
            });
    }
}
