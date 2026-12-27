package com.teamranks.listener;

import com.teamranks.service.AdminGuiService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

/**
 * Cancels all item movement inside /tr admin gui and routes clicks to AdminGuiService.
 */
public final class AdminGuiListener implements Listener {

    private final AdminGuiService gui;

    public AdminGuiListener(AdminGuiService gui) {
        this.gui = gui;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof AdminGuiService.AdminGuiHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!player.hasPermission("teamranks.admin")) {
            player.closeInventory();
            return;
        }
        int rawSlot = event.getRawSlot();
        if (rawSlot < 0 || rawSlot >= top.getSize()) {
            return;
        }
        gui.handleClick(player, holder, rawSlot, event.getClick());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof AdminGuiService.AdminGuiHolder) {
            event.setCancelled(true);
        }
    }
}
