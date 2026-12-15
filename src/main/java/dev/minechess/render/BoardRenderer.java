package dev.minechess.render;

import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Side;
import dev.minechess.chess.ChessGame;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.entity.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Puts boards into the world: tiles are blocks, pieces are block displays and every square
 * has an invisible interaction entity, because display entities cannot be clicked.
 */
public final class BoardRenderer {
    private static final Material LIGHT = Material.SMOOTH_SANDSTONE;
    private static final Material DARK = Material.GREEN_TERRACOTTA;
    private static final Material SELECTED = Material.GOLD_BLOCK;
    private static final Material TARGET = Material.LIME_CONCRETE;

    public record Hit(String gameId, String square) {}

    private record Chunk(int x, int z) {}

    private static final class Rendered {
        final World world;
        final BoardLayout layout;
        final Interaction[] hitboxes = new Interaction[64];
        final List<List<BlockDisplay>> pieces = new ArrayList<>(64);
        final Piece[] shown = new Piece[64];

        Rendered(World world, BoardLayout layout) {
            this.world = world;
            this.layout = layout;
            for (int i = 0; i < 64; i++) pieces.add(new ArrayList<>());
        }
    }

    private final Plugin plugin;
    private final NamespacedKey boardKey;
    private final NamespacedKey squareKey;
    private final Map<String, Rendered> rendered = new HashMap<>();

    public BoardRenderer(Plugin plugin) {
        this.plugin = plugin;
        boardKey = new NamespacedKey(plugin, "board");
        squareKey = new NamespacedKey(plugin, "square");
    }

    /** The floor must be air or simple solid blocks, with two free blocks above. */
    public boolean hasRoom(World world, BoardLayout layout) {
        if (layout.y() < world.getMinHeight() || layout.y() + 3 >= world.getMaxHeight()) return false;
        for (int rank = 0; rank < 8; rank++) {
            for (int file = 0; file < 8; file++) {
                Block floor = tile(world, layout, file, rank);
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
                blocks.add(tile(world, layout, file, rank).getBlockData().getAsString());
            }
        }
        return blocks;
    }

    /** Brings the world in line with the game. Only squares that changed get new entities. */
    public void render(ChessGame game, World world) {
        Rendered board = rendered.get(game.id());
        if (board == null) {
            board = new Rendered(world, game.layout());
            rendered.put(game.id(), board);
            for (Chunk chunk : chunks(board.layout)) world.addPluginChunkTicket(chunk.x(), chunk.z(), plugin);
        }
        Set<String> targets = game.targets();
        for (int rank = 0; rank < 8; rank++) {
            for (int file = 0; file < 8; file++) {
                int index = rank * 8 + file;
                String square = BoardLayout.square(file, rank);
                Material material = square.equals(game.selected()) ? SELECTED
                    : targets.contains(square) ? TARGET
                    : (file + rank) % 2 == 0 ? DARK : LIGHT;
                Block block = tile(world, board.layout, file, rank);
                if (block.getType() != material) block.setType(material, false);
                Piece piece = game.pieceAt(square);
                if (piece != board.shown[index] || !intact(board, index)) {
                    despawnSquare(board, index);
                    spawnSquare(board, game.id(), file, rank, piece);
                }
            }
        }
    }

    /** Removes the board and puts the old blocks back. */
    public void remove(ChessGame game, World world) {
        despawn(game.id());
        List<String> terrain = game.terrain();
        if (terrain.size() != 64) return;
        for (int index = 0; index < 64; index++) {
            Block block = tile(world, game.layout(), index % 8, index / 8);
            try {
                block.setBlockData(Bukkit.createBlockData(terrain.get(index)), false);
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("Block konnte nicht wiederhergestellt werden: " + terrain.get(index));
            }
        }
    }

    /** Removes all entities but leaves the tiles, for a server stop. */
    public void despawnAll() {
        for (String id : new ArrayList<>(rendered.keySet())) despawn(id);
    }

    public Hit hit(Entity entity) {
        String id = entity.getPersistentDataContainer().get(boardKey, PersistentDataType.STRING);
        String square = entity.getPersistentDataContainer().get(squareKey, PersistentDataType.STRING);
        return id == null || square == null ? null : new Hit(id, square);
    }

    public Hit hit(Block block) {
        for (Map.Entry<String, Rendered> entry : rendered.entrySet()) {
            Rendered board = entry.getValue();
            if (!board.world.equals(block.getWorld()) || board.layout.y() != block.getY()) continue;
            String square = board.layout.squareAt(block.getX(), block.getZ());
            if (square != null) return new Hit(entry.getKey(), square);
        }
        return null;
    }

    /** Tiles and the space the pieces occupy. */
    public boolean isProtected(Block block) {
        for (Rendered board : rendered.values()) {
            int height = block.getY() - board.layout.y();
            if (height >= 0 && height <= 2 && board.world.equals(block.getWorld())
                    && board.layout.squareAt(block.getX(), block.getZ()) != null) return true;
        }
        return false;
    }

    private static Block tile(World world, BoardLayout layout, int file, int rank) {
        return world.getBlockAt(layout.blockX(file, rank), layout.y(), layout.blockZ(file, rank));
    }

    private boolean intact(Rendered board, int index) {
        if (board.hitboxes[index] == null || !board.hitboxes[index].isValid()) return false;
        for (BlockDisplay part : board.pieces.get(index)) if (!part.isValid()) return false;
        return true;
    }

    private void spawnSquare(Rendered board, String gameId, int file, int rank, Piece piece) {
        int index = rank * 8 + file;
        BoardLayout layout = board.layout;
        Location at = new Location(board.world, layout.blockX(file, rank) + 0.5, layout.y() + 1,
            layout.blockZ(file, rank) + 0.5);
        boolean empty = piece == Piece.NONE;
        String type = empty ? "" : piece.getPieceType().name();
        board.hitboxes[index] = board.world.spawn(at, Interaction.class, hitbox -> {
            hitbox.setPersistent(false);
            hitbox.setInteractionWidth(empty ? 0.95f : 0.7f);
            hitbox.setInteractionHeight(empty ? 0.05f : PieceShapes.height(type));
            hitbox.getPersistentDataContainer().set(boardKey, PersistentDataType.STRING, gameId);
            hitbox.getPersistentDataContainer().set(squareKey, PersistentDataType.STRING,
                BoardLayout.square(file, rank));
        });
        board.shown[index] = piece;
        if (empty) return;
        boolean white = piece.getPieceSide() == Side.WHITE;
        int direction = white ? 1 : -1;
        boolean rightIsX = layout.rightX() != 0;
        for (PieceShapes.Box box : PieceShapes.of(type)) {
            float dx = direction * (layout.rightX() * box.side() + layout.forwardX() * box.forward());
            float dz = direction * (layout.rightZ() * box.side() + layout.forwardZ() * box.forward());
            float sizeX = rightIsX ? box.width() : box.depth();
            float sizeZ = rightIsX ? box.depth() : box.width();
            Material material = box.accent() ? Material.GOLD_BLOCK
                : white ? Material.QUARTZ_BLOCK : Material.POLISHED_BLACKSTONE;
            board.pieces.get(index).add(board.world.spawn(at, BlockDisplay.class, part -> {
                part.setPersistent(false);
                part.setBlock(material.createBlockData());
                part.setTransformation(new Transformation(
                    new Vector3f(dx - sizeX / 2, box.y(), dz - sizeZ / 2), new Quaternionf(),
                    new Vector3f(sizeX, box.height(), sizeZ), new Quaternionf()));
            }));
        }
    }

    private void despawnSquare(Rendered board, int index) {
        if (board.hitboxes[index] != null) board.hitboxes[index].remove();
        board.hitboxes[index] = null;
        board.pieces.get(index).forEach(Entity::remove);
        board.pieces.get(index).clear();
        board.shown[index] = null;
    }

    private void despawn(String id) {
        Rendered board = rendered.remove(id);
        if (board == null) return;
        for (int index = 0; index < 64; index++) despawnSquare(board, index);
        // A chunk ticket is per plugin, so keep those another board still needs.
        Set<Chunk> unused = chunks(board.layout);
        for (Rendered other : rendered.values()) {
            if (other.world.equals(board.world)) unused.removeAll(chunks(other.layout));
        }
        for (Chunk chunk : unused) board.world.removePluginChunkTicket(chunk.x(), chunk.z(), plugin);
    }

    private static Set<Chunk> chunks(BoardLayout layout) {
        Set<Chunk> chunks = new HashSet<>();
        for (int x = layout.minX() >> 4; x <= layout.maxX() >> 4; x++) {
            for (int z = layout.minZ() >> 4; z <= layout.maxZ() >> 4; z++) chunks.add(new Chunk(x, z));
        }
        return chunks;
    }
}
