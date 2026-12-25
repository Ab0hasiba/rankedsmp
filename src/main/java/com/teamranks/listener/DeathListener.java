package com.teamranks.listener;

import com.teamranks.service.CombatService;
import com.teamranks.service.ModeService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;

/**
 * Credits deaths (including combat-log deaths on quit) to the last combat-tag attacker
 * and delegates scoring/wipe logic to ModeService.
 */
public final class DeathListener implements Listener {

    private final CombatService combat;
    private final ModeService modes;

    public DeathListener(CombatService combat, ModeService modes) {
        this.combat = combat;
        this.modes = modes;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        UUID victimId = victim.getUniqueId();
        UUID killerId = combat.resolveCreditedKiller(victim);
        combat.clearTag(victimId);
        modes.handlePlayerDeath(victimId, killerId);
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (combat.isTagged(id)) {
            // Combat logging kills the player (PlayerDeathEvent will handle scoring/tag clear)
            player.setHealth(0.0);
        } else {
            // Hook for Wipe mode: required defender logging out during an open attempt
            modes.handleDefenderLogout(id);
        }
    }
}
