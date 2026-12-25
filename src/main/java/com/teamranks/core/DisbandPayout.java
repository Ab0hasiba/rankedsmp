package com.teamranks.core;

import java.util.UUID;

/**
 * Pure-Java summary of assets paid out to the owner when a team disbands.
 */
public record DisbandPayout(UUID teamId, UUID ownerId, double moneyAmount, int itemStackCount) {
    public boolean hasMoney() {
        return moneyAmount > 0.0;
    }

    public boolean hasItems() {
        return itemStackCount > 0;
    }

    public static DisbandPayout compute(Team team, int echestItemCount) {
        return new DisbandPayout(team.getId(), team.getOwnerId(), team.getBalance(), Math.max(0, echestItemCount));
    }
}
