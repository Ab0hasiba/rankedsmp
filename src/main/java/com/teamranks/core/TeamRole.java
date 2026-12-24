package com.teamranks.core;

/**
 * Team member roles with strict hierarchy: OWNER > ADMIN > MEMBER.
 * Pure Java with no Bukkit imports.
 */
public enum TeamRole {
    MEMBER(1),
    ADMIN(2),
    OWNER(3);

    private final int level;

    TeamRole(int level) {
        this.level = level;
    }

    public int getLevel() {
        return level;
    }

    /**
     * A role can only kick, ban, or change roles strictly below its own.
     */
    public boolean outranks(TeamRole other) {
        return other != null && this.level > other.level;
    }

    public boolean canKick(TeamRole target) {
        return (this == OWNER || this == ADMIN) && outranks(target);
    }

    public boolean canBan(TeamRole target) {
        return (this == OWNER || this == ADMIN) && outranks(target);
    }

    public boolean canManageTeam() {
        return this == OWNER || this == ADMIN;
    }

    public boolean canPromoteTo(TeamRole currentRole, TeamRole newRole) {
        return this == OWNER && currentRole == MEMBER && newRole == ADMIN;
    }

    public boolean canDemoteFrom(TeamRole currentRole) {
        return this == OWNER && currentRole == ADMIN;
    }

    public static TeamRole fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return MEMBER;
        }
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ignored) {
            return MEMBER;
        }
    }
}
