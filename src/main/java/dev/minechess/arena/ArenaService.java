package dev.minechess.arena;

import dev.minechess.MineChessPlugin;
import dev.minechess.arena.ArenaGeometry.Box;
import dev.minechess.arena.ArenaGeometry.Fill;
import dev.minechess.arena.ArenaGeometry.Kind;
import dev.minechess.arena.ArenaGeometry.Spot;
import dev.minechess.chess.ChessGame;
import dev.minechess.render.BoardLayout;
import dev.minechess.render.Theme;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

/** Builds the sky platforms, brings players up there and back down. */
public final class ArenaService {
    public enum Seat { WHITE, BLACK, SPECTATOR }

    private static final int COLUMNS = 8;
    private static final int SLOTS = 64;

    private final MineChessPlugin plugin;
    private final ReturnStore returns;
    private Supplier<Collection<ChessGame>> games = List::of;
    private Function<String, ChessGame> byId = id -> null;

    public ArenaService(MineChessPlugin plugin) {
        this.plugin = plugin;
        this.returns = new ReturnStore(plugin.getDataFolder(), plugin.getLogger());
    }

    public void bind(Supplier<Collection<ChessGame>> all, Function<String, ChessGame> lookup) {
        this.games = all;
        this.byId = lookup;
    }

    public boolean enabled() { return plugin.getConfig().getBoolean("arena.enabled", true); }

    /** The world the platforms are built in. */
    public World world() {
        String name = plugin.getConfig().getString("arena.world", "");
        World world = name == null || name.isBlank() ? null : Bukkit.getWorld(name.trim());
        return world != null ? world : Bukkit.getWorlds().get(0);
    }

    public Theme theme() { return Theme.parse(plugin.getConfig().getString("board.theme", "classic")); }

    // ---- finding room ---------------------------------------------------------

    /** The layout of the first free slot, or null if there is none. */
    public BoardLayout allocate(World world) {
        FileConfiguration config = plugin.getConfig();
        int height = Math.clamp(config.getInt("arena.height", 250), world.getMinHeight() + ArenaGeometry.UNDER_LAYERS + 6,
            world.getMaxHeight() - ArenaGeometry.ABOVE - 4);
        int spacing = Math.max(30, config.getInt("arena.spacing", 40));
        int centerX, centerZ;
        if (config.getBoolean("arena.use-spawn", true)) {
            centerX = world.getSpawnLocation().getBlockX();
            centerZ = world.getSpawnLocation().getBlockZ();
        } else {
            centerX = config.getInt("arena.center-x", 0);
            centerZ = config.getInt("arena.center-z", 0);
        }
        for (int slot = 0; slot < SLOTS; slot++) {
            int originX = centerX + (slot % COLUMNS) * spacing;
            int originZ = centerZ + (slot / COLUMNS) * spacing;
            BoardLayout layout = new BoardLayout(originX + 3, height, originZ, 0, 1);
            if (!taken(world, layout) && isFree(world, ArenaGeometry.bounds(layout))) return layout;
        }
        return null;
    }

    private boolean taken(World world, BoardLayout layout) {
        Box wanted = ArenaGeometry.bounds(layout);
        for (ChessGame game : games.get()) {
            if (game.arena() && game.world().equals(world.getName())
                    && wanted.overlaps(ArenaGeometry.bounds(game.layout()), 2)) return true;
        }
        return false;
    }

    private boolean isFree(World world, Box box) {
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                for (int y = box.minY(); y <= box.maxY(); y++) {
                    if (!world.getBlockAt(x, y, z).getType().isAir()) return false;
                }
            }
        }
        return true;
    }

    // ---- building -------------------------------------------------------------

    public void build(World world, BoardLayout layout) {
        Theme theme = theme();
        for (Fill fill : ArenaGeometry.build(layout)) {
            Material material = theme.arena(fill.kind());
            // Walls only connect to their neighbours if the neighbours are told about them.
            boolean physics = fill.kind() == Kind.RAIL;
            Box box = fill.box();
            for (int x = box.minX(); x <= box.maxX(); x++) {
                for (int z = box.minZ(); z <= box.maxZ(); z++) {
                    for (int y = box.minY(); y <= box.maxY(); y++) world.getBlockAt(x, y, z).setType(material, physics);
                }
            }
        }
    }

    /** True if the platform is still there, for boards that come back after a restart. */
    public boolean isBuilt(World world, BoardLayout layout) {
        Theme theme = theme();
        Block floor = world.getBlockAt(layout.minX() - 3, layout.y(), layout.minZ() - 3);
        Block corner = world.getBlockAt(layout.minX() - 1, layout.y(), layout.minZ() - 1);
        return floor.getType() == theme.floor && corner.getType() == Material.GOLD_BLOCK;
    }

    public void clear(World world, BoardLayout layout) {
        Box box = ArenaGeometry.bounds(layout);
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                for (int y = box.minY(); y <= box.maxY(); y++) {
                    Block block = world.getBlockAt(x, y, z);
                    if (!block.getType().isAir()) block.setType(Material.AIR, false);
                }
            }
        }
    }

    // ---- people ---------------------------------------------------------------

    public Location spot(World world, BoardLayout layout, Seat seat) {
        Spot spot = switch (seat) {
            case WHITE -> ArenaGeometry.white(layout);
            case BLACK -> ArenaGeometry.black(layout);
            case SPECTATOR -> ArenaGeometry.spectator(layout);
        };
        return new Location(world, spot.x(), spot.y(), spot.z(), spot.yaw(), spot.pitch());
    }

    /** Takes a player up to the platform. Where they came from is kept, unless they are already on one. */
    public void enter(Player player, ChessGame game, Seat seat) {
        World world = Bukkit.getWorld(game.world());
        if (world == null) return;
        UUID id = player.getUniqueId();
        ReturnStore.Entry known = returns.get(id);
        if (known == null) {
            Location here = player.getLocation();
            returns.put(id, new ReturnStore.Entry(here.getWorld() == null ? world.getName() : here.getWorld().getName(),
                here.getX(), here.getY(), here.getZ(), here.getYaw(), here.getPitch(), game.id()));
        } else {
            returns.put(id, new ReturnStore.Entry(known.world(), known.x(), known.y(), known.z(), known.yaw(),
                known.pitch(), game.id()));
        }
        player.teleport(spot(world, game.layout(), seat));
        player.setFallDistance(0f);
    }

    public boolean hasReturn(UUID player) { return returns.get(player) != null; }

    public String returnGameId(UUID player) {
        ReturnStore.Entry entry = returns.get(player);
        return entry == null ? null : entry.gameId();
    }

    /** Brings the player down again. False if they were not up there. */
    public boolean returnPlayer(Player player) {
        ReturnStore.Entry entry = returns.get(player.getUniqueId());
        if (entry == null) return false;
        returns.remove(player.getUniqueId());
        World world = Bukkit.getWorld(entry.world());
        if (world == null) world = Bukkit.getWorlds().get(0);
        Location back = new Location(world, entry.x(), entry.y(), entry.z(), entry.yaw(), entry.pitch());
        player.setFallDistance(0f);
        player.teleport(back);
        return true;
    }

    /** Brings everybody who is online and was taken up for this game back down. */
    public void returnAll(ChessGame game) {
        for (Map.Entry<UUID, ReturnStore.Entry> entry : returns.all().entrySet()) {
            if (!game.id().equals(entry.getValue().gameId())) continue;
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) returnPlayer(player);
        }
    }

    /** Forgets where a player came from, without teleporting. */
    public void discard(UUID player) { returns.remove(player); }

    // ---- protection -----------------------------------------------------------

    public boolean contains(Location at) {
        if (at.getWorld() == null) return false;
        for (ChessGame game : games.get()) {
            if (game.arena() && game.world().equals(at.getWorld().getName())
                    && ArenaGeometry.bounds(game.layout()).contains(at.getBlockX(), at.getBlockY(), at.getBlockZ())) return true;
        }
        return false;
    }

    public boolean isProtected(Block block) { return contains(block.getLocation()); }

    /** True for players brought up by the plugin, who must not take fall damage. */
    public boolean isGuest(UUID player) { return returns.get(player) != null; }

    /** Catches players who fell off and players whose game is gone. Runs a few times a second. */
    public void tick() {
        List<UUID> ids = new ArrayList<>(returns.all().keySet());
        for (UUID id : ids) {
            Player player = Bukkit.getPlayer(id);
            if (player == null) continue;
            ReturnStore.Entry entry = returns.get(id);
            if (entry == null) continue;
            ChessGame game = byId.apply(entry.gameId());
            if (game == null || !game.arena()) {
                returnPlayer(player);
            } else if (player.getLocation().getY() < game.layout().y() - ArenaGeometry.UNDER_LAYERS - 2) {
                World world = Bukkit.getWorld(game.world());
                if (world != null) {
                    player.teleport(spot(world, game.layout(), Seat.SPECTATOR));
                    player.setFallDistance(0f);
                }
            }
        }
    }
}
