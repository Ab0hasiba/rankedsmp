package com.teamranks.listener;

import com.teamranks.service.StorageService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * Enforces take-only rules for locked/shrunken slots in /tr storage and saves changes atomically.
 */
public final class StorageListener implements Listener {

    private final Plugin plugin;
    private final StorageService storage;

    public StorageListener(Plugin plugin, StorageService storage) {
        this.plugin = plugin;
        this.storage = storage;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof StorageService.StorageHolder holder)) {
            return;
        }
        int rawSlot = event.getRawSlot();
        int topSize = top.getSize();
        int allowed = holder.allowedSlots();

        // Click in bottom inventory (player's own)
        if (rawSlot >= topSize || rawSlot < 0) {
            if (event.isShiftClick()) {
                // Cancel default shift-click so items never get shoved into a locked slot
                event.setCancelled(true);
                ItemStack moving = event.getCurrentItem();
                if (moving == null || moving.getType().isAir()) return;
                ItemStack leftover = insertIntoUnlocked(top, allowed, moving.clone());
                event.setCurrentItem(leftover);
            }
            return;
        }

        // Click in top inventory
        if (rawSlot < allowed) {
            return; // Normal unlocked slot
        }

        // Locked slot (rawSlot >= allowed)
        ItemStack current = event.getCurrentItem();
        if (storage.isPlaceholder(current)) {
            event.setCancelled(true);
            return;
        }

        // Block any action that places or swaps an item into a locked slot
        ClickType click = event.getClick();
        if (click == ClickType.NUMBER_KEY || click == ClickType.SWAP_OFFHAND || click == ClickType.DOUBLE_CLICK) {
            event.setCancelled(true);
            return;
        }
        ItemStack cursor = event.getCursor();
        boolean hasCursorItem = cursor != null && !cursor.getType().isAir();
        if (hasCursorItem) {
            event.setCancelled(true);
            return;
        }
        if (current == null || current.getType().isAir()) {
            event.setCancelled(true);
            return;
        }

        // Real item in a locked slot with empty cursor -> allow taking out, then replace with placeholder next tick
        int slotIndex = rawSlot;
        Bukkit.getScheduler().runTask(plugin, () -> {
            ItemStack after = top.getItem(slotIndex);
            if (after == null || after.getType().isAir()) {
                top.setItem(slotIndex, storage.createPlaceholder());
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof StorageService.StorageHolder holder)) {
            return;
        }
        int allowed = holder.allowedSlots();
        int topSize = top.getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot >= allowed && rawSlot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        Inventory top = event.getInventory();
        if (top.getHolder() instanceof StorageService.StorageHolder holder) {
            storage.commitAndClose(holder.playerId(), top);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        Inventory top = p.getOpenInventory().getTopInventory();
        if (top.getHolder() instanceof StorageService.StorageHolder holder) {
            storage.commitAndClose(holder.playerId(), top);
        }
    }

    private static ItemStack insertIntoUnlocked(Inventory top, int allowed, ItemStack toInsert) {
        // First pass: merge with existing matching stacks in unlocked slots
        for (int i = 0; i < allowed && toInsert.getAmount() > 0; i++) {
            ItemStack existing = top.getItem(i);
            if (existing != null && !existing.getType().isAir() && existing.isSimilar(toInsert)) {
                int space = existing.getMaxStackSize() - existing.getAmount();
                if (space > 0) {
                    int move = Math.min(space, toInsert.getAmount());
                    existing.setAmount(existing.getAmount() + move);
                    toInsert.setAmount(toInsert.getAmount() - move);
                }
            }
        }
        // Second pass: place into empty unlocked slots
        for (int i = 0; i < allowed && toInsert.getAmount() > 0; i++) {
            ItemStack existing = top.getItem(i);
            if (existing == null || existing.getType().isAir()) {
                top.setItem(i, toInsert.clone());
                toInsert.setAmount(0);
            }
        }
        return toInsert.getAmount() <= 0 ? null : toInsert;
    }
}
