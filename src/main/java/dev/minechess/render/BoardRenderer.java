package dev.minechess.render;

import dev.minechess.arena.ArenaGeometry;
import dev.minechess.chess.ChessGame;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.Material;

/** Puts boards into the world and keeps them in line with the games. */
public final class BoardRenderer {
    /** A click target: a square ("e4"), a button ("btn:draw") or a promotion piece ("promo:q"). */
    public record Hit(String gameId, String target) {
        public boolean isSquare() {
            return target.length() == 2 && target.charAt(0) >= 'a' && target.charAt(0) <= 'h'
                && target.charAt(1) >= '1' && target.charAt(1) <= '8';
        }
    }

    private record Chunk(int x, int z) {}

    private final Plugin plugin;
    private final NamespacedKey boardKey;
    private final NamespacedKey targetKey;
    private final Map<String, BoardScene> scenes = new HashMap<>();

    public BoardRenderer(Plugin plugin) {
        this.plugin = plugin;
        boardKey = new NamespacedKey(plugin, "board");
        targetKey = new NamespacedKey(plugin, "target");
    }

    private RenderContext context() {
        FileConfiguration config = plugin.getConfig();
        return new RenderContext(plugin, boardKey, targetKey, Theme.parse(config.getString("board.theme", "classic")),
            PieceModels.Detail.parse(config.getString("pieces.detail", "medium")),
            config.getBoolean("animations.enabled", true), config.getDouble("animations.speed", 1.0),
            config.getBoolean("effects.sounds", true), config.getBoolean("hud.enabled", true));
    }

    public Theme theme() { return context().theme(); }

    /** For boards on the ground: the floor must be air or simple solid blocks, with two free blocks above. */
    public boolean hasRoom(World world, BoardLayout layout) {
        if (layout.y() < world.getMinHeight() || layout.y() + 3 >= world.getMaxHeight()) return false;
        for (int rank = 0; rank < 8; rank++) {
            for (int file = 0; file < 8; file++) {
                Block floor = world.getBlockAt(layout.blockX(file, rank), layout.y(), layout.blockZ(file, rank));
                Material type = floor.getType();
                // Chests, signs and the like would lose their contents when restored.
                if (!type.isAir() && (!type.isSolid() || floor.getState() instanceof TileState)) return false;
                for (int up = 1; up <= 2; up++) {
                    Block above = floor.getRelative(0, up, 0);
                    if (!above.isPassable() || above.isLiquid()) return false;
                }
            }
        }
        return true;
    }

    public List<String> snapshot(World world, BoardLayout layout) {
        List<String> blocks = new ArrayList<>(64);
        for (int rank = 0; rank < 8; rank++) {
            for (int file = 0; file < 8; file++) {
                blocks.add(world.getBlockAt(layout.blockX(file, rank), layout.y(), layout.blockZ(file, rank))
                    .getBlockData().getAsString());
            }
        }
        return blocks;
    }

    /** Brings the world in line with the game. Only what changed gets new entities. */
    public void render(ChessGame game, World world) {
        BoardScene scene = scenes.get(game.id());
        if (scene == null) {
            scene = new BoardScene(context(), game, world);
            scenes.put(game.id(), scene);
            for (Chunk chunk : chunks(game)) world.addPluginChunkTicket(chunk.x(), chunk.z(), plugin);
        }
        scene.update(game, now());
    }

    /** Updates only the clocks and names of the interface. */
    public void clock(ChessGame game, long whiteMillis, long blackMillis) {
        BoardScene scene = scenes.get(game.id());
        if (scene != null) scene.clock(game, whiteMillis, blackMillis, now());
    }

    /** Call before the next move is applied: a running animation jumps to its end. */
    public void finishAnimation(ChessGame game) {
        BoardScene scene = scenes.get(game.id());
        if (scene != null) scene.finishAnimation(game);
    }

    /** Call after a move was applied: animates it, if the board is shown. */
    public void moved(ChessGame game) {
        BoardScene scene = scenes.get(game.id());
        if (scene != null) scene.animate(game, game.lastVisual());
    }

    /** Removes the board; boards on the ground get their old blocks back. */
    public void remove(ChessGame game, World world) {
        despawn(game.id(), world);
        if (game.arena()) return;
        List<String> terrain = game.terrain();
        if (terrain.size() != 64) return;
        for (int index = 0; index < 64; index++) {
            Block block = world.getBlockAt(game.layout().blockX(index % 8, index / 8), game.layout().y(),
                game.layout().blockZ(index % 8, index / 8));
            try {
                block.setBlockData(Bukkit.createBlockData(terrain.get(index)), false);
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("Block konnte nicht wiederhergestellt werden: " + terrain.get(index));
            }
        }
    }

    /** Removes all entities but leaves the blocks, for a server stop. */
    public void despawnAll() {
        for (String id : new ArrayList<>(scenes.keySet())) despawn(id, scenes.get(id).world);
    }

    private void despawn(String id, World world) {
        BoardScene scene = scenes.remove(id);
        if (scene == null) return;
        scene.despawn();
        // A chunk ticket is per plugin, so keep those another board still needs.
        Set<Chunk> unused = chunks(scene);
        for (BoardScene other : scenes.values()) {
            if (other.world.equals(scene.world)) unused.removeAll(chunks(other));
        }
        for (Chunk chunk : unused) scene.world.removePluginChunkTicket(chunk.x(), chunk.z(), plugin);
    }

    public Hit hit(Entity entity) {
        String id = entity.getPersistentDataContainer().get(boardKey, PersistentDataType.STRING);
        String target = entity.getPersistentDataContainer().get(targetKey, PersistentDataType.STRING);
        return id == null || target == null ? null : new Hit(id, target);
    }

    public Hit hit(Block block) {
        for (Map.Entry<String, BoardScene> entry : scenes.entrySet()) {
            BoardScene scene = entry.getValue();
            if (!scene.world.equals(block.getWorld()) || scene.layout.y() != block.getY()) continue;
            String square = scene.layout.squareAt(block.getX(), block.getZ());
            if (square != null) return new Hit(entry.getKey(), square);
        }
        return null;
    }

    /** Tiles and the space the pieces occupy. */
    public boolean isProtected(Block block) {
        for (BoardScene scene : scenes.values()) {
            int height = block.getY() - scene.layout.y();
            if (height >= 0 && height <= 2 && scene.world.equals(block.getWorld())
                    && scene.layout.squareAt(block.getX(), block.getZ()) != null) return true;
        }
        return false;
    }

    // ---- checks for the self test ---------------------------------------------

    public List<String> verify(ChessGame game) {
        BoardScene scene = scenes.get(game.id());
        return scene == null ? List.of("Kein Brett für Partie " + game.id()) : scene.verify(game);
    }

    public boolean animating(ChessGame game) {
        BoardScene scene = scenes.get(game.id());
        return scene != null && scene.animating();
    }

    /** Parts of all pieces shown for this game, as the self test expects them. */
    public int pieceParts(ChessGame game) {
        BoardScene scene = scenes.get(game.id());
        return scene == null ? 0 : scene.pieceParts();
    }

    private static long now() { return System.nanoTime() / 1_000_000; }

    private static Set<Chunk> chunks(ChessGame game) {
        BoardLayout layout = game.layout();
        if (game.arena() && ArenaGeometry.supports(layout)) {
            ArenaGeometry.Box box = ArenaGeometry.bounds(layout);
            return chunks(box.minX(), box.maxX(), box.minZ(), box.maxZ());
        }
        return chunks(layout.minX() - 12, layout.maxX() + 12, layout.minZ() - 12, layout.maxZ() + 12);
    }

    private static Set<Chunk> chunks(BoardScene scene) {
        BoardLayout layout = scene.layout;
        if (ArenaGeometry.supports(layout) && scene.arena) {
            ArenaGeometry.Box box = ArenaGeometry.bounds(layout);
            return chunks(box.minX(), box.maxX(), box.minZ(), box.maxZ());
        }
        return chunks(layout.minX() - 12, layout.maxX() + 12, layout.minZ() - 12, layout.maxZ() + 12);
    }

    private static Set<Chunk> chunks(int minX, int maxX, int minZ, int maxZ) {
        Set<Chunk> chunks = new HashSet<>();
        for (int x = minX >> 4; x <= maxX >> 4; x++) {
            for (int z = minZ >> 4; z <= maxZ >> 4; z++) chunks.add(new Chunk(x, z));
        }
        return chunks;
    }
}
