package com.teamranks.service;

import com.teamranks.config.Messages;
import com.teamranks.config.PluginConfig;
import com.teamranks.core.TeamLocation;
import com.teamranks.core.TeleportWarmupTracker;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Handles /tr home and /tr warp teleports with warm-up, combat-tag blocking,
 * hit-cancel support, and salted SHA-256 warp passwords.
 */
public final class TeleportService {

    private static final SecureRandom RNG = new SecureRandom();

    private final Plugin plugin;
    private final TeleportWarmupTracker tracker = new TeleportWarmupTracker();
    private volatile PluginConfig config;
    private Messages messages;
    private BukkitTask tickTask;

    // Optional combat tag predicate (wired by CombatService in Phase 7)
    private Predicate<UUID> combatTagCheck = id -> false;

    public TeleportService(Plugin plugin, PluginConfig config, Messages messages) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
    }

    public void setConfig(PluginConfig config, Messages messages) {
        this.config = config;
        this.messages = messages;
    }

    public void setCombatTagCheck(Predicate<UUID> combatTagCheck) {
        this.combatTagCheck = combatTagCheck == null ? (id -> false) : combatTagCheck;
    }

    public void start() {
        stop();
        this.tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, 10L);
    }

    public void stop() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        tracker.clear();
    }

    public boolean requestTeleport(Player player, TeamLocation dest, String label) {
        if (combatTagCheck.test(player.getUniqueId())) {
            player.sendMessage(messages.raw("<red>You cannot teleport while combat tagged.</red>"));
            return false;
        }
        long warmupSec = config.teleportWarmupSeconds();
        if (warmupSec <= 0) {
            return executeNow(player, dest, label);
        }
        tracker.start(player.getUniqueId(), dest, System.currentTimeMillis(), warmupSec * 1000L, label);
        player.sendMessage(messages.raw("<gray>Teleporting to <yellow>" + label + "</yellow> in <aqua>"
                + warmupSec + "s</aqua>. Do not take damage.</gray>"));
        return true;
    }

    public void cancelOnHit(UUID playerId) {
        if (tracker.cancel(playerId)) {
            Player p = Bukkit.getPlayer(playerId);
            if (p != null && p.isOnline()) {
                p.sendMessage(messages.raw("<red>Teleport cancelled because you took damage.</red>"));
            }
        }
    }

    public boolean hasPending(UUID playerId) {
        return tracker.hasPending(playerId);
    }

    public void cancelSilent(UUID playerId) {
        tracker.cancel(playerId);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (TeleportWarmupTracker.PendingTeleport tp : tracker.popReady(now)) {
            Player p = Bukkit.getPlayer(tp.playerId());
            if (p == null || !p.isOnline()) continue;
            if (combatTagCheck.test(tp.playerId())) {
                p.sendMessage(messages.raw("<red>Teleport cancelled because you are combat tagged.</red>"));
                continue;
            }
            executeNow(p, tp.destination(), tp.label());
        }
    }

    private boolean executeNow(Player player, TeamLocation dest, String label) {
        World world = Bukkit.getWorld(dest.worldName());
        if (world == null) {
            player.sendMessage(messages.raw("<red>World '" + dest.worldName() + "' is not loaded.</red>"));
            return false;
        }
        Location loc = new Location(world, dest.x(), dest.y(), dest.z(), dest.yaw(), dest.pitch());
        player.teleportAsync(loc).thenAccept(ok -> {
            if (ok) {
                player.sendMessage(messages.raw("<green>Teleported to <yellow>" + label + "</yellow>.</green>"));
            }
        });
        return true;
    }

    public static TeamLocation fromBukkit(Location loc) {
        return new TeamLocation(loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
    }

    public static String hashPassword(String plain) {
        byte[] salt = new byte[16];
        RNG.nextBytes(salt);
        String saltB64 = Base64.getEncoder().encodeToString(salt);
        String digest = sha256(saltB64 + ":" + plain);
        return saltB64 + "$" + digest;
    }

    public static boolean verifyPassword(String storedHash, String candidate) {
        if (storedHash == null || storedHash.isBlank()) return true;
        if (candidate == null) return false;
        int sep = storedHash.indexOf('$');
        if (sep <= 0) return false;
        String saltB64 = storedHash.substring(0, sep);
        String expected = storedHash.substring(sep + 1);
        String actual = sha256(saltB64 + ":" + candidate);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8)
        );
    }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
