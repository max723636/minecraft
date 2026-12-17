package dev.minechess.listener;

import dev.minechess.MineChessPlugin;
import dev.minechess.chess.ChessGame;
import dev.minechess.chess.ChessManager;
import dev.minechess.render.BoardRenderer;
import dev.minechess.text.Msg;
import io.papermc.paper.event.player.PlayerArmSwingEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.RayTraceResult;

/** Input from the 3D board: clicks on pieces, squares, buttons and the promotion choice. */
public final class ChessListener implements Listener {
    private static final long CLICK_GAP_MILLIS = 250;
    private static final double LEFT_CLICK_REACH = 40;

    private final MineChessPlugin plugin;
    private final ChessManager games;
    private final BoardRenderer renderer;
    private final Map<UUID, Long> lastClick = new HashMap<>();

    public ChessListener(MineChessPlugin plugin, ChessManager games, BoardRenderer renderer) {
        this.plugin = plugin;
        this.games = games;
        this.renderer = renderer;
    }

    @EventHandler public void onEntityClick(PlayerInteractAtEntityEvent event) {
        BoardRenderer.Hit hit = renderer.hit(event.getRightClicked());
        if (hit == null) return;
        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND) boardClick(event.getPlayer(), hit);
    }

    @EventHandler public void onBlockClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        BoardRenderer.Hit hit = renderer.hit(event.getClickedBlock());
        if (hit == null) return;
        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND) boardClick(event.getPlayer(), hit);
    }

    /** A left click reaches squares and buttons that are too far away for a right click. */
    @EventHandler public void onSwing(PlayerArmSwingEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        if (!games.anyBoard()) return;
        Location eye = player.getEyeLocation();
        RayTraceResult ray = player.getWorld().rayTrace(eye, eye.getDirection(), LEFT_CLICK_REACH,
            FluidCollisionMode.NEVER, true, 0.0, entity -> renderer.hit(entity) != null);
        if (ray == null) return;
        BoardRenderer.Hit hit = null;
        if (ray.getHitEntity() != null) hit = renderer.hit(ray.getHitEntity());
        else if (ray.getHitBlock() != null) hit = renderer.hit(ray.getHitBlock());
        if (hit != null) boardClick(player, hit);
    }

    private void boardClick(Player player, BoardRenderer.Hit hit) {
        // One mouse click can arrive as an interaction and as an arm swing.
        long now = System.nanoTime() / 1_000_000;
        Long previous = lastClick.put(player.getUniqueId(), now);
        if (previous != null && now - previous < CLICK_GAP_MILLIS) return;
        if (!player.hasPermission("minechess.play")) {
            Msg.error(player, "Keine Berechtigung.");
            return;
        }
        ChessGame game = games.gameById(hit.gameId());
        if (game != null) games.handle(player, game, hit.target());
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) {
        games.joined(event.getPlayer());
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        lastClick.remove(event.getPlayer().getUniqueId());
        games.quit(event.getPlayer());
    }

    @EventHandler public void onWorldLoad(WorldLoadEvent event) {
        games.worldLoaded(event.getWorld());
    }
}
