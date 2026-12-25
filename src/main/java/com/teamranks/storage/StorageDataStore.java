package com.teamranks.storage;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Atomic YAML persistence for per-player ranked extra storage (always stores full 54 slots
 * so items in shrunken/locked slots are never deleted).
 */
public final class StorageDataStore {

    public static final int MAX_SLOTS = 54;

    private final Path file;
    private final Logger logger;

    public StorageDataStore(Path dataFolder, Logger logger) {
        this.file = dataFolder.resolve("storage.yml");
        this.logger = logger;
    }

    public Path getFile() {
        return file;
    }

    public Map<UUID, ItemStack[]> load() {
        YamlConfiguration yaml = YamlFileStore.load(file);
        Map<UUID, ItemStack[]> map = new HashMap<>();
        ConfigurationSection sec = yaml.getConfigurationSection("players");
        if (sec == null) {
            return map;
        }
        for (String key : sec.getKeys(false)) {
            UUID playerId;
            try {
                playerId = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
                logger.warning("Skipping invalid storage player UUID: " + key);
                continue;
            }
            ItemStack[] contents = new ItemStack[MAX_SLOTS];
            ConfigurationSection itemsSec = sec.getConfigurationSection(key);
            if (itemsSec != null) {
                for (String slotKey : itemsSec.getKeys(false)) {
                    try {
                        int slot = Integer.parseInt(slotKey);
                        if (slot < 0 || slot >= MAX_SLOTS) continue;
                        String b64 = itemsSec.getString(slotKey);
                        if (b64 != null && !b64.isBlank()) {
                            byte[] bytes = Base64.getDecoder().decode(b64);
                            contents[slot] = ItemStack.deserializeBytes(bytes);
                        }
                    } catch (Exception e) {
                        logger.warning("Failed to decode storage slot " + slotKey + " for player " + key + ": " + e.getMessage());
                    }
                }
            }
            map.put(playerId, contents);
        }
        return map;
    }

    public String serializeSnapshot(Map<UUID, ItemStack[]> data) {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, ItemStack[]> entry : data.entrySet()) {
            String base = "players." + entry.getKey();
            ItemStack[] items = entry.getValue();
            if (items == null) continue;
            for (int i = 0; i < items.length && i < MAX_SLOTS; i++) {
                ItemStack stack = items[i];
                if (stack != null && !stack.getType().isAir()) {
                    String b64 = Base64.getEncoder().encodeToString(stack.serializeAsBytes());
                    yaml.set(base + "." + i, b64);
                }
            }
        }
        return yaml.saveToString();
    }
}
