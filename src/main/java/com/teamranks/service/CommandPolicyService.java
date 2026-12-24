package com.teamranks.service;

import com.teamranks.config.Messages;
import com.teamranks.config.PluginConfig;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Enforces per-command permission nodes, cooldowns, and (when Vault is hooked in Phase 3) costs.
 */
public final class CommandPolicyService {

    private volatile PluginConfig config;
    // key: subcommand -> (playerUuid -> expiryMillis)
    private final Map<String, Map<UUID, Long>> cooldowns = new HashMap<>();

    public CommandPolicyService(PluginConfig config) {
        this.config = config;
    }

    public void setConfig(PluginConfig config) {
        this.config = config;
    }

    public boolean checkPermission(CommandSender sender, String permission, Messages msg) {
        if (sender.hasPermission(permission) || sender.hasPermission("teamranks.admin")) {
            return true;
        }
        msg.send(sender, "no-permission");
        return false;
    }

    public boolean checkCooldown(Player player, String subcommand, Messages msg) {
        String key = subcommand.toLowerCase(Locale.ROOT);
        long durationSec = config.getCommandCooldown(key);
        if (durationSec <= 0 || player.hasPermission("teamranks.admin")) {
            return true;
        }
        long now = System.currentTimeMillis();
        Map<UUID, Long> perPlayer = cooldowns.get(key);
        if (perPlayer != null) {
            Long expiry = perPlayer.get(player.getUniqueId());
            if (expiry != null && expiry > now) {
                long remSec = Math.max(1L, (expiry - now + 999L) / 1000L);
                msg.send(player, "command-cooldown", Map.of("time", Messages.formatDuration(remSec)));
                return false;
            }
        }
        return true;
    }

    public void markUsed(Player player, String subcommand) {
        String key = subcommand.toLowerCase(Locale.ROOT);
        long durationSec = config.getCommandCooldown(key);
        if (durationSec <= 0 || player.hasPermission("teamranks.admin")) {
            return;
        }
        cooldowns.computeIfAbsent(key, k -> new HashMap<>())
                .put(player.getUniqueId(), System.currentTimeMillis() + durationSec * 1000L);
    }
}
