package com.teamranks.service;

import com.teamranks.core.Team;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Broadcasts Adventure messages to teams or the whole server.
 */
public final class AnnouncementService {

    public void broadcastGlobal(Component message) {
        Bukkit.getServer().sendMessage(message);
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
}
