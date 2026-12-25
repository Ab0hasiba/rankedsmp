package com.teamranks.storage;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Atomic YAML persistence for shared team ender chests in echests.yml.
 * Uses Paper's public ItemStack byte serialization (Base64 encoded) for cross-version stability.
 */
public final class EnderChestDataStore {

    public static final int ECHEST_SIZE = 27;

    private final Path file;
    private final Logger logger;

    public EnderChestDataStore(Path dataFolder, Logger logger) {
        this.file = dataFolder.resolve("echests.yml");
        this.logger = logger;
    }

    public Path getFile() {
        return file;
    }

    public Map<UUID, ItemStack[]> load() {
        YamlConfiguration yaml = YamlFileStore.load(file);
        Map<UUID, ItemStack[]> map = new HashMap<>();
        ConfigurationSection sec = yaml.getConfigurationSection("echests");
        if (sec == null) {
            return map;
        }
        for (String teamKey : sec.getKeys(false)) {
            UUID teamId;
            try {
                teamId = UUID.fromString(teamKey);
            } catch (IllegalArgumentException e) {
                logger.warning("Skipping invalid echest team UUID: " + teamKey);
                continue;
            }
            ItemStack[] contents = new ItemStack[ECHEST_SIZE];
            ConfigurationSection itemsSec = sec.getConfigurationSection(teamKey);
            if (itemsSec != null) {
                for (String slotKey : itemsSec.getKeys(false)) {
                    try {
                        int slot = Integer.parseInt(slotKey);
                        if (slot < 0 || slot >= ECHEST_SIZE) continue;
                        String b64 = itemsSec.getString(slotKey);
                        if (b64 != null && !b64.isBlank()) {
                            byte[] bytes = Base64.getDecoder().decode(b64);
                            contents[slot] = ItemStack.deserializeBytes(bytes);
                        }
                    } catch (Exception e) {
                        logger.warning("Failed to decode echest slot " + slotKey + " for team " + teamKey + ": " + e.getMessage());
                    }
                }
            }
            map.put(teamId, contents);
        }
        return map;
    }

    public String serializeSnapshot(Map<UUID, ItemStack[]> snapshot) {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, ItemStack[]> entry : snapshot.entrySet()) {
            String base = "echests." + entry.getKey();
            ItemStack[] items = entry.getValue();
            if (items == null) continue;
            for (int i = 0; i < items.length && i < ECHEST_SIZE; i++) {
                ItemStack stack = items[i];
                if (stack != null && !stack.getType().isAir()) {
                    String b64 = Base64.getEncoder().encodeToString(stack.serializeAsBytes());
                    yaml.set(base + "." + i, b64);
                }
            }
        }
        return yaml.saveToString();
    }

    public static List<ItemStack> nonEmptyItems(ItemStack[] contents) {
        List<ItemStack> out = new ArrayList<>();
        if (contents == null) return out;
        for (ItemStack item : contents) {
            if (item != null && !item.getType().isAir()) {
                out.add(item.clone());
            }
        }
        return out;
    }
}
