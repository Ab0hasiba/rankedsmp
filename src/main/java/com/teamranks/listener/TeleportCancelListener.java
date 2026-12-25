package com.teamranks.listener;

import com.teamranks.service.TeleportService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Cancels pending home/warp teleport warm-ups if the player takes damage or logs out.
 */
public final class TeleportCancelListener implements Listener {

    private final TeleportService teleports;

    public TeleportCancelListener(TeleportService teleports) {
        this.teleports = teleports;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) {
            teleports.cancelOnHit(player.getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        teleports.cancelSilent(event.getPlayer().getUniqueId());
    }
}
