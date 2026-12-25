package com.teamranks.listener;

import com.teamranks.config.Messages;
import com.teamranks.core.Team;
import com.teamranks.service.AnnouncementService;
import com.teamranks.service.ChatService;
import com.teamranks.service.TeamService;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Routes team and ally chat messages and notifies admin chat spies.
 */
public final class ChatListener implements Listener {

    private final Plugin plugin;
    private final TeamService teams;
    private final ChatService chat;
    private final AnnouncementService announcements;
    private final Messages messages;

    public ChatListener(
            Plugin plugin,
            TeamService teams,
            ChatService chat,
            AnnouncementService announcements,
            Messages messages
    ) {
        this.plugin = plugin;
        this.teams = teams;
        this.chat = chat;
        this.announcements = announcements;
        this.messages = messages;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player sender = event.getPlayer();
        ChatService.Channel channel = chat.getChannel(sender.getUniqueId());
        if (channel == ChatService.Channel.PUBLIC) {
            return;
        }
        event.setCancelled(true);
        String plain = PlainTextComponentSerializer.plainText().serialize(event.message());
        UUID senderId = sender.getUniqueId();
        String senderName = sender.getName();

        // Hop to main thread to safely read Team/Ladder/Alliance state
        Bukkit.getScheduler().runTask(plugin, () -> {
            Optional<Team> opt = teams.getTeamOf(senderId);
            if (opt.isEmpty()) {
                chat.clearPlayer(senderId);
                return;
            }
            Team team = opt.get();
            Component formatted;
            if (channel == ChatService.Channel.TEAM) {
                formatted = messages.parse("<dark_gray>[<gold>TC</gold>]</dark_gray> <yellow>" + senderName
                        + "</yellow><gray>:</gray> <white>" + escape(plain) + "</white>");
                announcements.sendToTeam(team, formatted);
            } else {
                formatted = messages.parse("<dark_gray>[<aqua>AC</aqua> <gold>" + escape(team.getName())
                        + "</gold>]</dark_gray> <yellow>" + senderName
                        + "</yellow><gray>:</gray> <white>" + escape(plain) + "</white>");
                announcements.sendToTeam(team, formatted);
                Set<UUID> allies = teams.getAlliesOf(team.getId());
                for (UUID allyId : allies) {
                    teams.getLadder().getById(allyId).ifPresent(ally -> announcements.sendToTeam(ally, formatted));
                }
            }
            // Notify chat spies who are not already in the receiving team/allies
            Component spyMsg = messages.parse("<dark_gray>[<red>SPY</red>]</dark_gray> ").append(formatted);
            Set<UUID> allies = channel == ChatService.Channel.ALLY ? teams.getAlliesOf(team.getId()) : Set.of();
            for (UUID spyId : chat.getSpies()) {
                if (team.hasMember(spyId)) continue;
                boolean inAlly = false;
                for (UUID aId : allies) {
                    Optional<Team> aOpt = teams.getLadder().getById(aId);
                    if (aOpt.isPresent() && aOpt.get().hasMember(spyId)) {
                        inAlly = true;
                        break;
                    }
                }
                if (inAlly) continue;
                Player spy = Bukkit.getPlayer(spyId);
                if (spy != null && spy.isOnline()) {
                    spy.sendMessage(spyMsg);
                }
            }
        });
    }

    private static String escape(String text) {
        return net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(text);
    }
}
