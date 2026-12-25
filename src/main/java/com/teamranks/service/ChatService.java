package com.teamranks.service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tracks each player's active chat channel (PUBLIC, TEAM, ALLY) and admin chat-spy toggles.
 */
public final class ChatService {

    public enum Channel {
        PUBLIC,
        TEAM,
        ALLY
    }

    private final Map<UUID, Channel> channels = new HashMap<>();
    private final Set<UUID> spies = new HashSet<>();

    public Channel getChannel(UUID playerId) {
        return channels.getOrDefault(playerId, Channel.PUBLIC);
    }

    public Channel toggleChannel(UUID playerId, Channel target) {
        Channel current = getChannel(playerId);
        if (current == target) {
            channels.remove(playerId);
            return Channel.PUBLIC;
        }
        channels.put(playerId, target);
        return target;
    }

    public void clearPlayer(UUID playerId) {
        channels.remove(playerId);
        spies.remove(playerId);
    }

    public boolean isSpy(UUID playerId) {
        return spies.contains(playerId);
    }

    public boolean toggleSpy(UUID playerId) {
        if (spies.contains(playerId)) {
            spies.remove(playerId);
            return false;
        }
        spies.add(playerId);
        return true;
    }

    public Set<UUID> getSpies() {
        return Set.copyOf(spies);
    }
}
