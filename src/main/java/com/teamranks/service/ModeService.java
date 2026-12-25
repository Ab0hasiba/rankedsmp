package com.teamranks.service;

import com.teamranks.config.Messages;
import com.teamranks.config.PluginConfig;
import com.teamranks.core.GameMode;
import com.teamranks.core.PointsMath;
import com.teamranks.core.PointsWipeTracker;
import com.teamranks.core.RankChangeAnnouncer;
import com.teamranks.core.RepeatKillTracker;
import com.teamranks.core.Team;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Orchestrates game modes (Points mode in Phase 7; Wipe mode added in Phase 8),
 * Points-mode wipe announcements, and batched/combined promotion & demotion announcements.
 */
public final class ModeService {

    private final Plugin plugin;
    private final TeamService teams;
    private final BuffService buffs;
    private final CombatService combat;
    private final AnnouncementService announcements;
    private final RepeatKillTracker repeatKills = new RepeatKillTracker();
    private final PointsWipeTracker pointsWipes = new PointsWipeTracker();
    private final RankChangeAnnouncer rankAnnouncer = new RankChangeAnnouncer();
    private final Random random = new Random();

    private volatile PluginConfig config;
    private Messages messages;
    private BukkitTask flushTask;

    public ModeService(
            Plugin plugin,
            TeamService teams,
            BuffService buffs,
            CombatService combat,
            AnnouncementService announcements,
            PluginConfig config,
            Messages messages
    ) {
        this.plugin = plugin;
        this.teams = teams;
        this.buffs = buffs;
        this.combat = combat;
        this.announcements = announcements;
        this.config = config;
        this.messages = messages;
        this.rankAnnouncer.resetBaseline(teams.getLadder().snapshotRanks(), System.currentTimeMillis());
    }

    public void setConfig(PluginConfig config, Messages messages) {
        this.config = config;
        this.messages = messages;
    }

    public void startScheduler() {
        stopScheduler();
        this.flushTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    public void stopScheduler() {
        if (flushTask != null) {
            flushTask.cancel();
            flushTask = null;
        }
    }

    private void tick() {
        combat.pruneExpired();
        if (!teams.isRunning()) {
            return;
        }
        if (teams.getActiveMode() == GameMode.POINTS) {
            flushPointsRankAnnouncements(false);
        }
    }

    public boolean startMode(GameMode mode) {
        if (teams.getLadder().size() == 0) {
            return false;
        }
        teams.setActiveMode(mode);
        teams.setRunning(true);
        repeatKills.clear();
        pointsWipes.clearAll();
        combat.clearAll();

        if (mode == GameMode.POINTS) {
            teams.getLadder().shuffle(random, config.startPoints());
        } else {
            teams.getLadder().shuffle(random, null);
        }
        rankAnnouncer.resetBaseline(teams.getLadder().snapshotRanks(), System.currentTimeMillis());
        teams.saveAsync();
        buffs.recalculateAll();
        return true;
    }

    public void stopMode() {
        teams.setRunning(false);
        combat.clearAll();
        buffs.removeAllHealthModifiers();
        teams.saveAsync();
    }

    public void resetMode() {
        teams.setRunning(false);
        teams.setActiveMode(null);
        repeatKills.clear();
        pointsWipes.clearAll();
        combat.clearAll();
        rankAnnouncer.clear();
        for (Team t : teams.getLadder().getOrderedTeams()) {
            t.setPoints(0);
        }
        buffs.removeAllHealthModifiers();
        teams.saveAsync();
    }

    public boolean setTeamPoints(UUID teamId, int newPoints) {
        Optional<Team> opt = teams.getLadder().getById(teamId);
        if (opt.isEmpty()) {
            return false;
        }
        opt.get().setPoints(Math.max(0, newPoints));
        if (teams.getActiveMode() == GameMode.POINTS) {
            teams.getLadder().sortByPointsStable();
        }
        teams.saveAsync();
        buffs.recalculateAll();
        if (teams.isRunning() && teams.getActiveMode() == GameMode.POINTS) {
            flushPointsRankAnnouncements(true);
        }
        return true;
    }

    public void handlePlayerDeath(UUID victimId, UUID killerId) {
        if (!teams.isRunning()) {
            return;
        }
        if (teams.getActiveMode() == GameMode.POINTS) {
            handlePointsDeath(victimId, killerId);
        }
        // Wipe mode death handling wired in Phase 8
    }

    public void handleDefenderLogout(UUID playerId) {
        // Wipe mode logout-death handling wired in Phase 8
    }

    private void handlePointsDeath(UUID victimId, UUID killerId) {
        Optional<Team> victimTeamOpt = teams.getTeamOf(victimId);
        if (victimTeamOpt.isEmpty()) {
            return;
        }
        Team victimTeam = victimTeamOpt.get();
        Optional<Team> killerTeamOpt = killerId == null ? Optional.empty() : teams.getTeamOf(killerId);

        boolean validEnemyKill = killerTeamOpt.isPresent()
                && !killerTeamOpt.get().getId().equals(victimTeam.getId())
                && !teams.areAllied(killerTeamOpt.get().getId(), victimTeam.getId());

        long now = System.currentTimeMillis();
        boolean triggeredWipe = false;
        Team killerTeam = validEnemyKill ? killerTeamOpt.get() : null;

        if (!validEnemyKill) {
            // Environment, mob, teammate, unranked, or ally -> victim loses envLoss (nobody gains)
            PointsMath.KillOutcome outcome = PointsMath.calculateEnvironmentDeath(
                    victimTeam.getPoints(),
                    config.environmentLoss()
            );
            victimTeam.setPoints(victimTeam.getPoints() - outcome.victimLoss());
        } else {
            int atkRank = teams.getRank(killerTeam.getId());
            int defRank = teams.getRank(victimTeam.getId());
            int base = PointsMath.baseAmount(
                    atkRank,
                    defRank,
                    config.lowerKillsHigherBase(),
                    config.lowerKillsHigherPerGap(),
                    config.higherKillsLowerBase(),
                    config.higherKillsLowerPerGap(),
                    config.higherKillsLowerMin()
            );
            double repeatFactor = repeatKills.recordKillAndGetFactor(
                    killerTeam.getId(),
                    victimId,
                    now,
                    config.repeatWindowSeconds() * 1000L,
                    config.repeatFactors()
            );
            PointsMath.KillOutcome outcome = PointsMath.calculateEnemyKill(
                    victimTeam.getPoints(),
                    base,
                    repeatFactor,
                    config.environmentLoss()
            );
            killerTeam.setPoints(killerTeam.getPoints() + outcome.killerGain());
            victimTeam.setPoints(victimTeam.getPoints() - outcome.victimLoss());

            Set<UUID> onlineDefenders = getOnlineMembers(victimTeam);
            triggeredWipe = pointsWipes.recordKill(
                    killerTeam.getId(),
                    victimTeam.getId(),
                    victimId,
                    onlineDefenders,
                    config.pointsWipeMinOnline(),
                    now,
                    config.pointsWipeWindowSeconds() * 1000L
            );
        }

        teams.getLadder().sortByPointsStable();
        teams.saveAsync();
        buffs.recalculateAll();

        if (triggeredWipe && killerTeam != null) {
            announceWipeAndPendingRanks(killerTeam.getName(), victimTeam.getName());
        } else {
            flushPointsRankAnnouncements(false);
        }
    }

    /**
     * Announces a wipe immediately, combining any rank changes into ONE message and ONE sound.
     */
    public void announceWipeAndPendingRanks(String attackerName, String defenderName) {
        long now = System.currentTimeMillis();
        Map<UUID, Integer> currentRanks = teams.getLadder().snapshotRanks();
        RankChangeAnnouncer.BatchResult rankDiff = rankAnnouncer.computeDiff(currentRanks, config.rankChangeMaxListedTeams());
        boolean includeRanks = config.rankChangeAnnouncementEnabled() && rankDiff.hasChanges();
        boolean includeWipe = config.wipeAnnouncementEnabled();

        if (includeRanks) {
            rankAnnouncer.commitBaseline(currentRanks, now);
        }
        if (!includeWipe && !includeRanks) {
            return;
        }

        Component combined = Component.empty();
        if (includeWipe) {
            combined = combined.append(messages.get("wipe-announcement", Map.of(
                    "attacker", attackerName,
                    "defender", defenderName
            )));
        }
        if (includeRanks) {
            if (includeWipe) {
                combined = combined.append(Component.newline());
            }
            combined = combined.append(formatRankChanges(rankDiff));
        }

        boolean playSound = (includeWipe && config.wipeAnnouncementPlaySound())
                || (includeRanks && config.rankChangePlaySound());
        String sound = includeWipe ? config.wipeAnnouncementSound() : config.rankChangeSound();
        float volume = includeWipe ? config.wipeAnnouncementVolume() : config.rankChangeVolume();
        float pitch = includeWipe ? config.wipeAnnouncementPitch() : config.rankChangePitch();

        announcements.broadcastWithSound(combined, true, playSound, sound, volume, pitch);
    }

    public void announceRanksImmediate() {
        flushPointsRankAnnouncements(true);
    }

    private void flushPointsRankAnnouncements(boolean ignoreThrottle) {
        if (!config.rankChangeAnnouncementEnabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        long intervalMs = ignoreThrottle ? 0L : config.rankChangeBatchSeconds() * 1000L;
        Map<UUID, Integer> currentRanks = teams.getLadder().snapshotRanks();
        RankChangeAnnouncer.BatchResult diff = rankAnnouncer.flushIfReady(
                currentRanks,
                now,
                intervalMs,
                config.rankChangeMaxListedTeams()
        );
        if (!diff.hasChanges()) {
            return;
        }
        announcements.broadcastWithSound(
                formatRankChanges(diff),
                true,
                config.rankChangePlaySound(),
                config.rankChangeSound(),
                config.rankChangeVolume(),
                config.rankChangePitch()
        );
    }

    private Component formatRankChanges(RankChangeAnnouncer.BatchResult diff) {
        Component msg = messages.get("rank-change-header");
        for (RankChangeAnnouncer.MovedTeam moved : diff.visible()) {
            String teamName = teams.getLadder().getById(moved.teamId()).map(Team::getName).orElse("Unknown");
            String key = moved.isPromoted() ? "rank-change-line-promoted" : "rank-change-line-demoted";
            msg = msg.append(Component.newline()).append(messages.get(key, Map.of(
                    "team", teamName,
                    "old", String.valueOf(moved.oldRank()),
                    "new", String.valueOf(moved.newRank())
            )));
        }
        if (diff.isTruncated()) {
            msg = msg.append(Component.newline()).append(messages.get("rank-change-truncated", Map.of(
                    "count", String.valueOf(diff.truncatedCount())
            )));
        }
        return msg;
    }

    private static Set<UUID> getOnlineMembers(Team team) {
        Set<UUID> online = new HashSet<>();
        for (UUID m : team.getMembers()) {
            Player p = Bukkit.getPlayer(m);
            if (p != null && p.isOnline()) {
                online.add(m);
            }
        }
        return online;
    }
}
