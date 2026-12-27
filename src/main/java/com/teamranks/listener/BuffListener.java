package com.teamranks.listener;

import com.teamranks.service.BuffService;
import com.teamranks.service.RewardService;
import com.teamranks.service.TabListService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectTypeCategory;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Applies health modifiers on join/respawn, scales beneficial potion durations
 * from potion causes only (with re-entry guard), and scales positive XP with fractional carry.
 */
public final class BuffListener implements Listener {

    private static final Set<EntityPotionEffectEvent.Cause> POTION_CAUSES = EnumSet.of(
            EntityPotionEffectEvent.Cause.POTION_DRINK,
            EntityPotionEffectEvent.Cause.POTION_SPLASH,
            EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD
    );

    private final Plugin plugin;
    private final BuffService buffs;
    private final RewardService rewards;
    private TabListService tabList;
    private final Set<UUID> potionReentryGuard = new HashSet<>();

    public BuffListener(Plugin plugin, BuffService buffs, RewardService rewards) {
        this.plugin = plugin;
        this.buffs = buffs;
        this.rewards = rewards;
    }

    public void setTabListService(TabListService tabList) {
        this.tabList = tabList;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        buffs.applyHealth(event.getPlayer());
        rewards.deliverPendingOnJoin(event.getPlayer());
        if (tabList != null) {
            tabList.refreshPlayer(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                buffs.applyHealth(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPotionEffect(EntityPotionEffectEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (!POTION_CAUSES.contains(event.getCause())) {
            return;
        }
        PotionEffect incoming = event.getNewEffect();
        if (incoming == null || incoming.isInfinite() || incoming.getDuration() <= 0) {
            return;
        }
        if (incoming.getType().getCategory() != PotionEffectTypeCategory.BENEFICIAL) {
            return;
        }
        UUID id = player.getUniqueId();
        if (!potionReentryGuard.add(id)) {
            return;
        }
        try {
            double mult = buffs.getPotionMultiplier(player);
            if (mult <= 1.0001) {
                return;
            }
            int scaledDuration = Math.max(1, (int) Math.round(incoming.getDuration() * mult));
            PotionEffect scaled = new PotionEffect(
                    incoming.getType(),
                    scaledDuration,
                    incoming.getAmplifier(),
                    incoming.isAmbient(),
                    incoming.hasParticles(),
                    incoming.hasIcon()
            );
            event.setCancelled(true);
            player.addPotionEffect(scaled);
        } finally {
            potionReentryGuard.remove(id);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onExpChange(PlayerExpChangeEvent event) {
        int amount = event.getAmount();
        if (amount <= 0) {
            return;
        }
        int scaled = buffs.applyXp(event.getPlayer(), amount);
        event.setAmount(scaled);
    }
}
