package com.teamranks.storage;

import com.teamranks.core.GameMode;
import com.teamranks.core.Ladder;
import com.teamranks.core.Team;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Serializes and loads teams, ladder ordering, and active mode state in teams.yml.
 */
public final class TeamDataStore {

    private final Path file;
    private final Logger logger;

    public TeamDataStore(Path dataFolder, Logger logger) {
        this.file = dataFolder.resolve("teams.yml");
        this.logger = logger;
    }

    public Path getFile() {
        return file;
    }

    public LoadedState load() {
        YamlConfiguration yaml = YamlFileStore.load(file);
        GameMode mode = null;
        String modeStr = yaml.getString("mode");
        if (modeStr != null && !modeStr.isBlank()) {
            try {
                mode = GameMode.valueOf(modeStr.toUpperCase());
            } catch (IllegalArgumentException e) {
                logger.warning("Unknown saved mode '" + modeStr + "'; ignoring.");
            }
        }
        boolean running = yaml.getBoolean("running", false);

        List<Team> teams = new ArrayList<>();
        ConfigurationSection section = yaml.getConfigurationSection("teams");
        if (section != null) {
            List<String> orderIds = yaml.getStringList("order");
            Set<String> keys = new LinkedHashSet<>(orderIds);
            keys.addAll(section.getKeys(false));

            for (String key : keys) {
                ConfigurationSection tSec = section.getConfigurationSection(key);
                if (tSec == null) continue;
                try {
                    UUID id = UUID.fromString(key);
                    String name = tSec.getString("name");
                    UUID leaderId = UUID.fromString(tSec.getString("leader", ""));
                    int points = tSec.getInt("points", 0);
                    Set<UUID> members = new LinkedHashSet<>();
                    for (String m : tSec.getStringList("members")) {
                        members.add(UUID.fromString(m));
                    }
                    if (name == null || name.isBlank()) continue;
                    teams.add(new Team(id, name, leaderId, members, points));
                } catch (IllegalArgumentException e) {
                    logger.warning("Skipping invalid team entry '" + key + "': " + e.getMessage());
                }
            }
        }
        return new LoadedState(mode, running, teams);
    }

    public String serializeSnapshot(GameMode mode, boolean running, Ladder ladder) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("mode", mode == null ? null : mode.name());
        yaml.set("running", running);

        List<Team> snapshot = ladder.snapshotTeams();
        List<String> order = new ArrayList<>(snapshot.size());
        for (Team team : snapshot) {
            String key = team.getId().toString();
            order.add(key);
            String base = "teams." + key;
            yaml.set(base + ".name", team.getName());
            yaml.set(base + ".leader", team.getLeaderId().toString());
            yaml.set(base + ".points", team.getPoints());
            List<String> memberIds = new ArrayList<>(team.getRosterSize());
            for (UUID m : team.getMembers()) {
                memberIds.add(m.toString());
            }
            yaml.set(base + ".members", memberIds);
        }
        yaml.set("order", order);
        return yaml.saveToString();
    }

    public record LoadedState(GameMode mode, boolean running, List<Team> teams) {
    }
}
