package com.teamranks.core;

import java.util.Objects;

/**
 * Pure-Java representation of a world location (home/warp). No Bukkit imports.
 */
public record TeamLocation(
        String worldName,
        double x,
        double y,
        double z,
        float yaw,
        float pitch
) {
    public TeamLocation {
        Objects.requireNonNull(worldName, "worldName");
    }
}
