package com.teamranks.service;

import com.teamranks.config.AbilitiesConfig;
import com.teamranks.config.Messages;
import com.teamranks.config.PluginConfig;
import com.teamranks.core.Team;
import com.teamranks.core.WeaponAbilityState;
import com.teamranks.core.WeaponAbilityState.WeaponType;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.Optional;
import java.util.UUID;

/**
 * Manages runtime execution of Phase 9.5 weapon abilities (passives & ultimates),
 * temporary attribute modifiers, action-bar cooldowns, laser rays, and bubble particles.
 * Never permanently enchants or mutates any player's item.
 */
public final class WeaponAbilityService {

    private final Plugin plugin;
    private final TeamService teams;
    private final CombatService combat;
    private final WeaponAbilityState state = new WeaponAbilityState();
    private final NamespacedKey speedModKey;
    private final NamespacedKey damageModKey;

    private volatile PluginConfig pluginConfig;
    private volatile AbilitiesConfig cfg;
    private Messages messages;
    private BukkitTask tickTask;

    public WeaponAbilityService(
            Plugin plugin,
            TeamService teams,
            CombatService combat,
            PluginConfig pluginConfig,
            AbilitiesConfig cfg,
            Messages messages
    ) {
        this.plugin = plugin;
        this.teams = teams;
        this.combat = combat;
        this.pluginConfig = pluginConfig;
        this.cfg = cfg;
        this.messages = messages;
        this.speedModKey = new NamespacedKey(plugin, "ability_attack_speed");
        this.damageModKey = new NamespacedKey(plugin, "ability_attack_damage");
    }

    public void setConfig(PluginConfig pluginConfig, AbilitiesConfig cfg, Messages messages) {
        this.pluginConfig = pluginConfig;
        this.cfg = cfg;
        this.messages = messages;
        recalculateAllModifiers();
    }

    public AbilitiesConfig getConfig() {
        return cfg;
    }

    public WeaponAbilityState getState() {
        return state;
    }

    public void startScheduler() {
        stopScheduler();
        this.tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 4L, 10L);
    }

    public void stopScheduler() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        removeAllModifiers();
        state.clearAll();
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            if (!hasAnyPassiveOrUltimateRank(id)) {
                clearPlayer(p);
                continue;
            }
            applyHeldModifiers(p, now);

            WeaponAbilityState.ActiveUltimate active = state.getActiveUltimate(id, now);
            if (active != null) {
                long remSec = Math.max(1L, (active.expiresAtMillis() - now + 999L) / 1000L);
                p.sendActionBar(messages.parse("<gold><bold>" + active.weapon().name() + " ULT</bold></gold> <yellow>" + remSec + "s</yellow>"));
                if (active.weapon() == WeaponType.SHIELD) {
                    spawnShieldBubble(p);
                }
            } else if (state.isOnCooldown(id, now)) {
                long remSec = Math.max(1L, (state.getCooldownRemainingMillis(id, now) + 999L) / 1000L);
                p.sendActionBar(messages.parse("<gray>Ultimate cooldown:</gray> <aqua>" + remSec + "s</aqua>"));
            }
        }
    }

    public boolean isSystemActive() {
        return cfg.enabled() && teams.isRunning();
    }

    private boolean hasAnyPassiveOrUltimateRank(UUID playerId) {
        if (!isSystemActive()) return false;
        Optional<Team> opt = teams.getTeamOf(playerId);
        if (opt.isEmpty()) return false;
        int rank = teams.getRank(opt.get().getId());
        if (rank <= 0) return false;
        return cfg.passivesApplyToAllUnlistedRanked()
                || WeaponAbilityState.hasPassiveAccess(rank, cfg.passiveRanks(), cfg.ultimateRanks())
                || WeaponAbilityState.hasUltimateAccess(rank, cfg.ultimateRanks());
    }

    public boolean hasUltimateAccess(UUID playerId) {
        if (!isSystemActive()) return false;
        Optional<Team> opt = teams.getTeamOf(playerId);
        if (opt.isEmpty()) return false;
        int rank = teams.getRank(opt.get().getId());
        return WeaponAbilityState.hasUltimateAccess(rank, cfg.ultimateRanks());
    }

    public boolean hasUltimateAccess(UUID playerId, WeaponType weapon) {
        if (!hasUltimateAccess(playerId)) return false;
        if (!cfg.teamChoiceEnabled()) return true;
        return teams.getTeamOf(playerId).map(t -> t.getChosenWeapon() == weapon).orElse(false);
    }

    public boolean hasPassiveAccess(UUID playerId) {
        if (!isSystemActive()) return false;
        Optional<Team> opt = teams.getTeamOf(playerId);
        if (opt.isEmpty()) return false;
        int rank = teams.getRank(opt.get().getId());
        if (rank <= 0) return false;
        if (cfg.passivesApplyToAllUnlistedRanked()) {
            return true;
        }
        return WeaponAbilityState.hasPassiveAccess(rank, cfg.passiveRanks(), cfg.ultimateRanks());
    }

    public boolean hasPassiveAccess(UUID playerId, WeaponType weapon) {
        if (!hasPassiveAccess(playerId)) return false;
        if (!cfg.teamChoiceEnabled() || !cfg.teamChoiceRestrictPassives()) return true;
        return teams.getTeamOf(playerId).map(t -> t.getChosenWeapon() == weapon).orElse(false);
    }

    public boolean areAlliesOrTeammates(UUID a, UUID b) {
        if (a == null || b == null) return false;
        if (a.equals(b)) return true;
        Optional<Team> ta = teams.getTeamOf(a);
        Optional<Team> tb = teams.getTeamOf(b);
        if (ta.isEmpty() || tb.isEmpty()) return false;
        if (ta.get().getId().equals(tb.get().getId())) return true;
        return teams.areAllied(ta.get().getId(), tb.get().getId());
    }

    public boolean tryActivateUltimate(Player player) {
        WeaponType main = classify(player.getInventory().getItemInMainHand().getType());
        WeaponType off = classify(player.getInventory().getItemInOffHand().getType());
        WeaponType chosen = (main != null && main != WeaponType.SHIELD) ? main
                : (main == WeaponType.SHIELD || off == WeaponType.SHIELD ? WeaponType.SHIELD : null);
        if (chosen == null) {
            return false;
        }

        if (!cfg.enabled()) {
            return false;
        }
        if (!teams.isRunning()) {
            player.sendActionBar(messages.parse("<red>Start a mode first (<gold>/tr start points|wipe</gold>) to use abilities!</red>"));
            return true;
        }

        UUID id = player.getUniqueId();
        Optional<Team> teamOpt = teams.getTeamOf(id);
        if (teamOpt.isEmpty()) {
            player.sendActionBar(messages.parse("<red>Join a team to use weapon abilities!</red>"));
            return true;
        }
        if (!hasUltimateAccess(id)) {
            player.sendActionBar(messages.parse("<red>Ultimates require rank <yellow>" + cfg.ultimateRanks() + "</yellow>!</red>"));
            return true;
        }

        long now = System.currentTimeMillis();
        if (state.isOnCooldown(id, now)) {
            long remSec = Math.max(1L, (state.getCooldownRemainingMillis(id, now) + 999L) / 1000L);
            player.sendActionBar(messages.parse("<red>Ultimate on cooldown:</red> <yellow>" + remSec + "s</yellow>"));
            return true;
        }

        // Team weapon choice check (when enabled)
        if (cfg.teamChoiceEnabled()) {
            WeaponType teamWeapon = teamOpt.get().getChosenWeapon();
            if (teamWeapon == null) {
                player.sendActionBar(messages.parse("<red>Your team owner must pick a weapon first: <gold>/tr weapon</gold></red>"));
                return true;
            }
            if (teamWeapon != chosen) {
                player.sendActionBar(messages.parse("<red>Your team's weapon is <gold>" + teamWeapon.name() + "</gold>!</red>"));
                return true;
            }
        }

        // Sword ultimate dual-wield requirement
        if (chosen == WeaponType.SWORD && cfg.swordUltimateRequireDualWield() && off != WeaponType.SWORD) {
            player.sendActionBar(messages.parse("<red>Hold a sword in each hand for Sword ultimate!</red>"));
            return true;
        }

        if (!isUltimateEnabled(chosen)) {
            player.sendActionBar(messages.parse("<red>" + chosen.name() + " ultimate is disabled in config.</red>"));
            return true;
        }

        int rosterSize = teamOpt.get().getRosterSize();
        long cooldownMs = WeaponAbilityState.computeCooldownMillis(
                cfg.ultimateBaseCooldownSeconds(),
                rosterSize,
                pluginConfig.rosterSizePenalty()
        );
        state.startCooldown(id, now, cooldownMs);

        if (chosen == WeaponType.BOW) {
            fireBowLasers(player);
            return true;
        }

        long durationMs = Math.round(getUltimateDurationSeconds(chosen) * 1000.0);
        state.activateUltimate(id, chosen, now, durationMs);
        applyHeldModifiers(player, now);
        player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.4f, 1.6f);
        player.sendActionBar(messages.parse("<gold><bold>Activated " + chosen.name() + " Ultimate!</bold></gold>"));
        return true;
    }

    public void fireBowLasers(Player shooter) {
        int count = cfg.bowLaserCount();
        double damage = cfg.bowLaserDamage();
        double range = cfg.bowLaserRange();
        World world = shooter.getWorld();
        Location eye = shooter.getEyeLocation();
        Vector forward = eye.getDirection().normalize();

        for (int i = 0; i < count; i++) {
            double yawOffset = (i - (count - 1) / 2.0) * 0.08;
            Vector dir = forward.clone().rotateAroundY(yawOffset).normalize();
            RayTraceResult hit = world.rayTrace(
                    eye,
                    dir,
                    range,
                    org.bukkit.FluidCollisionMode.NEVER,
                    true,
                    0.35,
                    e -> e instanceof LivingEntity && !e.getUniqueId().equals(shooter.getUniqueId())
            );
            double dist = range;
            if (hit != null && hit.getHitPosition() != null) {
                dist = hit.getHitPosition().distance(eye.toVector());
                Entity hitEntity = hit.getHitEntity();
                if (hitEntity instanceof LivingEntity living) {
                    if (!(living instanceof Player target) || !areAlliesOrTeammates(shooter.getUniqueId(), target.getUniqueId())) {
                        if (living instanceof Player target) {
                            combat.recordEnemyHit(target.getUniqueId(), shooter.getUniqueId());
                        }
                        living.damage(damage, shooter);
                    }
                }
            }
            for (double d = 1.0; d <= dist; d += 0.75) {
                Location pt = eye.clone().add(dir.clone().multiply(d));
                world.spawnParticle(Particle.END_ROD, pt, 1, 0, 0, 0, 0);
            }
        }
        world.playSound(eye, Sound.ENTITY_BLAZE_SHOOT, 1.0f, 1.8f);
    }

    /**
     * Applies temporary ATTACK_SPEED and ATTACK_DAMAGE modifiers relative to the player's
     * EFFECTIVE held-item attribute value (not baseValue 4.0!) so weapon modifiers never
     * double-subtract or break attack cooldowns.
     */
    public void applyHeldModifiers(Player player, long now) {
        AttributeInstance speed = player.getAttribute(Attribute.ATTACK_SPEED);
        AttributeInstance dmg = player.getAttribute(Attribute.ATTACK_DAMAGE);
        if (speed == null || dmg == null) return;

        removeModifier(speed, speedModKey);
        removeModifier(dmg, damageModKey);

        UUID id = player.getUniqueId();
        WeaponType held = classify(player.getInventory().getItemInMainHand().getType());
        if (held == null) {
            return;
        }

        // Effective attack speed INCLUDING the held weapon's own vanilla modifier
        double effectiveSpeed = Math.max(0.1, speed.getValue());

        switch (held) {
            case SWORD -> {
                if (state.isUltimateActive(id, WeaponType.SWORD, now) && cfg.swordUltimateEnabled()) {
                    // Exact +50% on top of current sword attack speed (e.g. 1.6 -> 2.4)
                    double bonus = effectiveSpeed * cfg.swordUltimateAttackSpeedBonus();
                    speed.addModifier(new AttributeModifier(speedModKey, bonus, AttributeModifier.Operation.ADD_NUMBER));
                }
            }
            case MACE -> {
                if (state.isUltimateActive(id, WeaponType.MACE, now) && cfg.maceUltimateEnabled()) {
                    // Remove attack cooldown bar completely
                    speed.addModifier(new AttributeModifier(speedModKey, 100.0, AttributeModifier.Operation.ADD_NUMBER));
                } else if (hasPassiveAccess(id, WeaponType.MACE) && cfg.macePassiveEnabled()) {
                    // Double effective attack speed (halves cooldown, e.g. 0.6 -> 1.2)
                    double bonus = effectiveSpeed * cfg.macePassiveAttackSpeedBonus();
                    speed.addModifier(new AttributeModifier(speedModKey, bonus, AttributeModifier.Operation.ADD_NUMBER));
                }
            }
            case SPEAR -> {
                if (hasPassiveAccess(id, WeaponType.SPEAR) && cfg.spearPassiveEnabled()) {
                    // Match target sword attack speed (1.6) relative to effectiveSpeed so it never drops to 0!
                    double delta = cfg.spearPassiveTargetAttackSpeed() - effectiveSpeed;
                    if (Math.abs(delta) > 0.01) {
                        speed.addModifier(new AttributeModifier(speedModKey, delta, AttributeModifier.Operation.ADD_NUMBER));
                    }
                    if (cfg.spearPassiveBonusDamage() > 0.0) {
                        dmg.addModifier(new AttributeModifier(damageModKey, cfg.spearPassiveBonusDamage(), AttributeModifier.Operation.ADD_NUMBER));
                    }
                }
            }
            default -> {
            }
        }
    }

    public void performSpearDash(Player player) {
        Vector dir = player.getLocation().getDirection().normalize();
        Vector dash = dir.multiply(cfg.spearUltimateDashImpulse());
        dash.setY(Math.max(0.25, dash.getY()));
        player.setVelocity(dash);
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_2, 0.8f, 1.3f);
        player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 8, 0.2, 0.2, 0.2, 0.05);
    }

    public void performWindBurst(Player attacker) {
        Vector v = attacker.getVelocity();
        v.setY(Math.max(v.getY(), cfg.maceUltimateWindBurstImpulse()));
        attacker.setVelocity(v);
        attacker.getWorld().spawnParticle(Particle.GUST_EMITTER_SMALL, attacker.getLocation(), 1, 0, 0, 0, 0);
        attacker.getWorld().playSound(attacker.getLocation(), Sound.ENTITY_WIND_CHARGE_WIND_BURST, 0.9f, 1.0f);
    }

    public void clearPlayer(Player player) {
        UUID id = player.getUniqueId();
        state.clearPlayer(id);
        AttributeInstance speed = player.getAttribute(Attribute.ATTACK_SPEED);
        AttributeInstance dmg = player.getAttribute(Attribute.ATTACK_DAMAGE);
        if (speed != null) removeModifier(speed, speedModKey);
        if (dmg != null) removeModifier(dmg, damageModKey);
    }

    public void recalculateAllModifiers() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (cfg.teamChoiceEnabled()) {
                WeaponAbilityState.ActiveUltimate active = state.getActiveUltimate(p.getUniqueId(), now);
                if (active != null) {
                    WeaponType teamWeapon = teams.getTeamOf(p.getUniqueId()).map(Team::getChosenWeapon).orElse(null);
                    if (teamWeapon != active.weapon()) {
                        state.clearUltimate(p.getUniqueId());
                    }
                }
            }
            applyHeldModifiers(p, now);
        }
    }

    public void removeAllModifiers() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            AttributeInstance speed = p.getAttribute(Attribute.ATTACK_SPEED);
            AttributeInstance dmg = p.getAttribute(Attribute.ATTACK_DAMAGE);
            if (speed != null) removeModifier(speed, speedModKey);
            if (dmg != null) removeModifier(dmg, damageModKey);
        }
    }

    private void spawnShieldBubble(Player p) {
        Location center = p.getLocation().add(0, 1.0, 0);
        World w = p.getWorld();
        for (int i = 0; i < 10; i++) {
            double angle = (Math.PI * 2.0 * i) / 10.0;
            double x = Math.cos(angle) * 1.4;
            double z = Math.sin(angle) * 1.4;
            w.spawnParticle(Particle.END_ROD, center.clone().add(x, 0, z), 1, 0, 0, 0, 0);
        }
    }

    private boolean isUltimateEnabled(WeaponType weapon) {
        return switch (weapon) {
            case SWORD -> cfg.swordUltimateEnabled();
            case AXE -> cfg.axeUltimateEnabled();
            case TRIDENT -> cfg.tridentUltimateEnabled();
            case SHIELD -> cfg.shieldUltimateEnabled();
            case BOW -> cfg.bowUltimateEnabled();
            case CROSSBOW -> cfg.crossbowUltimateEnabled();
            case MACE -> cfg.maceUltimateEnabled();
            case SPEAR -> cfg.spearUltimateEnabled();
        };
    }

    private double getUltimateDurationSeconds(WeaponType weapon) {
        return switch (weapon) {
            case SWORD -> cfg.swordUltimateDurationSeconds();
            case AXE -> cfg.axeUltimateDurationSeconds();
            case TRIDENT -> cfg.tridentUltimateDurationSeconds();
            case SHIELD -> cfg.shieldUltimateDurationSeconds();
            case BOW -> 0.0;
            case CROSSBOW -> cfg.crossbowUltimateDurationSeconds();
            case MACE -> cfg.maceUltimateDurationSeconds();
            case SPEAR -> cfg.spearUltimateDurationSeconds();
        };
    }

    private static void removeModifier(AttributeInstance attr, NamespacedKey key) {
        for (AttributeModifier mod : attr.getModifiers()) {
            if (key.equals(mod.getKey())) {
                attr.removeModifier(mod);
            }
        }
    }

    public static WeaponType classify(Material mat) {
        if (mat == null || mat.isAir()) return null;
        String name = mat.name();
        if (name.endsWith("_SWORD")) return WeaponType.SWORD;
        if (name.endsWith("_AXE")) return WeaponType.AXE;
        if (name.endsWith("_SPEAR")) return WeaponType.SPEAR;
        return switch (mat) {
            case TRIDENT -> WeaponType.TRIDENT;
            case SHIELD -> WeaponType.SHIELD;
            case BOW -> WeaponType.BOW;
            case CROSSBOW -> WeaponType.CROSSBOW;
            case MACE -> WeaponType.MACE;
            default -> null;
        };
    }
}
