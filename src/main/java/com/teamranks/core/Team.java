package com.teamranks.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Represents a ranked team with Better Teams-style roles, identity, bans,
 * homes, warps, and bank balance. Pure Java model with no Bukkit imports.
 */
public final class Team {

    private final UUID id;
    private String name;
    private String description;
    private String tag;
    private String color;
    private boolean open;
    private boolean pvpEnabled;
    private UUID leaderId;
    private final LinkedHashSet<UUID> members = new LinkedHashSet<>();
    private final Map<UUID, TeamRole> roles = new LinkedHashMap<>();
    private final Map<UUID, String> titles = new HashMap<>();
    private final Set<UUID> bannedPlayers = new HashSet<>();
    private int points;
    private double balance;
    private TeamLocation home;
    private final Map<String, TeamWarp> warps = new LinkedHashMap<>();
    private WeaponAbilityState.WeaponType chosenWeapon;
    private long weaponChangedAtMillis;

    public Team(UUID id, String name, UUID leaderId, Set<UUID> initialMembers, int points) {
        this(id, name, "", "", "gold", false, false, leaderId, initialMembers,
                Map.of(), Map.of(), Set.of(), points, 0.0, null, Map.of());
    }

    public Team(
            UUID id,
            String name,
            String description,
            String tag,
            String color,
            boolean open,
            boolean pvpEnabled,
            UUID ownerId,
            Set<UUID> initialMembers,
            Map<UUID, TeamRole> initialRoles,
            Map<UUID, String> initialTitles,
            Set<UUID> initialBans,
            int points,
            double balance,
            TeamLocation home,
            Map<String, TeamWarp> initialWarps
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.name = Objects.requireNonNull(name, "name");
        this.description = description == null ? "" : description;
        this.tag = tag == null ? "" : tag;
        this.color = (color == null || color.isBlank()) ? "gold" : color;
        this.open = open;
        this.pvpEnabled = pvpEnabled;
        this.leaderId = Objects.requireNonNull(ownerId, "ownerId");
        if (initialMembers != null) {
            this.members.addAll(initialMembers);
        }
        this.members.add(ownerId);
        for (UUID m : this.members) {
            TeamRole role = (initialRoles != null) ? initialRoles.getOrDefault(m, TeamRole.MEMBER) : TeamRole.MEMBER;
            if (m.equals(ownerId)) {
                role = TeamRole.OWNER;
            } else if (role == TeamRole.OWNER) {
                role = TeamRole.ADMIN;
            }
            this.roles.put(m, role);
        }
        if (initialTitles != null) {
            for (Map.Entry<UUID, String> e : initialTitles.entrySet()) {
                if (this.members.contains(e.getKey()) && e.getValue() != null && !e.getValue().isBlank()) {
                    this.titles.put(e.getKey(), e.getValue());
                }
            }
        }
        if (initialBans != null) {
            this.bannedPlayers.addAll(initialBans);
        }
        this.points = Math.max(0, points);
        this.balance = Math.max(0.0, balance);
        this.home = home;
        if (initialWarps != null) {
            for (Map.Entry<String, TeamWarp> e : initialWarps.entrySet()) {
                this.warps.put(e.getKey().toLowerCase(Locale.ROOT), e.getValue());
            }
        }
    }

    public static Team create(String name, UUID ownerId, int startPoints) {
        LinkedHashSet<UUID> set = new LinkedHashSet<>();
        set.add(ownerId);
        return new Team(UUID.randomUUID(), name, ownerId, set, startPoints);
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

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description == null ? "" : description;
    }

    public String getTag() {
        return tag;
    }

    public void setTag(String tag) {
        this.tag = tag == null ? "" : tag;
    }

    public String getColor() {
        return color;
    }

    public void setColor(String color) {
        this.color = (color == null || color.isBlank()) ? "gold" : color;
    }

    public boolean isOpen() {
        return open;
    }

    public void setOpen(boolean open) {
        this.open = open;
    }

    public boolean isPvpEnabled() {
        return pvpEnabled;
    }

    public void setPvpEnabled(boolean pvpEnabled) {
        this.pvpEnabled = pvpEnabled;
    }

    public UUID getLeaderId() {
        return leaderId;
    }

    public UUID getOwnerId() {
        return leaderId;
    }

    public void setLeaderId(UUID newOwnerId) {
        Objects.requireNonNull(newOwnerId, "newOwnerId");
        if (!members.contains(newOwnerId)) {
            throw new IllegalArgumentException("New owner must be a member of the team");
        }
        UUID oldOwner = this.leaderId;
        this.leaderId = newOwnerId;
        if (!oldOwner.equals(newOwnerId) && members.contains(oldOwner)) {
            roles.put(oldOwner, TeamRole.ADMIN);
        }
        roles.put(newOwnerId, TeamRole.OWNER);
    }

    public void setOwnerId(UUID newOwnerId) {
        setLeaderId(newOwnerId);
    }

    public TeamRole getRole(UUID playerId) {
        if (!members.contains(playerId)) {
            return null;
        }
        return roles.getOrDefault(playerId, leaderId.equals(playerId) ? TeamRole.OWNER : TeamRole.MEMBER);
    }

    public void setRole(UUID playerId, TeamRole role) {
        Objects.requireNonNull(role, "role");
        if (!members.contains(playerId)) {
            throw new IllegalArgumentException("Player is not a member of the team");
        }
        if (role == TeamRole.OWNER) {
            setOwnerId(playerId);
        } else {
            if (leaderId.equals(playerId)) {
                throw new IllegalArgumentException("Cannot demote the owner directly; transfer ownership first");
            }
            roles.put(playerId, role);
        }
    }

    public Map<UUID, TeamRole> getRoles() {
        return Collections.unmodifiableMap(roles);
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

    public boolean isOwner(UUID playerId) {
        return leaderId.equals(playerId);
    }

    public boolean isAdminOrOwner(UUID playerId) {
        TeamRole r = getRole(playerId);
        return r != null && r.canManageTeam();
    }

    public boolean addMember(UUID playerId, int maxRosterSize) {
        Objects.requireNonNull(playerId, "playerId");
        if (members.contains(playerId) || members.size() >= maxRosterSize) {
            return false;
        }
        members.add(playerId);
        roles.put(playerId, TeamRole.MEMBER);
        return true;
    }

    public boolean removeMember(UUID playerId) {
        if (!members.contains(playerId)) {
            return false;
        }
        members.remove(playerId);
        roles.remove(playerId);
        titles.remove(playerId);
        if (leaderId.equals(playerId) && !members.isEmpty()) {
            UUID next = members.iterator().next();
            for (UUID m : members) {
                if (roles.get(m) == TeamRole.ADMIN) {
                    next = m;
                    break;
                }
            }
            leaderId = next;
            roles.put(next, TeamRole.OWNER);
        }
        return true;
    }

    public String getTitle(UUID playerId) {
        return titles.getOrDefault(playerId, "");
    }

    public void setTitle(UUID playerId, String title) {
        if (!members.contains(playerId)) return;
        if (title == null || title.isBlank()) {
            titles.remove(playerId);
        } else {
            titles.put(playerId, title);
        }
    }

    public Map<UUID, String> getTitles() {
        return Collections.unmodifiableMap(titles);
    }

    public boolean isBanned(UUID playerId) {
        return bannedPlayers.contains(playerId);
    }

    public boolean ban(UUID playerId) {
        return bannedPlayers.add(playerId);
    }

    public boolean unban(UUID playerId) {
        return bannedPlayers.remove(playerId);
    }

    public Set<UUID> getBannedPlayers() {
        return Collections.unmodifiableSet(bannedPlayers);
    }

    public int getPoints() {
        return points;
    }

    public void setPoints(int points) {
        this.points = Math.max(0, points);
    }

    public double getBalance() {
        return balance;
    }

    public void setBalance(double balance) {
        this.balance = Math.max(0.0, balance);
    }

    public TeamLocation getHome() {
        return home;
    }

    public void setHome(TeamLocation home) {
        this.home = home;
    }

    public Optional<TeamWarp> getWarp(String name) {
        if (name == null) return Optional.empty();
        return Optional.ofNullable(warps.get(name.toLowerCase(Locale.ROOT)));
    }

    public void setWarp(TeamWarp warp) {
        warps.put(warp.name().toLowerCase(Locale.ROOT), warp);
    }

    public boolean removeWarp(String name) {
        if (name == null) return false;
        return warps.remove(name.toLowerCase(Locale.ROOT)) != null;
    }

    public Map<String, TeamWarp> getWarps() {
        return Collections.unmodifiableMap(warps);
    }

    public WeaponAbilityState.WeaponType getChosenWeapon() {
        return chosenWeapon;
    }

    public void setChosenWeapon(WeaponAbilityState.WeaponType chosenWeapon) {
        this.chosenWeapon = chosenWeapon;
    }

    public long getWeaponChangedAtMillis() {
        return weaponChangedAtMillis;
    }

    public void setWeaponChangedAtMillis(long weaponChangedAtMillis) {
        this.weaponChangedAtMillis = Math.max(0L, weaponChangedAtMillis);
    }

    public Team copy() {
        Team clone = new Team(
                id,
                name,
                description,
                tag,
                color,
                open,
                pvpEnabled,
                leaderId,
                new LinkedHashSet<>(members),
                new LinkedHashMap<>(roles),
                new HashMap<>(titles),
                new HashSet<>(bannedPlayers),
                points,
                balance,
                home,
                new LinkedHashMap<>(warps)
        );
        clone.chosenWeapon = this.chosenWeapon;
        clone.weaponChangedAtMillis = this.weaponChangedAtMillis;
        return clone;
    }
}
