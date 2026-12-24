package com.teamranks.core;

import java.util.Objects;

/**
 * Pure-Java representation of a named team warp with an optional hashed password.
 */
public record TeamWarp(
        String name,
        TeamLocation location,
        String passwordHash
) {
    public TeamWarp {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(location, "location");
    }

    public boolean hasPassword() {
        return passwordHash != null && !passwordHash.isBlank();
    }
}
