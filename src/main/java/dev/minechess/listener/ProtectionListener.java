package dev.minechess.listener;

import dev.minechess.arena.ArenaService;
import dev.minechess.render.BoardRenderer;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;

/** Keeps boards and platforms from being dug up, built over, blown up or flooded, and guests from falling. */
public final class ProtectionListener implements Listener {
    private final BoardRenderer renderer;
    private final ArenaService arena;

    public ProtectionListener(BoardRenderer renderer, ArenaService arena) {
        this.renderer = renderer;
        this.arena = arena;
    }

    private boolean guarded(Block block) { return renderer.isProtected(block) || arena.isProtected(block); }

    private void protect(Cancellable event, Block block) {
        if (guarded(block)) event.setCancelled(true);
    }

    @EventHandler public void onBreak(BlockBreakEvent event) { protect(event, event.getBlock()); }
    @EventHandler public void onPlace(BlockPlaceEvent event) { protect(event, event.getBlock()); }
    @EventHandler public void onBucket(PlayerBucketEmptyEvent event) { protect(event, event.getBlock()); }
    @EventHandler public void onFlow(BlockFromToEvent event) { protect(event, event.getToBlock()); }
    @EventHandler public void onEntityChange(EntityChangeBlockEvent event) { protect(event, event.getBlock()); }
    @EventHandler public void onIgnite(BlockIgniteEvent event) { protect(event, event.getBlock()); }
    @EventHandler public void onBurn(BlockBurnEvent event) { protect(event, event.getBlock()); }

    @EventHandler public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::guarded);
    }

    @EventHandler public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::guarded);
    }

    @EventHandler public void onPistonExtend(BlockPistonExtendEvent event) {
        protect(event, event.getBlock().getRelative(event.getDirection()));
        for (Block block : event.getBlocks()) {
            protect(event, block);
            protect(event, block.getRelative(event.getDirection()));
        }
    }

    @EventHandler public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block block : event.getBlocks()) protect(event, block);
    }

    /** Nobody should be hurt by the fall back onto the platform. */
    @EventHandler public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && arena.isGuest(player.getUniqueId())
                && event.getCause() == EntityDamageEvent.DamageCause.FALL) {
            event.setCancelled(true);
        }
    }

    @EventHandler public void onSpawn(CreatureSpawnEvent event) {
        if (arena.contains(event.getLocation())) event.setCancelled(true);
    }
}
