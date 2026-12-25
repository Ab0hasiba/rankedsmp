package com.teamranks.core;

import java.util.Objects;

/**
 * Pure-Java block coordinate key for claimed chests. No Bukkit imports.
 */
public record ChestPos(String worldName, int x, int y, int z) {
    public ChestPos {
        Objects.requireNonNull(worldName, "worldName");
    }

    public String serialize() {
        return worldName + "," + x + "," + y + "," + z;
    }

    public static ChestPos parse(String raw) {
        if (raw == null) return null;
        int last = raw.lastIndexOf(',');
        if (last <= 0) return null;
        int secondLast = raw.lastIndexOf(',', last - 1);
        if (secondLast <= 0) return null;
        int thirdLast = raw.lastIndexOf(',', secondLast - 1);
        if (thirdLast <= 0) return null;
        try {
            String world = raw.substring(0, thirdLast);
            int x = Integer.parseInt(raw.substring(thirdLast + 1, secondLast));
            int y = Integer.parseInt(raw.substring(secondLast + 1, last));
            int z = Integer.parseInt(raw.substring(last + 1));
            return new ChestPos(world, x, y, z);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
