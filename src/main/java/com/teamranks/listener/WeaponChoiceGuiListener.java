package com.teamranks.listener;

import com.teamranks.service.WeaponChoiceGuiService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

/**
 * Prevents item movement inside the /tr weapon picker GUI and delegates clicks.
 */
public final class WeaponChoiceGuiListener implements Listener {

    private final WeaponChoiceGuiService picker;

    public WeaponChoiceGuiListener(WeaponChoiceGuiService picker) {
        this.picker = picker;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof WeaponChoiceGuiService.PickerHolder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int rawSlot = event.getRawSlot();
        if (rawSlot < 0 || rawSlot >= top.getSize()) {
            return;
        }
        picker.handleClick(player, rawSlot);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof WeaponChoiceGuiService.PickerHolder) {
            event.setCancelled(true);
        }
    }
}
