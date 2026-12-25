package com.teamranks.service;

import com.teamranks.config.Messages;
import com.teamranks.config.PluginConfig;
import com.teamranks.storage.StorageDataStore;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Manages per-player ranked extra storage (/tr storage).
 * If allowed slots shrink, items in slots >= allowedSlots stay accessible take-only
 * and are never deleted. Empty locked slots display a tagged placeholder pane.
 */
public final class StorageService {

    public record StorageHolder(UUID playerId, int allowedSlots, int guiSize) implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private final NamespacedKey placeholderKey;
    private final StorageDataStore store;
    private final AsyncSaveQueue saveQueue;
    private final BuffService buffs;
    private volatile PluginConfig config;
    private Messages messages;

    private final Map<UUID, ItemStack[]> playerStorage = new HashMap<>();
    private final Map<UUID, Inventory> openViews = new HashMap<>();

    public StorageService(
            Plugin plugin,
            StorageDataStore store,
            AsyncSaveQueue saveQueue,
            BuffService buffs,
            PluginConfig config,
            Messages messages
    ) {
        this.placeholderKey = new NamespacedKey(plugin, "locked_storage_slot");
        this.store = store;
        this.saveQueue = saveQueue;
        this.buffs = buffs;
        this.config = config;
        this.messages = messages;
    }

    public void setConfig(PluginConfig config, Messages messages) {
        this.config = config;
        this.messages = messages;
    }

    public void loadAll() {
        playerStorage.clear();
        playerStorage.putAll(store.load());
    }

    public void open(Player player) {
        UUID id = player.getUniqueId();
        ItemStack[] stored = playerStorage.computeIfAbsent(id, k -> new ItemStack[StorageDataStore.MAX_SLOTS]);
        int allowed = Math.max(0, Math.min(StorageDataStore.MAX_SLOTS, buffs.getAllowedExtraSlots(id)));

        int highestOccupied = -1;
        for (int i = 0; i < StorageDataStore.MAX_SLOTS; i++) {
            if (stored[i] != null && !stored[i].getType().isAir()) {
                highestOccupied = i;
            }
        }
        int needed = Math.max(allowed, highestOccupied + 1);
        if (needed <= 0) {
            player.sendMessage(messages.raw("<red>You do not have any extra storage slots at your current rank.</red>"));
            return;
        }
        int guiSize = Math.min(StorageDataStore.MAX_SLOTS, ((needed + 8) / 9) * 9);
        StorageHolder holder = new StorageHolder(id, allowed, guiSize);
        Inventory inv = Bukkit.createInventory(holder, guiSize, messages.parse(config.storageGuiTitle()));

        for (int i = 0; i < guiSize; i++) {
            ItemStack item = stored[i];
            if (item != null && !item.getType().isAir()) {
                inv.setItem(i, item.clone());
            } else if (i >= allowed) {
                inv.setItem(i, createPlaceholder());
            }
        }
        openViews.put(id, inv);
        player.openInventory(inv);
    }

    public void commitAndClose(UUID playerId, Inventory inv) {
        openViews.remove(playerId);
        if (inv == null || !(inv.getHolder() instanceof StorageHolder holder)) {
            return;
        }
        ItemStack[] stored = playerStorage.computeIfAbsent(playerId, k -> new ItemStack[StorageDataStore.MAX_SLOTS]);
        int limit = Math.min(holder.guiSize(), StorageDataStore.MAX_SLOTS);
        for (int i = 0; i < limit; i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || item.getType().isAir() || isPlaceholder(item)) {
                stored[i] = null;
            } else {
                stored[i] = item.clone();
            }
        }
        saveAsync();
    }

    public void saveAsync() {
        saveQueue.enqueue(store.getFile(), store.serializeSnapshot(snapshot()));
    }

    public void saveNow() {
        // Flush any currently open storage views before writing
        for (Map.Entry<UUID, Inventory> entry : new HashMap<>(openViews).entrySet()) {
            commitAndClose(entry.getKey(), entry.getValue());
        }
        saveQueue.writeNow(store.getFile(), store.serializeSnapshot(snapshot()));
    }

    public boolean isPlaceholder(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(placeholderKey, PersistentDataType.BYTE);
    }

    public ItemStack createPlaceholder() {
        ItemStack pane = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(messages.parse("<red>Locked Slot (Take Only)</red>"));
            meta.getPersistentDataContainer().set(placeholderKey, PersistentDataType.BYTE, (byte) 1);
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private Map<UUID, ItemStack[]> snapshot() {
        Map<UUID, ItemStack[]> copy = new HashMap<>(playerStorage.size());
        for (Map.Entry<UUID, ItemStack[]> entry : playerStorage.entrySet()) {
            ItemStack[] raw = entry.getValue();
            ItemStack[] clone = new ItemStack[StorageDataStore.MAX_SLOTS];
            for (int i = 0; i < StorageDataStore.MAX_SLOTS && i < raw.length; i++) {
                if (raw[i] != null && !raw[i].getType().isAir()) {
                    clone[i] = raw[i].clone();
                }
            }
            copy.put(entry.getKey(), clone);
        }
        return copy;
    }
}
