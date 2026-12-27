package com.teamranks.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Validated immutable view of all numeric and behavioral settings in config.yml.
 */
public record PluginConfig(
        int maxTeamSize,
        long rejoinCooldownSeconds,
        long inviteExpireSeconds,
        int minNameLength,
        int maxNameLength,
        int maxTagLength,
        int maxDescriptionLength,
        long allianceChangeDelaySeconds,
        int maxAllies,
        long teleportWarmupSeconds,
        int maxClaimsPerTeam,
        boolean wipeAnnouncementEnabled,
        boolean wipeAnnouncementPlaySound,
        String wipeAnnouncementSound,
        float wipeAnnouncementVolume,
        float wipeAnnouncementPitch,
        int pointsWipeMinOnline,
        long pointsWipeWindowSeconds,
        boolean rankChangeAnnouncementEnabled,
        boolean rankChangePlaySound,
        String rankChangeSound,
        float rankChangeVolume,
        float rankChangePitch,
        long rankChangeBatchSeconds,
        int rankChangeMaxListedTeams,
        Map<String, Long> commandCooldownSeconds,
        Map<String, Double> commandCosts,
        int startPoints,
        int lowerKillsHigherBase,
        int lowerKillsHigherPerGap,
        int higherKillsLowerBase,
        int higherKillsLowerPerGap,
        int higherKillsLowerMin,
        int environmentLoss,
        long repeatWindowSeconds,
        List<Double> repeatFactors,
        double wipeMinOnlineFraction,
        long wipeAttemptDurationSeconds,
        long combatTagDurationSeconds,
        long hazardCreditSeconds,
        double strengthRankDivisor,
        double rosterSizePenalty,
        double baseHearts,
        double bonusHearts,
        double potionBonus,
        double xpBonus,
        List<Integer> extraSlotsByRank,
        long holdRewardDurationSeconds,
        String storageGuiTitle,
        String echestGuiTitle,
        boolean tabEnabled,
        boolean tabSortByRank,
        boolean tabShowPoints,
        String tabFormat,
        String tabFormatWithPoints,
        String tabUnrankedFormat,
        boolean tabHeaderFooterEnabled,
        String tabHeader,
        int tabFooterTopTeams,
        boolean dashboardEnabled,
        String dashboardTitle,
        int dashboardTopTeams,
        long dashboardRefreshTicks
) {

    public long getCommandCooldown(String subcommand) {
        return commandCooldownSeconds.getOrDefault(subcommand.toLowerCase(Locale.ROOT), 0L);
    }

    public double getCommandCost(String subcommand) {
        return commandCosts.getOrDefault(subcommand.toLowerCase(Locale.ROOT), 0.0);
    }

    public static PluginConfig load(FileConfiguration cfg, Logger logger) {
        int maxTeamSize = requireInt(cfg, "teams.max-size", 5, 1, 50, logger);
        if (maxTeamSize > 8) {
            logger.warning("teams.max-size is set to " + maxTeamSize + " (> 8). Large rosters can unbalance buffs and wipe attempts.");
        }
        long rejoinCooldown = requireLong(cfg, "teams.rejoin-cooldown-seconds", 86400L, 0L, 365L * 86400L, logger);
        long inviteExpire = requireLong(cfg, "teams.invite-expire-seconds", 60L, 5L, 3600L, logger);
        int minNameLen = requireInt(cfg, "teams.min-name-length", 2, 1, 32, logger);
        int maxNameLen = requireInt(cfg, "teams.max-name-length", 16, minNameLen, 32, logger);
        int maxTagLen = requireInt(cfg, "teams.max-tag-length", 6, 1, 16, logger);
        int maxDescLen = requireInt(cfg, "teams.max-description-length", 80, 1, 256, logger);

        long allianceDelay = requireLong(cfg, "alliances.change-delay-seconds", 86400L, 0L, 365L * 86400L, logger);
        int maxAllies = requireInt(cfg, "alliances.max-allies", 1, 0, 50, logger);
        long warmupSeconds = requireLong(cfg, "teleports.warmup-seconds", 5L, 0L, 120L, logger);
        int maxClaims = requireInt(cfg, "claims.max-per-team", 25, 0, 10_000, logger);

        boolean wipeAnnEnabled = cfg.getBoolean("announcements.wipe.enabled", true);
        boolean wipeAnnPlaySound = cfg.getBoolean("announcements.wipe.play-sound", true);
        String wipeAnnSound = cfg.getString("announcements.wipe.sound", "ENTITY_LIGHTNING_BOLT_THUNDER");
        float wipeAnnVolume = (float) requireDouble(cfg, "announcements.wipe.volume", 1.0, 0.0, 10.0, logger);
        float wipeAnnPitch = (float) requireDouble(cfg, "announcements.wipe.pitch", 1.0, 0.5, 2.0, logger);
        int pointsWipeMinOnline = requireInt(cfg, "announcements.wipe.points-min-online", 2, 1, 50, logger);
        long pointsWipeWindowSec = requireLong(cfg, "announcements.wipe.points-window-seconds", 600L, 10L, 86400L, logger);

        boolean rankAnnEnabled = cfg.getBoolean("announcements.rank-change.enabled", true);
        boolean rankAnnPlaySound = cfg.getBoolean("announcements.rank-change.play-sound", true);
        String rankAnnSound = cfg.getString("announcements.rank-change.sound", "ENTITY_LIGHTNING_BOLT_THUNDER");
        float rankAnnVolume = (float) requireDouble(cfg, "announcements.rank-change.volume", 1.0, 0.0, 10.0, logger);
        float rankAnnPitch = (float) requireDouble(cfg, "announcements.rank-change.pitch", 1.0, 0.5, 2.0, logger);
        long rankAnnBatchSec = requireLong(cfg, "announcements.rank-change.points-batch-seconds", 60L, 0L, 3600L, logger);
        int rankAnnMaxListed = requireInt(cfg, "announcements.rank-change.max-listed-teams", 10, 1, 100, logger);

        Map<String, Long> cmdCooldowns = new HashMap<>();
        ConfigurationSection cdSec = cfg.getConfigurationSection("commands.cooldowns");
        if (cdSec != null) {
            for (String key : cdSec.getKeys(false)) {
                long v = Math.max(0L, cdSec.getLong(key, 0L));
                cmdCooldowns.put(key.toLowerCase(Locale.ROOT), v);
            }
        }
        Map<String, Double> cmdCosts = new HashMap<>();
        ConfigurationSection costSec = cfg.getConfigurationSection("commands.costs");
        if (costSec != null) {
            for (String key : costSec.getKeys(false)) {
                double v = costSec.getDouble(key, 0.0);
                if (Double.isNaN(v) || Double.isInfinite(v) || v < 0.0) {
                    logger.warning("Invalid command cost for '" + key + "': " + v + "; using 0.0");
                    v = 0.0;
                }
                cmdCosts.put(key.toLowerCase(Locale.ROOT), v);
            }
        }

        int startPoints = requireInt(cfg, "points.start-points", 100, 0, 1_000_000, logger);
        int lkhBase = requireInt(cfg, "points.lower-kills-higher-base", 10, 0, 10_000, logger);
        int lkhGap = requireInt(cfg, "points.lower-kills-higher-per-gap", 2, 0, 1_000, logger);
        int hklBase = requireInt(cfg, "points.higher-kills-lower-base", 10, 0, 10_000, logger);
        int hklGap = requireInt(cfg, "points.higher-kills-lower-per-gap", 2, 0, 1_000, logger);
        int hklMin = requireInt(cfg, "points.higher-kills-lower-min", 5, 0, 10_000, logger);
        int envLoss = requireInt(cfg, "points.environment-loss", 5, 0, 10_000, logger);
        long repeatWindow = requireLong(cfg, "points.repeat-window-seconds", 1800L, 1L, 7L * 86400L, logger);

        List<Double> rawFactors = cfg.getDoubleList("points.repeat-factors");
        List<Double> repeatFactors = new ArrayList<>();
        if (rawFactors.isEmpty()) {
            logger.warning("points.repeat-factors is empty; using defaults [1.0, 0.5, 0.0].");
            repeatFactors.addAll(List.of(1.0, 0.5, 0.0));
        } else {
            for (Double f : rawFactors) {
                double clamped = Math.max(0.0, Math.min(10.0, f));
                if (clamped != f) {
                    logger.warning("Clamped invalid repeat factor " + f + " to " + clamped);
                }
                repeatFactors.add(clamped);
            }
        }

        double minOnlineFraction = requireDouble(cfg, "wipe.min-online-fraction", 0.5, 0.0, 1.0, logger);
        long attemptDuration = requireLong(cfg, "wipe.attempt-duration-seconds", 600L, 10L, 86400L, logger);

        long tagDuration = requireLong(cfg, "combat.tag-duration-seconds", 15L, 1L, 600L, logger);
        long hazardDuration = requireLong(cfg, "combat.hazard-credit-seconds", 300L, 1L, 3600L, logger);

        double strengthDivisor = requireDouble(cfg, "buffs.strength-rank-divisor", 20.0, 1.0, 1000.0, logger);
        double rosterPenalty = requireDouble(cfg, "buffs.roster-size-penalty", 0.25, 0.0, 10.0, logger);
        double baseHearts = requireDouble(cfg, "buffs.base-hearts", 10.0, 1.0, 100.0, logger);
        double bonusHearts = requireDouble(cfg, "buffs.bonus-hearts", 10.0, 0.0, 100.0, logger);
        double potionBonus = requireDouble(cfg, "buffs.potion-bonus", 1.0, 0.0, 10.0, logger);
        double xpBonus = requireDouble(cfg, "buffs.xp-bonus", 2.0, 0.0, 20.0, logger);

        List<Integer> rawSlots = cfg.getIntegerList("buffs.extra-slots");
        List<Integer> extraSlots = new ArrayList<>();
        if (rawSlots.isEmpty()) {
            logger.warning("buffs.extra-slots is empty; using defaults [54,54,54,45,45,36,27,27,18,18].");
            extraSlots.addAll(List.of(54, 54, 54, 45, 45, 36, 27, 27, 18, 18));
        } else {
            for (Integer s : rawSlots) {
                int clamped = Math.max(0, Math.min(54, s));
                if (clamped != s) {
                    logger.warning("Clamped invalid extra-slots entry " + s + " to " + clamped);
                }
                extraSlots.add(clamped);
            }
        }

        long holdDuration = requireLong(cfg, "hold-rewards.duration-seconds", 86400L, 10L, 365L * 86400L, logger);
        String guiTitle = cfg.getString("storage.gui-title", "<gold>TeamRanks Storage</gold>");
        String echestTitle = cfg.getString("storage.echest-title", "<dark_purple>Team Ender Chest</dark_purple>");

        boolean tabEnabled = cfg.getBoolean("tab.enabled", true);
        boolean tabSortByRank = cfg.getBoolean("tab.sort-by-rank", true);
        boolean tabShowPoints = cfg.getBoolean("tab.show-points", true);
        String tabFormat = cfg.getString("tab.format",
                "<dark_gray>[<{color}>#{rank}</{color}>]</dark_gray> <{color}>{tag}</{color}> <white>{player}</white>");
        String tabFormatWithPoints = cfg.getString("tab.format-with-points",
                "<dark_gray>[<{color}>#{rank}</{color}>]</dark_gray> <{color}>{tag}</{color}> <white>{player}</white> <dark_gray>(<aqua>{points}</aqua>)</dark_gray>");
        String tabUnrankedFormat = cfg.getString("tab.unranked-format", "<gray>{player}</gray>");
        boolean tabHeaderFooterEnabled = cfg.getBoolean("tab.header-footer.enabled", true);
        String tabHeader = cfg.getString("tab.header-footer.header",
                "<gold><bold>TeamRanks</bold></gold> <dark_gray>|</dark_gray> <gray>{mode}</gray>");
        int tabFooterTopTeams = requireInt(cfg, "tab.header-footer.top-teams", 5, 0, 20, logger);

        boolean dashboardEnabled = cfg.getBoolean("dashboard.enabled", true);
        String dashboardTitle = cfg.getString("dashboard.title", "<gold><bold>TeamRanks</bold></gold>");
        int dashboardTopTeams = requireInt(cfg, "dashboard.top-teams", 5, 0, 10, logger);
        long dashboardRefreshTicks = requireLong(cfg, "dashboard.refresh-ticks", 20L, 5L, 200L, logger);

        return new PluginConfig(
                maxTeamSize,
                rejoinCooldown,
                inviteExpire,
                minNameLen,
                maxNameLen,
                maxTagLen,
                maxDescLen,
                allianceDelay,
                maxAllies,
                warmupSeconds,
                maxClaims,
                wipeAnnEnabled,
                wipeAnnPlaySound,
                wipeAnnSound,
                wipeAnnVolume,
                wipeAnnPitch,
                pointsWipeMinOnline,
                pointsWipeWindowSec,
                rankAnnEnabled,
                rankAnnPlaySound,
                rankAnnSound,
                rankAnnVolume,
                rankAnnPitch,
                rankAnnBatchSec,
                rankAnnMaxListed,
                Map.copyOf(cmdCooldowns),
                Map.copyOf(cmdCosts),
                startPoints,
                lkhBase,
                lkhGap,
                hklBase,
                hklGap,
                hklMin,
                envLoss,
                repeatWindow,
                List.copyOf(repeatFactors),
                minOnlineFraction,
                attemptDuration,
                tagDuration,
                hazardDuration,
                strengthDivisor,
                rosterPenalty,
                baseHearts,
                bonusHearts,
                potionBonus,
                xpBonus,
                List.copyOf(extraSlots),
                holdDuration,
                guiTitle,
                echestTitle,
                tabEnabled,
                tabSortByRank,
                tabShowPoints,
                tabFormat,
                tabFormatWithPoints,
                tabUnrankedFormat,
                tabHeaderFooterEnabled,
                tabHeader,
                tabFooterTopTeams,
                dashboardEnabled,
                dashboardTitle,
                dashboardTopTeams,
                dashboardRefreshTicks
        );
    }

    private static int requireInt(FileConfiguration cfg, String path, int def, int min, int max, Logger logger) {
        if (!cfg.isInt(path) && !cfg.isLong(path)) {
            logger.warning("Missing or invalid integer at '" + path + "'; using default " + def);
            return def;
        }
        int val = cfg.getInt(path, def);
        if (val < min || val > max) {
            int clamped = Math.max(min, Math.min(max, val));
            logger.warning("Config '" + path + "' value " + val + " out of range [" + min + ", " + max + "]; clamped to " + clamped);
            return clamped;
        }
        return val;
    }

    private static long requireLong(FileConfiguration cfg, String path, long def, long min, long max, Logger logger) {
        if (!cfg.isInt(path) && !cfg.isLong(path)) {
            logger.warning("Missing or invalid integer at '" + path + "'; using default " + def);
            return def;
        }
        long val = cfg.getLong(path, def);
        if (val < min || val > max) {
            long clamped = Math.max(min, Math.min(max, val));
            logger.warning("Config '" + path + "' value " + val + " out of range [" + min + ", " + max + "]; clamped to " + clamped);
            return clamped;
        }
        return val;
    }

    private static double requireDouble(FileConfiguration cfg, String path, double def, double min, double max, Logger logger) {
        if (!cfg.isDouble(path) && !cfg.isInt(path) && !cfg.isLong(path)) {
            logger.warning("Missing or invalid number at '" + path + "'; using default " + def);
            return def;
        }
        double val = cfg.getDouble(path, def);
        if (Double.isNaN(val) || Double.isInfinite(val) || val < min || val > max) {
            double clamped = Double.isNaN(val) || Double.isInfinite(val) ? def : Math.max(min, Math.min(max, val));
            logger.warning("Config '" + path + "' value " + val + " out of range [" + min + ", " + max + "]; using " + clamped);
            return clamped;
        }
        return val;
    }
}
