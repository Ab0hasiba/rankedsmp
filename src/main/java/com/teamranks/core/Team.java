package com.teamranks.core;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Represents a ranked team. Pure Java model with no Bukkit imports.
 */
public final class Team {

    private final UUID id;
    private String name;
    private UUID leaderId;
    private final LinkedHashSet<UUID> members = new LinkedHashSet<>();
    private int points;

    public Team(UUID id, String name, UUID leaderId, Set<UUID> initialMembers, int points) {
        this.id = Objects.requireNonNull(id, "id");
        this.name = Objects.requireNonNull(name, "name");
        this.leaderId = Objects.requireNonNull(leaderId, "leaderId");
        this.members.addAll(Objects.requireNonNull(initialMembers, "initialMembers"));
        this.members.add(leaderId);
        this.points = Math.max(0, points);
    }

    public static Team create(String name, UUID leaderId, int startPoints) {
        LinkedHashSet<UUID> set = new LinkedHashSet<>();
        set.add(leaderId);
        return new Team(UUID.randomUUID(), name, leaderId, set, startPoints);
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = Objects.requireNonNull(name, "name");
    }

    public UUID getLeaderId() {
        return leaderId;
    }

    public void setLeaderId(UUID leaderId) {
        Objects.requireNonNull(leaderId, "leaderId");
        if (!members.contains(leaderId)) {
            throw new IllegalArgumentException("New leader must be a member of the team");
        }
        this.leaderId = leaderId;
    }

    public Set<UUID> getMembers() {
        return Collections.unmodifiableSet(members);
    }

    public int getRosterSize() {
        return members.size();
    }

    public boolean hasMember(UUID playerId) {
        return members.contains(playerId);
    }

    public boolean isLeader(UUID playerId) {
        return leaderId.equals(playerId);
    }

    public boolean addMember(UUID playerId, int maxRosterSize) {
        Objects.requireNonNull(playerId, "playerId");
        if (members.contains(playerId) || members.size() >= maxRosterSize) {
            return false;
        }
        return members.add(playerId);
    }

    public boolean removeMember(UUID playerId) {
        if (!members.contains(playerId)) {
            return false;
        }
        members.remove(playerId);
        if (leaderId.equals(playerId) && !members.isEmpty()) {
            leaderId = members.iterator().next();
        }
        return true;
    }

    public int getPoints() {
        return points;
    }

    public void setPoints(int points) {
        this.points = Math.max(0, points);
    }

    public Team copy() {
        return new Team(id, name, leaderId, members, points);
    }
}
