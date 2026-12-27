package com.teamranks.config;

import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

/**
 * Fully configurable settings for Phase 9.5 weapon abilities (passives & ultimates).
 * Every number, duration, enchantment level, rank list, and on/off switch lives in config.yml.
 */
public record AbilitiesConfig(
        boolean enabled,
        List<Integer> ultimateRanks,
        List<Integer> passiveRanks,
        boolean passivesApplyToAllUnlistedRanked,
        double ultimateBaseCooldownSeconds,
        double forcedCritMultiplier,
        boolean teamChoiceEnabled,
        boolean teamChoiceRestrictPassives,
        boolean teamChoiceAllowDuplicates,
        long teamChoiceChangeCooldownSeconds,
        // Sword
        boolean swordPassiveEnabled,
        int swordComboHits,
        double swordComboMaxGapSeconds,
        boolean swordUltimateEnabled,
        double swordUltimateDurationSeconds,
        double swordUltimateAttackSpeedBonus,
        boolean swordUltimateRequireDualWield,
        // Axe
        boolean axePassiveEnabled,
        int axeCritsForStun,
        double axeStunDurationSeconds,
        boolean axeUltimateEnabled,
        double axeUltimateDurationSeconds,
        double axeUltimateCritMultiplier,
        // Trident
        boolean tridentPassiveEnabled,
        double tridentPassiveMeleeDamage,
        int tridentShieldDisableTicks,
        boolean tridentUltimateEnabled,
        double tridentUltimateDurationSeconds,
        double tridentUltimateBonusDamage,
        // Shield
        boolean shieldPassiveEnabled,
        double shieldPassiveDamageReduction,
        boolean shieldUltimateEnabled,
        double shieldUltimateDurationSeconds,
        double shieldUltimateKnockback,
        // Bow
        boolean bowPassiveEnabled,
        int bowShotsForDebuff,
        double bowDebuffDurationSeconds,
        boolean bowUltimateEnabled,
        int bowLaserCount,
        double bowLaserDamage,
        double bowLaserRange,
        // Crossbow
        boolean crossbowPassiveEnabled,
        double crossbowGlowChance,
        double crossbowGlowDurationSeconds,
        boolean crossbowUltimateEnabled,
        double crossbowUltimateDurationSeconds,
        int crossbowUltimatePowerLevel,
        int crossbowUltimateQuickChargeLevel,
        // Mace
        boolean macePassiveEnabled,
        double macePassiveAttackSpeedBonus,
        boolean maceUltimateEnabled,
        double maceUltimateDurationSeconds,
        int maceUltimateWindBurstLevel,
        double maceUltimateWindBurstImpulse,
        // Spear
        boolean spearPassiveEnabled,
        double spearPassiveTargetAttackSpeed,
        double spearPassiveBonusDamage,
        boolean spearUltimateEnabled,
        double spearUltimateDurationSeconds,
        int spearUltimateLungeLevel,
        double spearUltimateDashImpulse
) {

    public static AbilitiesConfig load(FileConfiguration cfg) {
        String b = "abilities.";
        List<Integer> ultRanks = cfg.getIntegerList(b + "ultimate-ranks");
        if (ultRanks.isEmpty()) {
            ultRanks = List.of(1);
        }
        List<Integer> passiveRanks = cfg.getIntegerList(b + "passive-ranks");

        return new AbilitiesConfig(
                cfg.getBoolean(b + "enabled", true),
                List.copyOf(ultRanks),
                List.copyOf(passiveRanks),
                cfg.getBoolean(b + "passives-for-all-ranked", true),
                Math.max(0.0, cfg.getDouble(b + "ultimate-base-cooldown-seconds", 120.0)),
                Math.max(1.0, cfg.getDouble(b + "forced-crit-multiplier", 1.5)),
                cfg.getBoolean(b + "team-choice.enabled", true),
                cfg.getBoolean(b + "team-choice.restrict-passives", true),
                cfg.getBoolean(b + "team-choice.allow-duplicates", true),
                cfg.getLong(b + "team-choice.change-cooldown-seconds", 86400L),
                // Sword
                cfg.getBoolean(b + "sword.passive.enabled", true),
                Math.max(1, cfg.getInt(b + "sword.passive.combo-hits", 3)),
                Math.max(0.1, cfg.getDouble(b + "sword.passive.max-gap-seconds", 3.0)),
                cfg.getBoolean(b + "sword.ultimate.enabled", true),
                Math.max(0.5, cfg.getDouble(b + "sword.ultimate.duration-seconds", 15.0)),
                Math.max(0.0, cfg.getDouble(b + "sword.ultimate.attack-speed-bonus", 0.5)),
                cfg.getBoolean(b + "sword.ultimate.require-dual-wield", true),
                // Axe
                cfg.getBoolean(b + "axe.passive.enabled", true),
                Math.max(1, cfg.getInt(b + "axe.passive.crits-for-stun", 5)),
                Math.max(0.1, cfg.getDouble(b + "axe.passive.stun-duration-seconds", 1.0)),
                cfg.getBoolean(b + "axe.ultimate.enabled", true),
                Math.max(0.5, cfg.getDouble(b + "axe.ultimate.duration-seconds", 7.0)),
                Math.max(1.0, cfg.getDouble(b + "axe.ultimate.crit-multiplier", 2.0)),
                // Trident
                cfg.getBoolean(b + "trident.passive.enabled", true),
                Math.max(1.0, cfg.getDouble(b + "trident.passive.melee-damage", 11.0)),
                Math.max(0, cfg.getInt(b + "trident.passive.shield-disable-ticks", 100)),
                cfg.getBoolean(b + "trident.ultimate.enabled", true),
                Math.max(0.5, cfg.getDouble(b + "trident.ultimate.duration-seconds", 10.0)),
                Math.max(0.0, cfg.getDouble(b + "trident.ultimate.bonus-damage", 4.0)),
                // Shield
                cfg.getBoolean(b + "shield.passive.enabled", true),
                clamp(cfg.getDouble(b + "shield.passive.damage-reduction", 0.20), 0.0, 1.0),
                cfg.getBoolean(b + "shield.ultimate.enabled", true),
                Math.max(0.5, cfg.getDouble(b + "shield.ultimate.duration-seconds", 15.0)),
                Math.max(0.0, cfg.getDouble(b + "shield.ultimate.knockback", 1.2)),
                // Bow
                cfg.getBoolean(b + "bow.passive.enabled", true),
                Math.max(1, cfg.getInt(b + "bow.passive.shots-for-debuff", 3)),
                Math.max(0.5, cfg.getDouble(b + "bow.passive.debuff-duration-seconds", 10.0)),
                cfg.getBoolean(b + "bow.ultimate.enabled", true),
                Math.max(1, cfg.getInt(b + "bow.ultimate.laser-count", 3)),
                Math.max(0.5, cfg.getDouble(b + "bow.ultimate.laser-damage", 6.0)),
                Math.max(1.0, cfg.getDouble(b + "bow.ultimate.laser-range", 40.0)),
                // Crossbow
                cfg.getBoolean(b + "crossbow.passive.enabled", true),
                clamp(cfg.getDouble(b + "crossbow.passive.glow-chance", 0.30), 0.0, 1.0),
                Math.max(0.5, cfg.getDouble(b + "crossbow.passive.glow-duration-seconds", 5.0)),
                cfg.getBoolean(b + "crossbow.ultimate.enabled", true),
                Math.max(0.5, cfg.getDouble(b + "crossbow.ultimate.duration-seconds", 15.0)),
                Math.max(0, cfg.getInt(b + "crossbow.ultimate.power-level", 5)),
                Math.max(0, cfg.getInt(b + "crossbow.ultimate.quick-charge-level", 5)),
                // Mace
                cfg.getBoolean(b + "mace.passive.enabled", true),
                Math.max(0.0, cfg.getDouble(b + "mace.passive.attack-speed-bonus", 1.0)),
                cfg.getBoolean(b + "mace.ultimate.enabled", true),
                Math.max(0.5, cfg.getDouble(b + "mace.ultimate.duration-seconds", 30.0)),
                Math.max(0, cfg.getInt(b + "mace.ultimate.wind-burst-level", 2)),
                Math.max(0.0, cfg.getDouble(b + "mace.ultimate.wind-burst-impulse", 0.95)),
                // Spear
                cfg.getBoolean(b + "spear.passive.enabled", true),
                Math.max(0.1, cfg.getDouble(b + "spear.passive.target-attack-speed", 1.6)),
                Math.max(0.0, cfg.getDouble(b + "spear.passive.bonus-damage", 1.0)),
                cfg.getBoolean(b + "spear.ultimate.enabled", true),
                Math.max(0.5, cfg.getDouble(b + "spear.ultimate.duration-seconds", 10.0)),
                Math.max(0, cfg.getInt(b + "spear.ultimate.lunge-level", 3)),
                Math.max(0.1, cfg.getDouble(b + "spear.ultimate.dash-impulse", 1.35))
        );
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
