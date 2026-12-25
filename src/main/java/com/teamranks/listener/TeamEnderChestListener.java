package com.teamranks.listener;

import com.teamranks.service.TeamEnderChestService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;

/**
 * Persists shared team ender chests atomically whenever a player closes one.
 */
public final class TeamEnderChestListener implements Listener {

    private final TeamEnderChestService echests;

    public TeamEnderChestListener(TeamEnderChestService echests) {
        this.echests = echests;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof TeamEnderChestService.TeamEchestHolder) {
            echests.saveAsync();
        }
    }
}
