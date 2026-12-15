package dev.minechess.diag;

import com.github.bhlangonijr.chesslib.Piece;
import dev.minechess.MineChessPlugin;
import dev.minechess.chess.ChessGame;
import dev.minechess.gui.ChessGui;
import dev.minechess.render.BoardLayout;
import dev.minechess.render.BoardRenderer;
import dev.minechess.render.PieceShapes;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;

/**
 * Plays a short game against the computer on a throw-away board at the world spawn, with a stand-in player,
 * and checks what ends up in the world. Run it with /chess selftest.
 */
public final class SelfTest {
    private SelfTest() {}

    public static void run(MineChessPlugin plugin, CommandSender sender) {
        List<String> problems = new ArrayList<>();
        try {
            start(plugin, sender, problems);
        } catch (Throwable ex) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Selbsttest abgestürzt", ex);
            report(plugin, sender, "SELFTEST FAILED: Ausnahme " + ex);
        }
    }

    private static void start(MineChessPlugin plugin, CommandSender sender, List<String> problems) {
        World world = Bukkit.getWorlds().get(0);
        Location spawn = world.getSpawnLocation();
        int x = spawn.getBlockX(), z = spawn.getBlockZ();
        int y = world.getHighestBlockYAt(x, z) + 1;
        Location at = new Location(world, x + 0.5, y, z + 0.5, 0f, 0f);
        Player player = standIn(sender, world, at);

        var games = plugin.games();
        BoardRenderer renderer = plugin.renderer();
        ChessGame game = games.create(player, true, 5);
        if (game == null) {
            report(plugin, sender, "SELFTEST FAILED: Brett konnte nicht erstellt werden (siehe Meldung oben).");
            return;
        }
        BoardLayout layout = game.layout();

        check(problems, countHitboxes(world, renderer) == 64, "64 Klickflächen erwartet, gefunden " + countHitboxes(world, renderer));
        int expected = displaysFor(game);
        int found = world.getEntitiesByClass(BlockDisplay.class).size();
        check(problems, found == expected, "Figurenteile: erwartet " + expected + ", gefunden " + found);
        check(problems, renderer.isProtected(tile(world, layout, 0, 0)), "Brettfeld ist nicht geschützt");

        // Click e2, then e4. The tiles must light up, and the computer must answer.
        games.click(player, game, "e2");
        check(problems, tile(world, layout, 4, 1).getType() == Material.GOLD_BLOCK, "e2 ist nicht markiert");
        check(problems, tile(world, layout, 4, 2).getType() == Material.LIME_CONCRETE, "e3 ist kein Ziel");
        check(problems, tile(world, layout, 4, 3).getType() == Material.LIME_CONCRETE, "e4 ist kein Ziel");
        games.click(player, game, "e4");
        check(problems, game.ply() >= 1 && game.moves().get(0).equals("e2e4"), "Zug e2e4 wurde nicht gespielt: " + game.moves());

        try {
            ChessGui.open(player, game);
        } catch (RuntimeException ex) {
            problems.add("Inventar-Ansicht: " + ex);
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try {
                check(problems, game.ply() == 2, "Der Computer hat nicht geantwortet, Züge: " + game.moves());
                int partsNow = world.getEntitiesByClass(BlockDisplay.class).size();
                check(problems, partsNow == displaysFor(game), "Figurenteile nach den Zügen: " + partsNow);
                check(problems, countHitboxes(world, renderer) == 64, "Klickflächen nach den Zügen: " + countHitboxes(world, renderer));
                List<String> terrain = game.terrain();
                games.removeByAdmin(sender, game.id());
                check(problems, world.getEntitiesByClass(BlockDisplay.class).isEmpty()
                    && world.getEntitiesByClass(Interaction.class).isEmpty(), "Entitäten nach dem Entfernen übrig");
                for (int index = 0; index < 64; index++) {
                    Block block = tile(world, layout, index % 8, index / 8);
                    if (!block.getBlockData().getAsString().equals(terrain.get(index))) {
                        problems.add("Boden nicht wiederhergestellt bei Feld " + index);
                        break;
                    }
                }
            } catch (Throwable ex) {
                problems.add("Ausnahme: " + ex);
            }
            report(plugin, sender, problems.isEmpty() ? "SELFTEST OK"
                : "SELFTEST FAILED: " + String.join("; ", problems));
        }, 100L);
    }

    private static void check(List<String> problems, boolean ok, String message) {
        if (!ok) problems.add(message);
    }

    private static void report(MineChessPlugin plugin, CommandSender sender, String text) {
        plugin.getLogger().info(text);
        if (sender != null) sender.sendMessage(Component.text(text));
    }

    private static Block tile(World world, BoardLayout layout, int file, int rank) {
        return world.getBlockAt(layout.blockX(file, rank), layout.y(), layout.blockZ(file, rank));
    }

    private static int countHitboxes(World world, BoardRenderer renderer) {
        int count = 0;
        for (Interaction entity : world.getEntitiesByClass(Interaction.class)) {
            if (renderer.hit(entity) != null) count++;
        }
        return count;
    }

    private static int displaysFor(ChessGame game) {
        int parts = 0;
        for (int rank = 0; rank < 8; rank++) {
            for (int file = 0; file < 8; file++) {
                Piece piece = game.pieceAt(BoardLayout.square(file, rank));
                if (piece != Piece.NONE) parts += PieceShapes.of(piece.getPieceType().name()).size();
            }
        }
        return parts;
    }

    /** A player object that is not connected: it answers every question with a neutral value. */
    private static Player standIn(CommandSender console, World world, Location at) {
        UUID id = UUID.randomUUID();
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getUniqueId": return id;
                    case "getName": return "SelfTest";
                    case "getWorld": return world;
                    case "getLocation": return at.clone();
                    case "hashCode": return System.identityHashCode(proxy);
                    case "equals": return proxy == args[0];
                    case "toString": return "SelfTest-Spieler";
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
