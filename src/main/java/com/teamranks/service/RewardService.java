package com.teamranks.service;

import com.teamranks.config.Messages;
import com.teamranks.config.PluginConfig;
import com.teamranks.config.RewardsConfig;
import com.teamranks.core.HoldRewardMath;
import com.teamranks.core.HoldRewardState;
import com.teamranks.core.Team;
import com.teamranks.storage.RewardDataStore;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Manages real-time 24-hour hold reward timers, once-only payouts, offline delivery,
 * and /tr claim overflow storage (also reused for disband echest overflow).
 */
public final class RewardService {

    private final Plugin plugin;
    private final TeamService teams;
    private final RewardDataStore store;
    private final AsyncSaveQueue saveQueue;
    private volatile PluginConfig config;
    private volatile RewardsConfig rewardsConfig;
    private Messages messages;

    private final Map<UUID, HoldRewardState> timers = new HashMap<>();
    private final Map<UUID, List<ItemStack>> claimItems = new HashMap<>();
    private final Map<UUID, List<String>> pendingCommands = new HashMap<>();
    private BukkitTask tickTask;

    public RewardService(
            Plugin plugin,
            TeamService teams,
            RewardDataStore store,
            AsyncSaveQueue saveQueue,
            PluginConfig config,
            RewardsConfig rewardsConfig,
            Messages messages
    ) {
        this.plugin = plugin;
        this.teams = teams;
        this.store = store;
        this.saveQueue = saveQueue;
        this.config = config;
        this.rewardsConfig = rewardsConfig;
        this.messages = messages;
    }

    public void setConfig(PluginConfig config, RewardsConfig rewardsConfig, Messages messages) {
        this.config = config;
        this.rewardsConfig = rewardsConfig;
        this.messages = messages;
    }

    public void loadAll() {
        RewardDataStore.LoadedRewards loaded = store.load();
        timers.clear();
        timers.putAll(loaded.timers());
        claimItems.clear();
        claimItems.putAll(loaded.claimItems());
        pendingCommands.clear();
        pendingCommands.putAll(loaded.pendingCommands());
    }

    public void startScheduler() {
        stopScheduler();
        this.tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 100L);
    }

    public void stopScheduler() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
    }

    /**
     * Syncs timers whenever ranks change: any team with a new rank (or no timer yet)
     * gets a fresh 24-hour timer; removed teams have their timers dropped.
     */
    public void syncTimersWithCurrentRanks() {
        if (!teams.isRunning()) {
            return;
        }
        long now = System.currentTimeMillis();
        long durationMs = config.holdRewardDurationSeconds() * 1000L;
        Map<UUID, Integer> currentRanks = teams.getLadder().snapshotRanks();

        // Remove timers for disbanded teams
        timers.keySet().removeIf(id -> !currentRanks.containsKey(id));

        boolean changed = false;
        for (Map.Entry<UUID, Integer> entry : currentRanks.entrySet()) {
            UUID teamId = entry.getKey();
            int rank = entry.getValue();
            HoldRewardState existing = timers.get(teamId);
            if (existing == null || existing.getRank() != rank) {
                Optional<Team> teamOpt = teams.getLadder().getById(teamId);
                if (teamOpt.isEmpty()) continue;
                timers.put(teamId, HoldRewardState.start(teamId, rank, teamOpt.get().getMembers(), now, durationMs));
                changed = true;
            }
        }
        if (changed) {
            saveAsync();
        }
    }

    public void pauseAll() {
        long now = System.currentTimeMillis();
        for (HoldRewardState state : timers.values()) {
            state.pause(now);
        }
        saveAsync();
    }

    public void resumeAll() {
        long now = System.currentTimeMillis();
        for (HoldRewardState state : timers.values()) {
            state.resume(now);
        }
        syncTimersWithCurrentRanks();
        saveAsync();
    }

    public void clearAllTimers() {
        timers.clear();
        saveAsync();
    }

    public long getRemainingSeconds(UUID teamId) {
        HoldRewardState state = timers.get(teamId);
        if (state == null || state.isPaid()) {
            return 0L;
        }
        long remMs = state.getRemainingMillis(System.currentTimeMillis());
        return remMs <= 0L ? 0L : (remMs + 999L) / 1000L;
    }

    public boolean isPaid(UUID teamId) {
        HoldRewardState state = timers.get(teamId);
        return state != null && state.isPaid();
    }

    public void queueItemsForClaim(UUID playerId, List<ItemStack> items) {
        if (items == null || items.isEmpty()) return;
        List<ItemStack> list = claimItems.computeIfAbsent(playerId, k -> new ArrayList<>());
        for (ItemStack item : items) {
            if (item != null && !item.getType().isAir()) {
                list.add(item.clone());
            }
        }
        saveAsync();
    }

    public void deliverPendingOnJoin(Player player) {
        UUID id = player.getUniqueId();
        boolean changed = false;

        List<String> cmds = pendingCommands.remove(id);
        if (cmds != null) {
            changed = true;
            for (String cmd : cmds) {
                dispatchCommand(cmd, player.getName());
            }
        }

        List<ItemStack> items = claimItems.remove(id);
        if (items != null && !items.isEmpty()) {
            changed = true;
            List<ItemStack> leftover = new ArrayList<>();
            for (ItemStack item : items) {
                Map<Integer, ItemStack> rem = player.getInventory().addItem(item);
                leftover.addAll(rem.values());
            }
            if (!leftover.isEmpty()) {
                claimItems.put(id, leftover);
                player.sendMessage(messages.raw("<yellow>Some hold reward items did not fit in your inventory. Run <gold>/tr claim</gold>.</yellow>"));
            } else {
                player.sendMessage(messages.raw("<green>Delivered your pending hold reward items!</green>"));
            }
        }
        if (changed) {
            saveAsync();
        }
    }

    public int claimOverflow(Player player) {
        UUID id = player.getUniqueId();
        List<ItemStack> items = claimItems.remove(id);
        if (items == null || items.isEmpty()) {
            return 0;
        }
        int delivered = 0;
        List<ItemStack> leftover = new ArrayList<>();
        for (ItemStack item : items) {
            Map<Integer, ItemStack> rem = player.getInventory().addItem(item);
            if (rem.isEmpty()) {
                delivered++;
            } else {
                leftover.addAll(rem.values());
            }
        }
        if (!leftover.isEmpty()) {
            claimItems.put(id, leftover);
        }
        saveAsync();
        return delivered;
    }

    public boolean hasUnclaimedItems(UUID playerId) {
        List<ItemStack> list = claimItems.get(playerId);
        return list != null && !list.isEmpty();
    }

    private void tick() {
        if (!teams.isRunning()) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean changed = false;

        for (HoldRewardState state : new ArrayList<>(timers.values())) {
            if (!state.isReadyToPay(now)) {
                continue;
            }
            Optional<Team> teamOpt = teams.getLadder().getById(state.getTeamId());
            if (teamOpt.isEmpty()) {
                timers.remove(state.getTeamId());
                changed = true;
                continue;
            }
            Team team = teamOpt.get();
            Set<UUID> recipients = state.markPaidAndResolveRecipients(team.getMembers());
            changed = true;

            RewardsConfig.RankReward reward = rewardsConfig.getForRank(state.getRank());
            if (reward == null || reward.isEmpty() || recipients.isEmpty()) {
                continue;
            }

            // Persist paid flag immediately before delivery so restarts/crashes cannot double-pay
            saveNow();

            int rosterSize = team.getRosterSize();
            for (UUID recipientId : recipients) {
                List<ItemStack> scaledItems = new ArrayList<>(reward.items().size());
                for (RewardsConfig.RewardItem ri : reward.items()) {
                    int amt = HoldRewardMath.scaledAmount(ri.amount(), rosterSize, config.rosterSizePenalty());
                    scaledItems.add(new ItemStack(ri.material(), amt));
                }

                Player online = Bukkit.getPlayer(recipientId);
                if (online != null && online.isOnline()) {
                    List<ItemStack> leftover = new ArrayList<>();
                    for (ItemStack item : scaledItems) {
                        leftover.addAll(online.getInventory().addItem(item).values());
                    }
                    if (!leftover.isEmpty()) {
                        claimItems.computeIfAbsent(recipientId, k -> new ArrayList<>()).addAll(leftover);
                        online.sendMessage(messages.raw("<yellow>Inventory full! Leftover hold reward saved to <gold>/tr claim</gold>.</yellow>"));
                    } else {
                        online.sendMessage(messages.raw("<green>Received hold reward for rank <yellow>#" + state.getRank() + "</yellow>!</green>"));
                    }
                    for (String cmd : reward.commands()) {
                        dispatchCommand(cmd, online.getName());
                    }
                } else {
                    if (!scaledItems.isEmpty()) {
                        claimItems.computeIfAbsent(recipientId, k -> new ArrayList<>()).addAll(scaledItems);
                    }
                    if (!reward.commands().isEmpty()) {
                        pendingCommands.computeIfAbsent(recipientId, k -> new ArrayList<>()).addAll(reward.commands());
                    }
                }
            }
        }
        if (changed) {
            saveAsync();
        }
    }

    private void dispatchCommand(String template, String playerName) {
        String cmd = template.replace("{player}", playerName);
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
    }

    public void saveAsync() {
        saveQueue.enqueue(store.getFile(), store.serializeSnapshot(snapshotTimers(), claimItems, pendingCommands));
    }

    public void saveNow() {
        saveQueue.writeNow(store.getFile(), store.serializeSnapshot(snapshotTimers(), claimItems, pendingCommands));
    }

    private Map<UUID, HoldRewardState> snapshotTimers() {
        return new HashMap<>(timers);
    }
}
