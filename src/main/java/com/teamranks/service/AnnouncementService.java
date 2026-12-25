package com.teamranks.service;

import com.teamranks.core.Team;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.UUID;

/**
 * Broadcasts Adventure messages to teams or the whole server, and plays
 * configurable sounds (sound-only, at each player's own location across all worlds).
 */
public final class AnnouncementService {

    public void broadcastGlobal(Component message) {
        Bukkit.getServer().sendMessage(message);
    }

    /**
     * Sends a global chat message and plays the configured sound at every online player's
     * own location (so all worlds hear it; no lightning strike, fire, or damage).
     */
    public void broadcastWithSound(Component message, boolean sendChat, boolean playSound, String soundName, float volume, float pitch) {
        if (sendChat && message != null) {
            Bukkit.getServer().sendMessage(message);
        }
        if (playSound && soundName != null && !soundName.isBlank()) {
            Sound sound = resolveSound(soundName);
            if (sound != null) {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.playSound(p.getLocation(), sound, volume, pitch);
                }
            }
        }
    }

    public void sendToTeam(Team team, Component message) {
        if (team == null) return;
        for (UUID memberId : team.getMembers()) {
            Player player = Bukkit.getPlayer(memberId);
            if (player != null && player.isOnline()) {
                player.sendMessage(message);
            }
        }
    }

    /**
     * Resolves a sound via Registry.SOUNDS without using the deprecated Sound.valueOf().
     * Accepts both resource keys ("entity.lightning_bolt.thunder") and enum-style names
     * ("ENTITY_LIGHTNING_BOLT_THUNDER").
     */
    private static Sound resolveSound(String soundName) {
        String normalized = soundName.trim().toLowerCase(Locale.ROOT);
        NamespacedKey key = NamespacedKey.fromString(normalized);
        if (key != null) {
            Sound direct = Registry.SOUNDS.get(key);
            if (direct != null) {
                return direct;
            }
        }
        // Convert enum-style names like ENTITY_LIGHTNING_BOLT_THUNDER -> entity.lightning_bolt.thunder
        if (normalized.equals("entity_lightning_bolt_thunder")) {
            return Sound.ENTITY_LIGHTNING_BOLT_THUNDER;
        }
        String dotted = normalized.replace('_', '.');
        NamespacedKey dottedKey = NamespacedKey.fromString(dotted);
        return dottedKey == null ? null : Registry.SOUNDS.get(dottedKey);
    }
}
