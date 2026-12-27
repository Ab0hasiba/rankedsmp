package com.teamranks.storage;

import com.teamranks.core.AllianceState;
import com.teamranks.core.GameMode;
import com.teamranks.core.Ladder;
import com.teamranks.core.Team;
import com.teamranks.core.TeamLocation;
import com.teamranks.core.TeamRole;
import com.teamranks.core.TeamWarp;
import com.teamranks.core.WeaponAbilityState;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Serializes and loads teams, roles, identity, bans, homes, warps, bank balance,
 * ladder ordering, and active mode state in teams.yml.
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
                    if (name == null || name.isBlank()) continue;
                    UUID ownerId = UUID.fromString(tSec.getString("leader", ""));
                    String description = tSec.getString("description", "");
                    String tag = tSec.getString("tag", "");
                    String color = tSec.getString("color", "gold");
                    boolean open = tSec.getBoolean("open", false);
                    boolean pvp = tSec.getBoolean("pvp", false);
                    int points = tSec.getInt("points", 0);
                    double balance = tSec.getDouble("balance", 0.0);

                    Set<UUID> members = new LinkedHashSet<>();
                    for (String m : tSec.getStringList("members")) {
                        members.add(UUID.fromString(m));
                    }

                    Map<UUID, TeamRole> roles = new LinkedHashMap<>();
                    ConfigurationSection rolesSec = tSec.getConfigurationSection("roles");
                    if (rolesSec != null) {
                        for (String mKey : rolesSec.getKeys(false)) {
                            roles.put(UUID.fromString(mKey), TeamRole.fromString(rolesSec.getString(mKey)));
                        }
                    }

                    Map<UUID, String> titles = new HashMap<>();
                    ConfigurationSection titlesSec = tSec.getConfigurationSection("titles");
                    if (titlesSec != null) {
                        for (String mKey : titlesSec.getKeys(false)) {
                            titles.put(UUID.fromString(mKey), titlesSec.getString(mKey, ""));
                        }
                    }

                    Set<UUID> bans = new HashSet<>();
                    for (String b : tSec.getStringList("banned")) {
                        bans.add(UUID.fromString(b));
                    }

                    TeamLocation home = readLocation(tSec.getConfigurationSection("home"));
                    Map<String, TeamWarp> warps = new LinkedHashMap<>();
                    ConfigurationSection warpsSec = tSec.getConfigurationSection("warps");
                    if (warpsSec != null) {
                        for (String wName : warpsSec.getKeys(false)) {
                            ConfigurationSection wSec = warpsSec.getConfigurationSection(wName);
                            if (wSec == null) continue;
                            TeamLocation loc = readLocation(wSec);
                            if (loc != null) {
                                String pwHash = wSec.getString("password-hash");
                                warps.put(wName, new TeamWarp(wName, loc, pwHash));
                            }
                        }
                    }

                    Team loadedTeam = new Team(
                            id, name, description, tag, color, open, pvp,
                            ownerId, members, roles, titles, bans, points, balance, home, warps
                    );
                    String weaponStr = tSec.getString("weapon");
                    if (weaponStr != null && !weaponStr.isBlank()) {
                        try {
                            loadedTeam.setChosenWeapon(WeaponAbilityState.WeaponType.valueOf(weaponStr.trim().toUpperCase()));
                        } catch (IllegalArgumentException e) {
                            logger.warning("Skipping invalid weapon '" + weaponStr + "' for team " + name);
                        }
                    }
                    loadedTeam.setWeaponChangedAtMillis(tSec.getLong("weapon-changed-at", 0L));
                    teams.add(loadedTeam);
                } catch (IllegalArgumentException e) {
                    logger.warning("Skipping invalid team entry '" + key + "': " + e.getMessage());
                }
            }
        }
        AllianceState alliances = new AllianceState();
        ConfigurationSection allySec = yaml.getConfigurationSection("alliances");
        if (allySec != null) {
            for (String entry : allySec.getStringList("active")) {
                String[] parts = entry.split(":");
                if (parts.length == 2) {
                    try {
                        alliances.loadActive(new AllianceState.Pair(UUID.fromString(parts[0]), UUID.fromString(parts[1])));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            for (String entry : allySec.getStringList("pending")) {
                String[] parts = entry.split(":");
                if (parts.length == 4) {
                    try {
                        AllianceState.Pair pair = new AllianceState.Pair(UUID.fromString(parts[0]), UUID.fromString(parts[1]));
                        boolean targetAllied = Boolean.parseBoolean(parts[2]);
                        long effectiveAt = Long.parseLong(parts[3]);
                        alliances.loadPending(new AllianceState.Transition(pair, targetAllied, effectiveAt));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
        }
        alliances.advanceTo(System.currentTimeMillis());
        return new LoadedState(mode, running, teams, alliances);
    }

    public String serializeSnapshot(GameMode mode, boolean running, Ladder ladder, AllianceState alliances) {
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
            yaml.set(base + ".leader", team.getOwnerId().toString());
            yaml.set(base + ".description", team.getDescription());
            yaml.set(base + ".tag", team.getTag());
            yaml.set(base + ".color", team.getColor());
            yaml.set(base + ".open", team.isOpen());
            yaml.set(base + ".pvp", team.isPvpEnabled());
            yaml.set(base + ".points", team.getPoints());
            yaml.set(base + ".balance", team.getBalance());
            yaml.set(base + ".weapon", team.getChosenWeapon() == null ? null : team.getChosenWeapon().name());
            yaml.set(base + ".weapon-changed-at", team.getWeaponChangedAtMillis());

            List<String> memberIds = new ArrayList<>(team.getRosterSize());
            for (UUID m : team.getMembers()) {
                memberIds.add(m.toString());
                yaml.set(base + ".roles." + m, team.getRole(m).name());
            }
            yaml.set(base + ".members", memberIds);

            for (Map.Entry<UUID, String> t : team.getTitles().entrySet()) {
                yaml.set(base + ".titles." + t.getKey(), t.getValue());
            }

            List<String> banned = new ArrayList<>(team.getBannedPlayers().size());
            for (UUID b : team.getBannedPlayers()) {
                banned.add(b.toString());
            }
            yaml.set(base + ".banned", banned);

            if (team.getHome() != null) {
                writeLocation(yaml, base + ".home", team.getHome());
            }
            for (TeamWarp warp : team.getWarps().values()) {
                String wBase = base + ".warps." + warp.name();
                writeLocation(yaml, wBase, warp.location());
                if (warp.hasPassword()) {
                    yaml.set(wBase + ".password-hash", warp.passwordHash());
                }
            }
        }
        yaml.set("order", order);
        if (alliances != null) {
            List<String> activeList = new ArrayList<>();
            for (AllianceState.Pair p : alliances.snapshotActive()) {
                activeList.add(p.first() + ":" + p.second());
            }
            List<String> pendingList = new ArrayList<>();
            for (AllianceState.Transition t : alliances.snapshotPending()) {
                pendingList.add(t.pair().first() + ":" + t.pair().second() + ":" + t.targetAllied() + ":" + t.effectiveAtMillis());
            }
            yaml.set("alliances.active", activeList);
            yaml.set("alliances.pending", pendingList);
        }
        return yaml.saveToString();
    }

    private static TeamLocation readLocation(ConfigurationSection sec) {
        if (sec == null) return null;
        String world = sec.getString("world");
        if (world == null || world.isBlank()) return null;
        return new TeamLocation(
                world,
                sec.getDouble("x"),
                sec.getDouble("y"),
                sec.getDouble("z"),
                (float) sec.getDouble("yaw"),
                (float) sec.getDouble("pitch")
        );
    }

    private static void writeLocation(YamlConfiguration yaml, String base, TeamLocation loc) {
        yaml.set(base + ".world", loc.worldName());
        yaml.set(base + ".x", loc.x());
        yaml.set(base + ".y", loc.y());
        yaml.set(base + ".z", loc.z());
        yaml.set(base + ".yaw", loc.yaw());
        yaml.set(base + ".pitch", loc.pitch());
    }

    public record LoadedState(GameMode mode, boolean running, List<Team> teams, AllianceState alliances) {
    }
}
