package com.teamranks.service;

import com.teamranks.config.PluginConfig;
import com.teamranks.core.ChestPos;
import com.teamranks.storage.ChestClaimDataStore;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.DoubleChest;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Tracks claimed chests per team and handles double-chest resolution and atomic persistence.
 */
public final class ChestClaimService {

    public enum ClaimResult {
        SUCCESS,
        ALREADY_CLAIMED_BY_YOU,
        CLAIMED_BY_OTHER,
        LIMIT_REACHED
    }

    private final ChestClaimDataStore store;
    private final AsyncSaveQueue saveQueue;
    private volatile PluginConfig config;

    private final Map<ChestPos, UUID> claims = new HashMap<>();

    public ChestClaimService(ChestClaimDataStore store, AsyncSaveQueue saveQueue, PluginConfig config) {
        this.store = store;
        this.saveQueue = saveQueue;
        this.config = config;
    }

    public void setConfig(PluginConfig config) {
        this.config = config;
    }

    public void loadAll() {
        claims.clear();
        claims.putAll(store.load());
    }

    public void saveAsync() {
        saveQueue.enqueue(store.getFile(), store.serializeSnapshot(new HashMap<>(claims)));
    }

    public void saveNow() {
        saveQueue.writeNow(store.getFile(), store.serializeSnapshot(new HashMap<>(claims)));
    }

    public Optional<UUID> getOwnerTeam(Block block) {
        for (ChestPos pos : resolvePositions(block)) {
            UUID owner = claims.get(pos);
            if (owner != null) {
                return Optional.of(owner);
            }
        }
        return Optional.empty();
    }

    public Optional<UUID> getOwnerTeam(ChestPos pos) {
        return Optional.ofNullable(claims.get(pos));
    }

    public int countClaims(UUID teamId) {
        int count = 0;
        for (UUID owner : claims.values()) {
            if (owner.equals(teamId)) count++;
        }
        return count;
    }

    public ClaimResult claim(Block block, UUID teamId) {
        Set<ChestPos> positions = resolvePositions(block);
        for (ChestPos pos : positions) {
            UUID existing = claims.get(pos);
            if (existing != null) {
                return existing.equals(teamId) ? ClaimResult.ALREADY_CLAIMED_BY_YOU : ClaimResult.CLAIMED_BY_OTHER;
            }
        }
        int max = config.maxClaimsPerTeam();
        if (max > 0 && countClaims(teamId) + positions.size() > max) {
            return ClaimResult.LIMIT_REACHED;
        }
        for (ChestPos pos : positions) {
            claims.put(pos, teamId);
        }
        saveAsync();
        return ClaimResult.SUCCESS;
    }

    public boolean unclaim(Block block, UUID teamId) {
        Set<ChestPos> positions = resolvePositions(block);
        boolean removed = false;
        for (ChestPos pos : positions) {
            UUID existing = claims.get(pos);
            if (teamId.equals(existing)) {
                claims.remove(pos);
                removed = true;
            }
        }
        if (removed) {
            saveAsync();
        }
        return removed;
    }

    public int removeAllForTeam(UUID teamId) {
        int before = claims.size();
        claims.values().removeIf(owner -> owner.equals(teamId));
        int removed = before - claims.size();
        if (removed > 0) {
            saveAsync();
        }
        return removed;
    }

    public static ChestPos toPos(Block block) {
        return new ChestPos(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    public static Set<ChestPos> resolvePositions(Block block) {
        Set<ChestPos> positions = new HashSet<>();
        positions.add(toPos(block));
        if (block.getState() instanceof Chest chest) {
            InventoryHolder holder = chest.getInventory().getHolder();
            if (holder instanceof DoubleChest dc) {
                if (dc.getLeftSide() instanceof Chest left) {
                    positions.add(toPos(left.getBlock()));
                }
                if (dc.getRightSide() instanceof Chest right) {
                    positions.add(toPos(right.getBlock()));
                }
            }
        }
        return positions;
    }
}
