package com.teamranks.listener;

import com.teamranks.core.ChestPos;
import com.teamranks.service.ChestClaimService;
import com.teamranks.service.CombatService;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.TNTPrimeEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerInteractEvent;

import java.util.UUID;

/**
 * Tracks player-caused hazards:
 *   - Placed lava & fire (and inherits owner when lava flows or fire spreads)
 *   - Lit TNT, end crystals, respawn anchors, and bed explosions
 */
public final class HazardListener implements Listener {

    private final CombatService combat;

    public HazardListener(CombatService combat) {
        this.combat = combat;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (event.getBucket() == Material.LAVA_BUCKET) {
            Block target = event.getBlock();
            combat.recordBlockHazard(ChestClaimService.toPos(target), event.getPlayer().getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockIgnite(BlockIgniteEvent event) {
        Player p = event.getPlayer();
        if (p != null) {
            combat.recordBlockHazard(ChestClaimService.toPos(event.getBlock()), p.getUniqueId());
        } else if (event.getIgnitingBlock() != null) {
            combat.propagateBlockHazard(
                    ChestClaimService.toPos(event.getIgnitingBlock()),
                    ChestClaimService.toPos(event.getBlock())
            );
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLavaFlow(BlockFromToEvent event) {
        Material type = event.getBlock().getType();
        if (type == Material.LAVA) {
            combat.propagateBlockHazard(
                    ChestClaimService.toPos(event.getBlock()),
                    ChestClaimService.toPos(event.getToBlock())
            );
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFireSpread(BlockSpreadEvent event) {
        if (event.getNewState().getType() == Material.FIRE || event.getNewState().getType() == Material.SOUL_FIRE) {
            combat.propagateBlockHazard(
                    ChestClaimService.toPos(event.getSource()),
                    ChestClaimService.toPos(event.getBlock())
            );
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        combat.clearBlockHazard(ChestClaimService.toPos(event.getBlock()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTntPrime(TNTPrimeEvent event) {
        Entity priming = event.getPrimingEntity();
        UUID owner = priming == null ? null : TeamPvpListener.resolvePlayerAttacker(priming);
        if (owner != null) {
            combat.recordBlockHazard(ChestClaimService.toPos(event.getBlock()), owner);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTntSpawn(EntitySpawnEvent event) {
        if (event.getEntity() instanceof TNTPrimed tnt) {
            Entity source = tnt.getSource();
            UUID owner = source == null ? null : TeamPvpListener.resolvePlayerAttacker(source);
            if (owner != null) {
                combat.recordEntityHazard(tnt.getUniqueId(), owner);
            } else {
                ChestPos pos = ChestClaimService.toPos(tnt.getLocation().getBlock());
                UUID blockOwner = combat.getBlockHazardOwner(pos);
                if (blockOwner != null) {
                    combat.recordEntityHazard(tnt.getUniqueId(), blockOwner);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCrystalHit(EntityDamageByEntityEvent event) {
        if (event.getEntity() instanceof EnderCrystal crystal) {
            UUID attacker = TeamPvpListener.resolvePlayerAttacker(event.getDamager());
            if (attacker != null) {
                combat.recordEntityHazard(crystal.getUniqueId(), attacker);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAnchorOrBedInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }
        Material type = block.getType();
        if (type == Material.RESPAWN_ANCHOR || Tag.BEDS.isTagged(type)) {
            combat.recordBlockHazard(ChestClaimService.toPos(block), event.getPlayer().getUniqueId());
        }
    }
}
