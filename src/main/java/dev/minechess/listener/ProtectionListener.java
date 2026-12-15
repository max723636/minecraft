package dev.minechess.listener;

import dev.minechess.render.BoardRenderer;
import org.bukkit.block.Block;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;

/** Keeps boards from being dug up, built over, blown up or flooded. */
public final class ProtectionListener implements Listener {
    private final BoardRenderer renderer;

    public ProtectionListener(BoardRenderer renderer) { this.renderer = renderer; }

    private void protect(Cancellable event, Block block) {
        if (renderer.isProtected(block)) event.setCancelled(true);
    }

    @EventHandler public void onBreak(BlockBreakEvent event) { protect(event, event.getBlock()); }
    @EventHandler public void onPlace(BlockPlaceEvent event) { protect(event, event.getBlock()); }
    @EventHandler public void onBucket(PlayerBucketEmptyEvent event) { protect(event, event.getBlock()); }
    @EventHandler public void onFlow(BlockFromToEvent event) { protect(event, event.getToBlock()); }
    @EventHandler public void onEntityChange(EntityChangeBlockEvent event) { protect(event, event.getBlock()); }

    @EventHandler public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(renderer::isProtected);
    }

    @EventHandler public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(renderer::isProtected);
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
}
