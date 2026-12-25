package com.teamranks.service;

import com.teamranks.config.Messages;
import com.teamranks.config.PluginConfig;
import com.teamranks.storage.EnderChestDataStore;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Manages shared 27-slot team ender chests (separate from per-player ranked /tr storage).
 * All teammates open the exact same live Inventory instance to prevent duplication.
 */
public final class TeamEnderChestService {

    public record TeamEchestHolder(UUID teamId) implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private final EnderChestDataStore store;
    private final AsyncSaveQueue saveQueue;
    private volatile PluginConfig config;
    private Messages messages;

    private final Map<UUID, Inventory> liveInventories = new HashMap<>();

    public TeamEnderChestService(
            EnderChestDataStore store,
            AsyncSaveQueue saveQueue,
            PluginConfig config,
            Messages messages
    ) {
        this.store = store;
        this.saveQueue = saveQueue;
        this.config = config;
        this.messages = messages;
    }

    public void setConfig(PluginConfig config, Messages messages) {
        this.config = config;
        this.messages = messages;
    }

    public void loadAll() {
        liveInventories.clear();
        Map<UUID, ItemStack[]> loaded = store.load();
        for (Map.Entry<UUID, ItemStack[]> entry : loaded.entrySet()) {
            Inventory inv = createInventory(entry.getKey());
            inv.setContents(entry.getValue());
            liveInventories.put(entry.getKey(), inv);
        }
    }

    public void open(Player player, UUID teamId) {
        Inventory inv = liveInventories.computeIfAbsent(teamId, this::createInventory);
        player.openInventory(inv);
    }

    public void saveAsync() {
        saveQueue.enqueue(store.getFile(), store.serializeSnapshot(snapshot()));
    }

    public void saveNow() {
        saveQueue.writeNow(store.getFile(), store.serializeSnapshot(snapshot()));
    }

    /**
     * Closes all viewers of a team's ender chest, removes it, and returns its items for disband payout.
     */
    public List<ItemStack> removeAndDrain(UUID teamId) {
        Inventory inv = liveInventories.remove(teamId);
        if (inv == null) {
            return List.of();
        }
        List<ItemStack> items = EnderChestDataStore.nonEmptyItems(inv.getContents());
        inv.clear();
        for (var viewer : new ArrayList<>(inv.getViewers())) {
            viewer.closeInventory();
        }
        saveAsync();
        return items;
    }

    private Inventory createInventory(UUID teamId) {
        return Bukkit.createInventory(
                new TeamEchestHolder(teamId),
                EnderChestDataStore.ECHEST_SIZE,
                messages.parse(config.echestGuiTitle())
        );
    }

    private Map<UUID, ItemStack[]> snapshot() {
        Map<UUID, ItemStack[]> snap = new HashMap<>(liveInventories.size());
        for (Map.Entry<UUID, Inventory> entry : liveInventories.entrySet()) {
            ItemStack[] raw = entry.getValue().getContents();
            ItemStack[] copy = new ItemStack[raw.length];
            for (int i = 0; i < raw.length; i++) {
                if (raw[i] != null && !raw[i].getType().isAir()) {
                    copy[i] = raw[i].clone();
                }
            }
            snap.put(entry.getKey(), copy);
        }
        return snap;
    }
}
