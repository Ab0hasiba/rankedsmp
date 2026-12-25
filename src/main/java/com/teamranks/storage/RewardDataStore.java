package com.teamranks.storage;

import com.teamranks.core.HoldRewardState;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Atomic YAML persistence for hold reward timers, eligible member snapshots,
 * idempotent paid flags, offline command queues, and /tr claim overflow items.
 */
public final class RewardDataStore {

    public record LoadedRewards(
            Map<UUID, HoldRewardState> timers,
            Map<UUID, List<ItemStack>> claimItems,
            Map<UUID, List<String>> pendingCommands
    ) {
    }

    private final Path file;
    private final Logger logger;

    public RewardDataStore(Path dataFolder, Logger logger) {
        this.file = dataFolder.resolve("rewards-state.yml");
        this.logger = logger;
    }

    public Path getFile() {
        return file;
    }

    public LoadedRewards load() {
        YamlConfiguration yaml = YamlFileStore.load(file);
        Map<UUID, HoldRewardState> timers = new HashMap<>();
        ConfigurationSection tSec = yaml.getConfigurationSection("timers");
        if (tSec != null) {
            for (String key : tSec.getKeys(false)) {
                ConfigurationSection s = tSec.getConfigurationSection(key);
                if (s == null) continue;
                try {
                    UUID teamId = UUID.fromString(key);
                    int rank = s.getInt("rank", 0);
                    long endsAt = s.getLong("ends-at", 0L);
                    long pausedRem = s.getLong("paused-remaining", 0L);
                    boolean paused = s.getBoolean("paused", false);
                    boolean paid = s.getBoolean("paid", false);
                    Set<UUID> eligible = new HashSet<>();
                    for (String m : s.getStringList("eligible")) {
                        eligible.add(UUID.fromString(m));
                    }
                    timers.put(teamId, new HoldRewardState(teamId, rank, endsAt, pausedRem, paused, paid, eligible));
                } catch (IllegalArgumentException e) {
                    logger.warning("Skipping invalid hold reward timer: " + key);
                }
            }
        }

        Map<UUID, List<ItemStack>> claimItems = new HashMap<>();
        ConfigurationSection cSec = yaml.getConfigurationSection("claims");
        if (cSec != null) {
            for (String key : cSec.getKeys(false)) {
                try {
                    UUID playerId = UUID.fromString(key);
                    List<ItemStack> items = new ArrayList<>();
                    for (String b64 : cSec.getStringList(key)) {
                        try {
                            items.add(ItemStack.deserializeBytes(Base64.getDecoder().decode(b64)));
                        } catch (Exception e) {
                            logger.warning("Skipping invalid claim item for " + key + ": " + e.getMessage());
                        }
                    }
                    if (!items.isEmpty()) {
                        claimItems.put(playerId, items);
                    }
                } catch (IllegalArgumentException e) {
                    logger.warning("Skipping invalid claim player UUID: " + key);
                }
            }
        }

        Map<UUID, List<String>> pendingCommands = new HashMap<>();
        ConfigurationSection cmdSec = yaml.getConfigurationSection("pending-commands");
        if (cmdSec != null) {
            for (String key : cmdSec.getKeys(false)) {
                try {
                    UUID playerId = UUID.fromString(key);
                    List<String> cmds = new ArrayList<>(cmdSec.getStringList(key));
                    if (!cmds.isEmpty()) {
                        pendingCommands.put(playerId, cmds);
                    }
                } catch (IllegalArgumentException e) {
                    logger.warning("Skipping invalid pending-commands UUID: " + key);
                }
            }
        }

        return new LoadedRewards(timers, claimItems, pendingCommands);
    }

    public String serializeSnapshot(
            Map<UUID, HoldRewardState> timers,
            Map<UUID, List<ItemStack>> claimItems,
            Map<UUID, List<String>> pendingCommands
    ) {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, HoldRewardState> entry : timers.entrySet()) {
            HoldRewardState state = entry.getValue();
            String base = "timers." + entry.getKey();
            yaml.set(base + ".rank", state.getRank());
            yaml.set(base + ".ends-at", state.getEndsAtMillis());
            yaml.set(base + ".paused-remaining", state.getPausedRemainingMillis());
            yaml.set(base + ".paused", state.isPaused());
            yaml.set(base + ".paid", state.isPaid());
            List<String> eligible = new ArrayList<>(state.getEligibleMembers().size());
            for (UUID m : state.getEligibleMembers()) {
                eligible.add(m.toString());
            }
            yaml.set(base + ".eligible", eligible);
        }

        for (Map.Entry<UUID, List<ItemStack>> entry : claimItems.entrySet()) {
            List<ItemStack> items = entry.getValue();
            if (items == null || items.isEmpty()) continue;
            List<String> encoded = new ArrayList<>(items.size());
            for (ItemStack item : items) {
                if (item != null && !item.getType().isAir()) {
                    encoded.add(Base64.getEncoder().encodeToString(item.serializeAsBytes()));
                }
            }
            if (!encoded.isEmpty()) {
                yaml.set("claims." + entry.getKey(), encoded);
            }
        }

        for (Map.Entry<UUID, List<String>> entry : pendingCommands.entrySet()) {
            if (entry.getValue() != null && !entry.getValue().isEmpty()) {
                yaml.set("pending-commands." + entry.getKey(), entry.getValue());
            }
        }

        return yaml.saveToString();
    }
}
