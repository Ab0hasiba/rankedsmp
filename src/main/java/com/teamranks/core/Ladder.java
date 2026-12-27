package com.teamranks.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Ordered ranking ladder of teams. Index 0 is rank 1.
 * Pure Java with no Bukkit imports.
 */
public final class Ladder {

    private final List<Team> order = new ArrayList<>();
    private final Map<UUID, Team> byId = new HashMap<>();
    private final Map<UUID, UUID> playerToTeam = new HashMap<>();

    public List<Team> getOrderedTeams() {
        return Collections.unmodifiableList(order);
    }

    public int size() {
        return order.size();
    }

    public Optional<Team> getById(UUID teamId) {
        return Optional.ofNullable(byId.get(teamId));
    }

    public Optional<Team> getByName(String name) {
        if (name == null) return Optional.empty();
        String lower = name.toLowerCase(Locale.ROOT);
        for (Team t : order) {
            if (t.getName().toLowerCase(Locale.ROOT).equals(lower)) {
                return Optional.of(t);
            }
        }
        return Optional.empty();
    }

    public Optional<Team> getTeamOfPlayer(UUID playerId) {
        UUID teamId = playerToTeam.get(playerId);
        return teamId == null ? Optional.empty() : Optional.ofNullable(byId.get(teamId));
    }

    /**
     * Returns 1-based rank, or 0 if the team is not on the ladder.
     */
    public int getRank(UUID teamId) {
        for (int i = 0; i < order.size(); i++) {
            if (order.get(i).getId().equals(teamId)) {
                return i + 1;
            }
        }
        return 0;
    }

    /**
     * Computes a non-negative tab list sort weight so rank #1 appears above rank #2,
     * and unranked teams (rank <= 0) appear at the bottom (weight 0).
     */
    public static int tabListOrder(int rank) {
        if (rank <= 0) {
            return 0;
        }
        return Math.max(1, 10_000 - rank);
    }

    /**
     * Adds a team at the bottom of the ladder.
     */
    public void addTeam(Team team) {
        if (byId.containsKey(team.getId())) {
            throw new IllegalArgumentException("Team already on ladder: " + team.getId());
        }
        order.add(team);
        byId.put(team.getId(), team);
        for (UUID member : team.getMembers()) {
            playerToTeam.put(member, team.getId());
        }
    }

    /**
     * Removes a team; teams below it move up to close the gap.
     */
    public Optional<Team> removeTeam(UUID teamId) {
        Team removed = byId.remove(teamId);
        if (removed == null) {
            return Optional.empty();
        }
        order.remove(removed);
        for (UUID member : removed.getMembers()) {
            playerToTeam.remove(member);
        }
        return Optional.of(removed);
    }

    public boolean addMember(UUID teamId, UUID playerId, int maxRosterSize) {
        Team team = byId.get(teamId);
        if (team == null || playerToTeam.containsKey(playerId)) {
            return false;
        }
        if (team.addMember(playerId, maxRosterSize)) {
            playerToTeam.put(playerId, teamId);
            return true;
        }
        return false;
    }

    public boolean removeMember(UUID teamId, UUID playerId) {
        Team team = byId.get(teamId);
        if (team == null) {
            return false;
        }
        if (team.removeMember(playerId)) {
            playerToTeam.remove(playerId);
            return true;
        }
        return false;
    }

    /**
     * Swaps the ranks of two teams.
     */
    public boolean swapRanks(UUID firstTeamId, UUID secondTeamId) {
        int i = indexOf(firstTeamId);
        int j = indexOf(secondTeamId);
        if (i < 0 || j < 0 || i == j) {
            return false;
        }
        Collections.swap(order, i, j);
        return true;
    }

    /**
     * Moves a team to a specific 1-based rank, clamping to [1, size].
     */
    public boolean moveToRank(UUID teamId, int targetRank) {
        int currentIdx = indexOf(teamId);
        if (currentIdx < 0) {
            return false;
        }
        int targetIdx = Math.max(0, Math.min(order.size() - 1, targetRank - 1));
        if (currentIdx == targetIdx) {
            return false;
        }
        Team team = order.remove(currentIdx);
        order.add(targetIdx, team);
        return true;
    }

    /**
     * Randomizes the ladder order and optionally resets every team's points.
     */
    public void shuffle(Random random, Integer resetPoints) {
        Collections.shuffle(order, random);
        if (resetPoints != null) {
            for (Team team : order) {
                team.setPoints(resetPoints);
            }
        }
    }

    /**
     * Stable sort descending by points; ties keep their earlier ladder order.
     */
    public void sortByPointsStable() {
        order.sort(Comparator.comparingInt(Team::getPoints).reversed());
    }

    public void clear() {
        order.clear();
        byId.clear();
        playerToTeam.clear();
    }

    /**
     * Captures a map of teamId -> current 1-based rank.
     */
    public Map<UUID, Integer> snapshotRanks() {
        Map<UUID, Integer> map = new HashMap<>(order.size());
        for (int i = 0; i < order.size(); i++) {
            map.put(order.get(i).getId(), i + 1);
        }
        return map;
    }

    /**
     * Returns deep copies of all teams in current ladder order.
     */
    public List<Team> snapshotTeams() {
        List<Team> copy = new ArrayList<>(order.size());
        for (Team t : order) {
            copy.add(t.copy());
        }
        return copy;
    }

    private int indexOf(UUID teamId) {
        for (int i = 0; i < order.size(); i++) {
            if (order.get(i).getId().equals(teamId)) {
                return i;
            }
        }
        return -1;
    }
}
