package com.teamranks.config;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Parses and validates rank-keyed hold rewards from rewards.yml.
 */
public final class RewardsConfig {

    public record RewardItem(Material material, int amount) {
    }

    public record RankReward(List<RewardItem> items, List<String> commands) {
        public boolean isEmpty() {
            return items.isEmpty() && commands.isEmpty();
        }
    }

    private final Map<Integer, RankReward> byRank;

    private RewardsConfig(Map<Integer, RankReward> byRank) {
        this.byRank = byRank;
    }

    public RankReward getForRank(int rank) {
        return byRank.get(rank);
    }

    public static RewardsConfig load(Path file, Logger logger) {
        Map<Integer, RankReward> map = new HashMap<>();
        if (!Files.exists(file)) {
            return new RewardsConfig(map);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file.toFile());
        ConfigurationSection ranksSec = yaml.getConfigurationSection("ranks");
        if (ranksSec == null) {
            return new RewardsConfig(map);
        }
        for (String key : ranksSec.getKeys(false)) {
            int rank;
            try {
                rank = Integer.parseInt(key);
            } catch (NumberFormatException e) {
                logger.warning("Invalid rank key in rewards.yml: " + key);
                continue;
            }
            ConfigurationSection entry = ranksSec.getConfigurationSection(key);
            if (entry == null) continue;

            List<RewardItem> items = new ArrayList<>();
            List<Map<?, ?>> rawItems = entry.getMapList("items");
            for (Map<?, ?> raw : rawItems) {
                Object matObj = raw.get("material");
                Object amtObj = raw.get("amount");
                if (matObj == null) continue;
                Material mat = Material.matchMaterial(String.valueOf(matObj));
                if (mat == null || mat.isAir()) {
                    logger.warning("Unknown material in rewards.yml for rank " + rank + ": " + matObj);
                    continue;
                }
                int amount = 1;
                if (amtObj instanceof Number n) {
                    amount = Math.max(1, n.intValue());
                }
                items.add(new RewardItem(mat, amount));
            }
            List<String> commands = new ArrayList<>();
            for (String cmd : entry.getStringList("commands")) {
                if (cmd != null && !cmd.isBlank()) {
                    commands.add(cmd);
                }
            }
            if (!items.isEmpty() || !commands.isEmpty()) {
                map.put(rank, new RankReward(List.copyOf(items), List.copyOf(commands)));
            }
        }
        return new RewardsConfig(Map.copyOf(map));
    }
}
