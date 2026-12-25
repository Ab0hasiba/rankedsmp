package com.teamranks.storage;

import com.teamranks.core.ChestPos;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Atomic YAML persistence for claimed chest coordinates in claims.yml.
 */
public final class ChestClaimDataStore {

    private final Path file;
    private final Logger logger;

    public ChestClaimDataStore(Path dataFolder, Logger logger) {
        this.file = dataFolder.resolve("claims.yml");
        this.logger = logger;
    }

    public Path getFile() {
        return file;
    }

    public Map<ChestPos, UUID> load() {
        YamlConfiguration yaml = YamlFileStore.load(file);
        Map<ChestPos, UUID> map = new HashMap<>();
        ConfigurationSection sec = yaml.getConfigurationSection("claims");
        if (sec == null) {
            return map;
        }
        for (String key : sec.getKeys(false)) {
            ChestPos pos = ChestPos.parse(key);
            String teamStr = sec.getString(key);
            if (pos == null || teamStr == null) {
                logger.warning("Skipping invalid chest claim entry: " + key);
                continue;
            }
            try {
                map.put(pos, UUID.fromString(teamStr));
            } catch (IllegalArgumentException e) {
                logger.warning("Skipping invalid team UUID for chest claim " + key);
            }
        }
        return map;
    }

    public String serializeSnapshot(Map<ChestPos, UUID> claims) {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<ChestPos, UUID> entry : claims.entrySet()) {
            yaml.set("claims." + entry.getKey().serialize(), entry.getValue().toString());
        }
        return yaml.saveToString();
    }
}
