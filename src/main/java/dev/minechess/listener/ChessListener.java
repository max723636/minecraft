package dev.minechess.listener;

import dev.minechess.MineChessPlugin;
import dev.minechess.chess.ChessGame;
import dev.minechess.chess.ChessManager;
import dev.minechess.gui.ChessGui;
import dev.minechess.render.BoardRenderer;
import dev.minechess.text.Msg;
import io.papermc.paper.event.player.PlayerArmSwingEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.util.RayTraceResult;

/** Input from the 3D board and the inventory view. */
public final class ChessListener implements Listener {
    private static final long CLICK_GAP_MILLIS = 250;
    private static final double LEFT_CLICK_REACH = 20;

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

    /** A left click reaches squares that are too far away for a right click. */
    @EventHandler public void onSwing(PlayerArmSwingEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        ChessGame game = games.gameOf(player.getUniqueId());
        if (game == null) return;
        Location eye = player.getEyeLocation();
        RayTraceResult ray = player.getWorld().rayTrace(eye, eye.getDirection(), LEFT_CLICK_REACH,
            FluidCollisionMode.NEVER, true, 0.0, entity -> renderer.hit(entity) != null);
        if (ray == null) return;
        BoardRenderer.Hit hit = null;
        if (ray.getHitEntity() != null) hit = renderer.hit(ray.getHitEntity());
        else if (ray.getHitBlock() != null) hit = renderer.hit(ray.getHitBlock());
        if (hit != null && hit.gameId().equals(game.id())) boardClick(player, hit);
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
        if (game != null) games.click(player, game, hit.square());
    }

    @EventHandler public void onInventoryClick(InventoryClickEvent event) {
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (!(holder instanceof ChessGui.BoardView) && !(holder instanceof ChessGui.PromotionView)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClick() == ClickType.DOUBLE_CLICK) return;
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;
        if (holder instanceof ChessGui.BoardView view) {
            ChessGame game = games.gameById(view.gameId());
            if (game == null || ChessGui.isClose(slot)) {
                Bukkit.getScheduler().runTask(plugin, () -> player.closeInventory());
            } else if (!ChessGui.scroll(view, slot, game)) {
                String square = ChessGui.squareAt(view, slot);
                if (square != null) games.click(player, game, square);
            }
        } else if (holder instanceof ChessGui.PromotionView view) {
            String move = view.choice(slot);
            if (move == null) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                player.closeInventory();
                games.promote(player, view.gameId(), move);
                ChessGame game = games.gameById(view.gameId());
                if (view.fromBoardView() && game != null) ChessGui.open(player, game);
            });
        }
    }

    @EventHandler public void onInventoryDrag(InventoryDragEvent event) {
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (holder instanceof ChessGui.BoardView || holder instanceof ChessGui.PromotionView) {
            event.setCancelled(true);
        }
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) {
        ChessGame game = games.gameOf(event.getPlayer().getUniqueId());
        if (game != null) {
            Msg.warn(event.getPlayer(), "Deine Partie " + game.id() + " läuft noch. /chess gui öffnet das Brett.");
        }
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        lastClick.remove(event.getPlayer().getUniqueId());
        games.quit(event.getPlayer());
    }

    @EventHandler public void onWorldLoad(WorldLoadEvent event) {
        games.worldLoaded(event.getWorld());
    }
}
