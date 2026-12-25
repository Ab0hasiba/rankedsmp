package com.teamranks.listener;

import com.teamranks.service.ChestClaimService;
import com.teamranks.service.CombatService;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;

import java.util.UUID;

/**
 * Tags players on enemy hits (melee, projectile, owned pet) and player-caused hazards
 * (lava, fire, TNT, end crystal, respawn anchor, bed). Self/teammate hazards never clear tags.
 */
public final class DamageListener implements Listener {

    private final CombatService combat;

    public DamageListener(CombatService combat) {
        this.combat = combat;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        // Direct player, projectile, or owned pet
        UUID attacker = TeamPvpListener.resolvePlayerAttacker(event.getDamager());
        if (attacker != null) {
            combat.recordEnemyHit(victim.getUniqueId(), attacker);
            return;
        }
        // Explosive entity hazard (TNT, end crystal)
        UUID hazardOwner = combat.getEntityHazardOwner(event.getDamager().getUniqueId());
        if (hazardOwner != null) {
            combat.recordHazardDamage(victim.getUniqueId(), hazardOwner);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamageByBlock(EntityDamageByBlockEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        Block damager = event.getDamager();
        if (damager != null) {
            UUID owner = combat.getBlockHazardOwner(ChestClaimService.toPos(damager));
            if (owner != null) {
                combat.recordHazardDamage(victim.getUniqueId(), owner);
                return;
            }
        }
        // Check block at victim's feet/body for lava/fire/bed/anchor credit
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.LAVA
                || cause == EntityDamageEvent.DamageCause.FIRE
                || cause == EntityDamageEvent.DamageCause.FIRE_TICK
                || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) {
            UUID owner = combat.getBlockHazardOwner(ChestClaimService.toPos(victim.getLocation().getBlock()));
            if (owner != null) {
                combat.recordHazardDamage(victim.getUniqueId(), owner);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGenericDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        if (event.getCause() == EntityDamageEvent.DamageCause.LAVA
                || event.getCause() == EntityDamageEvent.DamageCause.FIRE) {
            UUID owner = combat.getBlockHazardOwner(ChestClaimService.toPos(victim.getLocation().getBlock()));
            if (owner != null) {
                combat.recordHazardDamage(victim.getUniqueId(), owner);
            }
        }
    }
}
