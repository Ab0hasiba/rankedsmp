package com.teamranks.storage;

import com.teamranks.core.CooldownTracker;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Serializes and loads per-player rejoin cooldowns in cooldowns.yml.
 */
public final class CooldownDataStore {

    private final Path file;
    private final Logger logger;

    public CooldownDataStore(Path dataFolder, Logger logger) {
        this.file = dataFolder.resolve("cooldowns.yml");
        this.logger = logger;
    }

    public Path getFile() {
        return file;
    }

    public void loadInto(CooldownTracker tracker, long nowMillis) {
        YamlConfiguration yaml = YamlFileStore.load(file);
        ConfigurationSection section = yaml.getConfigurationSection("rejoin");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            long expiry = section.getLong(key, 0L);
            if (expiry <= nowMillis) {
                continue;
            }
            try {
                tracker.setExpiry(UUID.fromString(key), expiry);
            } catch (IllegalArgumentException e) {
                logger.warning("Skipping invalid cooldown UUID '" + key + "'");
            }
        }
    }

    public String serializeSnapshot(CooldownTracker tracker, long nowMillis) {
        YamlConfiguration yaml = new YamlConfiguration();
        Map<UUID, Long> snapshot = tracker.snapshot(nowMillis);
        for (Map.Entry<UUID, Long> entry : snapshot.entrySet()) {
            yaml.set("rejoin." + entry.getKey(), entry.getValue());
        }
        return yaml.saveToString();
    }
}
