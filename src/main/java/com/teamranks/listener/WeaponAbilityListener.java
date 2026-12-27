package com.teamranks.listener;

import com.teamranks.config.AbilitiesConfig;
import com.teamranks.core.WeaponAbilityState;
import com.teamranks.core.WeaponAbilityState.WeaponType;
import com.teamranks.service.WeaponAbilityService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CrossbowMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Handles activation (sneak + swap-hands F) and all 8 weapon passive/ultimate hooks.
 * Ally and teammate hits never trigger abilities.
 */
public final class WeaponAbilityListener implements Listener {

    private static final List<PotionEffectType> BOW_DEBUFFS = List.of(
            PotionEffectType.SLOWNESS,
            PotionEffectType.WEAKNESS,
            PotionEffectType.POISON,
            PotionEffectType.BLINDNESS
    );

    private final Plugin plugin;
    private final WeaponAbilityService abilities;
    private final NamespacedKey bowDebuffKey;
    private final NamespacedKey crossbowPassKey;
    private final NamespacedKey crossbowUltKey;
    private final Random random = new Random();
    private final Set<UUID> shieldBypassGuard = new HashSet<>();
    private final Map<UUID, Long> lastDashMillis = new HashMap<>();

    public WeaponAbilityListener(Plugin plugin, WeaponAbilityService abilities) {
        this.plugin = plugin;
        this.abilities = abilities;
        this.bowDebuffKey = new NamespacedKey(plugin, "bow_debuff_arrow");
        this.crossbowPassKey = new NamespacedKey(plugin, "crossbow_passive_arrow");
        this.crossbowUltKey = new NamespacedKey(plugin, "crossbow_ult_arrow");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        if (player.isSneaking() && abilities.tryActivateUltimate(player)) {
            event.setCancelled(true);
            return;
        }
        // Recompute held modifiers after the hand swap completes
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                abilities.applyHeldModifiers(player, System.currentTimeMillis());
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemHeld(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        // Schedule 1 tick later so PlayerInventory#getItemInMainHand() returns the NEW slot item!
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                abilities.applyHeldModifiers(player, System.currentTimeMillis());
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (abilities.getState().isStunned(event.getPlayer().getUniqueId(), System.currentTimeMillis())) {
            if (event.getFrom().distanceSquared(event.getTo()) > 0.0001) {
                event.setTo(event.getFrom().setDirection(event.getTo().getDirection()));
            }
        }
    }

    /**
     * NOTE: Do NOT set ignoreCancelled = true here! Paper pre-cancels PlayerInteractEvent
     * for RIGHT_CLICK_AIR, which would silently drop Spear dash & Crossbow instant reload!
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player p = event.getPlayer();
        long now = System.currentTimeMillis();
        ItemStack hand = p.getInventory().getItemInMainHand();
        WeaponType weapon = WeaponAbilityService.classify(hand.getType());
        if (weapon == null) {
            return;
        }

        AbilitiesConfig cfg = abilities.getConfig();
        UUID id = p.getUniqueId();

        // Spear Ultimate: Lunge III dash forward with no cooldown for 10s
        if (weapon == WeaponType.SPEAR && cfg.spearUltimateEnabled()
                && abilities.getState().isUltimateActive(id, WeaponType.SPEAR, now)) {
            long last = lastDashMillis.getOrDefault(id, 0L);
            if (now - last >= 150L) { // Tiny anti-double-packet guard (still feels instant/no cooldown)
                lastDashMillis.put(id, now);
                abilities.performSpearDash(p);
            }
            return;
        }

        // Crossbow Ultimate: instant Quick Charge V reload without permanently enchanting item
        if (weapon == WeaponType.CROSSBOW && cfg.crossbowUltimateEnabled()
                && abilities.getState().isUltimateActive(id, WeaponType.CROSSBOW, now)
                && hand.getItemMeta() instanceof CrossbowMeta meta && !meta.hasChargedProjectiles()) {
            if (p.getInventory().contains(Material.ARROW)) {
                p.getInventory().removeItem(new ItemStack(Material.ARROW, 1));
                meta.addChargedProjectile(new ItemStack(Material.ARROW));
                hand.setItemMeta(meta);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShootBow(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player shooter)) {
            return;
        }
        if (!(event.getProjectile() instanceof AbstractArrow arrow)) {
            return;
        }
        AbilitiesConfig cfg = abilities.getConfig();
        UUID id = shooter.getUniqueId();
        long now = System.currentTimeMillis();
        WeaponType weapon = WeaponAbilityService.classify(event.getBow() == null ? null : event.getBow().getType());

        if (weapon == WeaponType.BOW && abilities.hasPassiveAccess(id, WeaponType.BOW) && cfg.bowPassiveEnabled()) {
            if (abilities.getState().recordBowShotAndShouldDebuff(id, cfg.bowShotsForDebuff())) {
                arrow.getPersistentDataContainer().set(bowDebuffKey, PersistentDataType.BYTE, (byte) 1);
            }
        } else if (weapon == WeaponType.CROSSBOW) {
            if (abilities.hasPassiveAccess(id, WeaponType.CROSSBOW) && cfg.crossbowPassiveEnabled()) {
                arrow.getPersistentDataContainer().set(crossbowPassKey, PersistentDataType.BYTE, (byte) 1);
            }
            if (abilities.getState().isUltimateActive(id, WeaponType.CROSSBOW, now) && cfg.crossbowUltimateEnabled()) {
                arrow.getPersistentDataContainer().set(crossbowUltKey, PersistentDataType.BYTE, (byte) 1);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof AbstractArrow arrow) || !(event.getHitEntity() instanceof LivingEntity target)) {
            return;
        }
        if (!(arrow.getShooter() instanceof Player shooter)) {
            return;
        }
        if (target instanceof Player tp && abilities.areAlliesOrTeammates(shooter.getUniqueId(), tp.getUniqueId())) {
            return;
        }
        AbilitiesConfig cfg = abilities.getConfig();
        if (arrow.getPersistentDataContainer().has(bowDebuffKey, PersistentDataType.BYTE)) {
            PotionEffectType type = BOW_DEBUFFS.get(random.nextInt(BOW_DEBUFFS.size()));
            int ticks = (int) Math.round(cfg.bowDebuffDurationSeconds() * 20.0);
            target.addPotionEffect(new PotionEffect(type, ticks, 0));
        }
        if (arrow.getPersistentDataContainer().has(crossbowPassKey, PersistentDataType.BYTE)) {
            if (random.nextDouble() < cfg.crossbowGlowChance()) {
                int ticks = (int) Math.round(cfg.crossbowGlowDurationSeconds() * 20.0);
                target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, ticks, 0));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamageByEntity(EntityDamageByEntityEvent event) {
        long now = System.currentTimeMillis();
        AbilitiesConfig cfg = abilities.getConfig();

        // Guard against recursive shield-bypass damage call
        if (event.getEntity() instanceof Player p && shieldBypassGuard.contains(p.getUniqueId())) {
            return;
        }

        // Block stunned attackers
        if (event.getDamager() instanceof Player stunned && abilities.getState().isStunned(stunned.getUniqueId(), now)) {
            event.setCancelled(true);
            return;
        }

        // Shield Ultimate bubble: no damage taken, attackers knocked away
        if (event.getEntity() instanceof Player defender && cfg.shieldUltimateEnabled()
                && abilities.getState().isUltimateActive(defender.getUniqueId(), WeaponType.SHIELD, now)) {
            event.setCancelled(true);
            if (event.getDamager() instanceof LivingEntity attacker && !attacker.getUniqueId().equals(defender.getUniqueId())) {
                Vector push = attacker.getLocation().toVector().subtract(defender.getLocation().toVector()).normalize();
                push.multiply(cfg.shieldUltimateKnockback()).setY(0.35);
                attacker.setVelocity(push);
            }
            return;
        }

        // Crossbow projectile Power V scaling & shield bypass
        if (event.getDamager() instanceof AbstractArrow arrow && arrow.getShooter() instanceof Player shooter) {
            if (event.getEntity() instanceof Player tp && abilities.areAlliesOrTeammates(shooter.getUniqueId(), tp.getUniqueId())) {
                return;
            }
            if (arrow.getPersistentDataContainer().has(crossbowUltKey, PersistentDataType.BYTE) && cfg.crossbowUltimateEnabled()) {
                double mult = 1.0 + 0.25 * (cfg.crossbowUltimatePowerLevel() + 1);
                event.setDamage(event.getDamage() * mult);
            }
            if (arrow.getPersistentDataContainer().has(crossbowPassKey, PersistentDataType.BYTE) && cfg.crossbowPassiveEnabled()) {
                if (event.getEntity() instanceof Player victim && victim.isBlocking()) {
                    // Bypass blocking reduction while preserving shooter attribution/knockback
                    double raw = event.getDamage();
                    event.setCancelled(true);
                    UUID vid = victim.getUniqueId();
                    if (shieldBypassGuard.add(vid)) {
                        try {
                            victim.damage(raw, shooter);
                        } finally {
                            shieldBypassGuard.remove(vid);
                        }
                    }
                }
            }
            return;
        }

        if (!(event.getDamager() instanceof Player attacker)) {
            return;
        }
        UUID atkId = attacker.getUniqueId();
        if (event.getEntity() instanceof Player tp && abilities.areAlliesOrTeammates(atkId, tp.getUniqueId())) {
            return;
        }
        WeaponType held = WeaponAbilityService.classify(attacker.getInventory().getItemInMainHand().getType());
        if (held == null) {
            return;
        }

        boolean hasPassive = abilities.hasPassiveAccess(atkId, held);
        boolean naturalCrit = event.isCritical();
        double dmg = event.getDamage();

        switch (held) {
            case SWORD -> {
                boolean ult = abilities.getState().isUltimateActive(atkId, WeaponType.SWORD, now) && cfg.swordUltimateEnabled();
                boolean comboCrit = hasPassive && cfg.swordPassiveEnabled() && abilities.getState().recordSwordHitAndShouldForceCrit(
                        atkId, now, cfg.swordComboHits(), Math.round(cfg.swordComboMaxGapSeconds() * 1000.0)
                );
                dmg = WeaponAbilityState.applyCritMultiplier(dmg, naturalCrit, ult || comboCrit, cfg.forcedCritMultiplier());
                event.setDamage(dmg);
            }
            case AXE -> {
                if (naturalCrit) {
                    if (abilities.getState().isUltimateActive(atkId, WeaponType.AXE, now) && cfg.axeUltimateEnabled()) {
                        event.setDamage((dmg / 1.5) * cfg.axeUltimateCritMultiplier());
                    }
                    if (hasPassive && cfg.axePassiveEnabled() && event.getEntity() instanceof Player target) {
                        if (abilities.getState().recordAxeCritAndShouldStun(atkId, cfg.axeCritsForStun())) {
                            abilities.getState().stun(target.getUniqueId(), now, Math.round(cfg.axeStunDurationSeconds() * 1000.0));
                        }
                    }
                }
            }
            case TRIDENT -> {
                if (hasPassive && cfg.tridentPassiveEnabled()) {
                    dmg = Math.max(dmg, cfg.tridentPassiveMeleeDamage());
                    if (event.getEntity() instanceof Player target && cfg.tridentShieldDisableTicks() > 0) {
                        target.setCooldown(Material.SHIELD, cfg.tridentShieldDisableTicks());
                    }
                }
                if (abilities.getState().isUltimateActive(atkId, WeaponType.TRIDENT, now) && cfg.tridentUltimateEnabled()) {
                    dmg += cfg.tridentUltimateBonusDamage();
                    event.getEntity().getWorld().strikeLightningEffect(event.getEntity().getLocation());
                }
                event.setDamage(dmg);
            }
            case MACE -> {
                if (abilities.getState().isUltimateActive(atkId, WeaponType.MACE, now) && cfg.maceUltimateEnabled()) {
                    abilities.performWindBurst(attacker);
                }
            }
            default -> {
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAnyDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player defender)) {
            return;
        }
        UUID id = defender.getUniqueId();
        long now = System.currentTimeMillis();
        AbilitiesConfig cfg = abilities.getConfig();

        // Shield Ultimate bubble blocks all damage
        if (cfg.shieldUltimateEnabled() && abilities.getState().isUltimateActive(id, WeaponType.SHIELD, now)) {
            event.setCancelled(true);
            return;
        }

        // Shield Passive: 20% less damage while shield is disabled (on cooldown)
        if (cfg.shieldPassiveEnabled() && abilities.hasPassiveAccess(id, WeaponType.SHIELD) && defender.getCooldown(Material.SHIELD) > 0) {
            event.setDamage(event.getDamage() * (1.0 - cfg.shieldPassiveDamageReduction()));
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        abilities.clearPlayer(event.getEntity());
        lastDashMillis.remove(event.getEntity().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        abilities.clearPlayer(event.getPlayer());
        lastDashMillis.remove(event.getPlayer().getUniqueId());
    }
}
