package com.teamranks.command;

import com.teamranks.TeamRanksPlugin;
import com.teamranks.config.Messages;
import com.teamranks.core.Team;
import com.teamranks.service.AnnouncementService;
import com.teamranks.service.ChatService;
import com.teamranks.service.CommandPolicyService;
import com.teamranks.service.TeamService;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Handlers for Phase 2 social, identity, role, alliance, chat, and friendly-fire subcommands.
 */
final class TeamSocialCommands {

    private static final Set<String> VALID_COLORS = Set.of(
            "black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple",
            "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple",
            "yellow", "white"
    );

    private final TeamRanksPlugin plugin;
    private final TeamService teams;
    private final ChatService chat;
    private final AnnouncementService announcements;
    private final CommandPolicyService policy;

    TeamSocialCommands(
            TeamRanksPlugin plugin,
            TeamService teams,
            ChatService chat,
            AnnouncementService announcements,
            CommandPolicyService policy
    ) {
        this.plugin = plugin;
        this.teams = teams;
        this.chat = chat;
        this.announcements = announcements;
        this.policy = policy;
    }

    boolean handle(CommandSender sender, String sub, String[] args, Messages msg) {
        return switch (sub) {
            case "join" -> { handleJoin(sender, args, msg); yield true; }
            case "open" -> { handleOpen(sender, args, msg); yield true; }
            case "ban" -> { handleBan(sender, args, msg); yield true; }
            case "unban" -> { handleUnban(sender, args, msg); yield true; }
            case "promote" -> { handlePromote(sender, args, msg); yield true; }
            case "demote" -> { handleDemote(sender, args, msg); yield true; }
            case "setowner" -> { handleSetOwner(sender, args, msg); yield true; }
            case "name" -> { handleName(sender, args, msg); yield true; }
            case "description" -> { handleDescription(sender, args, msg); yield true; }
            case "tag" -> { handleTag(sender, args, msg); yield true; }
            case "color" -> { handleColor(sender, args, msg); yield true; }
            case "title" -> { handleTitle(sender, args, msg); yield true; }
            case "list" -> { handleList(sender, msg); yield true; }
            case "rank" -> { handleRankQuery(sender, args, msg); yield true; }
            case "chat" -> { handleChatToggle(sender, ChatService.Channel.TEAM, "chat", msg); yield true; }
            case "allychat" -> { handleChatToggle(sender, ChatService.Channel.ALLY, "allychat", msg); yield true; }
            case "ally" -> { handleAlly(sender, args, msg); yield true; }
            case "neutral" -> { handleNeutral(sender, args, msg); yield true; }
            case "pvp" -> { handlePvp(sender, args, msg); yield true; }
            default -> false;
        };
    }

    private void handleJoin(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.join", msg)) return;
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr join <team></red>")); return; }
        String name = args[1];
        switch (teams.joinOpenTeam(p.getUniqueId(), name)) {
            case SUCCESS -> {
                Team team = teams.getTeamOf(p.getUniqueId()).orElseThrow();
                announcements.sendToTeam(team, msg.get("player-joined", Map.of("player", p.getName(), "team", team.getName())));
            }
            case ALREADY_IN_TEAM -> msg.send(p, "already-in-team");
            case ON_COOLDOWN -> {
                long remSec = Math.max(1L, (teams.getCooldowns().getRemainingMillis(p.getUniqueId(), System.currentTimeMillis()) + 999L) / 1000L);
                msg.send(p, "rejoin-cooldown", Map.of("time", Messages.formatDuration(remSec)));
            }
            case TEAM_NOT_FOUND -> msg.send(p, "team-not-found", Map.of("team", name));
            case NOT_OPEN -> msg.send(p, "team-not-open", Map.of("team", name));
            case BANNED -> msg.send(p, "team-banned", Map.of("team", name));
            case ROSTER_LOCKED -> msg.send(p, "roster-locked");
            case TEAM_FULL -> msg.send(p, "team-full", Map.of("max", String.valueOf(plugin.getPluginConfig().maxTeamSize())));
        }
    }

    private void handleOpen(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.open", msg)) return;
        Optional<Team> opt = teams.getTeamOf(p.getUniqueId());
        if (opt.isEmpty()) { msg.send(p, "not-in-team"); return; }
        boolean next = args.length >= 2 ? parseToggle(args[1], opt.get().isOpen()) : !opt.get().isOpen();
        switch (teams.setOpen(p.getUniqueId(), next)) {
            case SUCCESS -> p.sendMessage(msg.raw("<green>Team is now " + (next ? "<yellow>OPEN</yellow>" : "<gray>INVITE-ONLY</gray>") + ".</green>"));
            case NOT_OWNER -> msg.send(p, "not-leader");
            default -> msg.send(p, "not-in-team");
        }
    }

    private void handleBan(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.ban", msg)) return;
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr ban <player></red>")); return; }
        OfflinePlayer target = findOffline(args[1]);
        if (target == null) { msg.send(p, "player-not-found", Map.of("player", args[1])); return; }
        switch (teams.banPlayer(p.getUniqueId(), target.getUniqueId())) {
            case SUCCESS -> p.sendMessage(msg.raw("<green>Banned <yellow>" + args[1] + "</yellow> from the team.</green>"));
            case NOT_IN_TEAM -> msg.send(p, "not-in-team");
            case NOT_AUTHORIZED -> msg.send(p, "not-admin-or-owner");
            case CANNOT_TARGET_SELF -> msg.send(p, "cannot-kick-self");
            case ROSTER_LOCKED -> msg.send(p, "roster-locked");
            case ROLE_TOO_HIGH -> msg.send(p, "cannot-target-role");
        }
    }

    private void handleUnban(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.unban", msg)) return;
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr unban <player></red>")); return; }
        OfflinePlayer target = findOffline(args[1]);
        if (target == null) { msg.send(p, "player-not-found", Map.of("player", args[1])); return; }
        switch (teams.unbanPlayer(p.getUniqueId(), target.getUniqueId())) {
            case SUCCESS -> p.sendMessage(msg.raw("<green>Unbanned <yellow>" + args[1] + "</yellow>.</green>"));
            case NOT_IN_TEAM -> msg.send(p, "not-in-team");
            case NOT_AUTHORIZED -> msg.send(p, "not-admin-or-owner");
            default -> p.sendMessage(msg.raw("<gray>That player is not banned from your team.</gray>"));
        }
    }

    private void handlePromote(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.promote", msg)) return;
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr promote <player></red>")); return; }
        OfflinePlayer target = findOffline(args[1]);
        if (target == null) { msg.send(p, "player-not-found", Map.of("player", args[1])); return; }
        handleRoleResult(p, teams.promoteMember(p.getUniqueId(), target.getUniqueId()), args[1], "promoted to ADMIN", msg);
    }

    private void handleDemote(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.demote", msg)) return;
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr demote <player></red>")); return; }
        OfflinePlayer target = findOffline(args[1]);
        if (target == null) { msg.send(p, "player-not-found", Map.of("player", args[1])); return; }
        handleRoleResult(p, teams.demoteMember(p.getUniqueId(), target.getUniqueId()), args[1], "demoted to MEMBER", msg);
    }

    private void handleSetOwner(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.setowner", msg)) return;
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr setowner <player></red>")); return; }
        OfflinePlayer target = findOffline(args[1]);
        if (target == null) { msg.send(p, "player-not-found", Map.of("player", args[1])); return; }
        handleRoleResult(p, teams.transferOwnership(p.getUniqueId(), target.getUniqueId()), args[1], "set as OWNER", msg);
    }

    private void handleRoleResult(Player p, TeamService.RoleChangeResult res, String name, String action, Messages msg) {
        switch (res) {
            case SUCCESS -> p.sendMessage(msg.raw("<green><yellow>" + name + "</yellow> was " + action + ".</green>"));
            case NOT_IN_TEAM -> msg.send(p, "not-in-team");
            case NOT_OWNER -> msg.send(p, "not-leader");
            case NOT_IN_YOUR_TEAM -> msg.send(p, "player-not-found", Map.of("player", name));
            case INVALID_TRANSITION -> msg.send(p, "cannot-target-role");
        }
    }

    private void handleName(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.name", msg)) return;
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr name <newName></red>")); return; }
        switch (teams.renameTeam(p.getUniqueId(), args[1])) {
            case SUCCESS -> p.sendMessage(msg.raw("<green>Team renamed to <gold>" + args[1] + "</gold>.</green>"));
            case NOT_IN_TEAM -> msg.send(p, "not-in-team");
            case NOT_OWNER -> msg.send(p, "not-leader");
            case ALREADY_EXISTS -> msg.send(p, "team-exists");
            default -> msg.send(p, "invalid-team-name", Map.of(
                    "min", String.valueOf(plugin.getPluginConfig().minNameLength()),
                    "max", String.valueOf(plugin.getPluginConfig().maxNameLength())
            ));
        }
    }

    private void handleDescription(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.description", msg)) return;
        String desc = args.length < 2 ? "" : String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        switch (teams.setDescription(p.getUniqueId(), desc)) {
            case SUCCESS -> p.sendMessage(msg.raw("<green>Team description updated.</green>"));
            case NOT_IN_TEAM -> msg.send(p, "not-in-team");
            case NOT_OWNER -> msg.send(p, "not-leader");
            default -> p.sendMessage(msg.raw("<red>Description too long (max " + plugin.getPluginConfig().maxDescriptionLength() + " chars).</red>"));
        }
    }

    private void handleTag(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.tag", msg)) return;
        String tag = args.length < 2 ? "" : args[1];
        switch (teams.setTag(p.getUniqueId(), tag)) {
            case SUCCESS -> p.sendMessage(msg.raw("<green>Team tag updated.</green>"));
            case NOT_IN_TEAM -> msg.send(p, "not-in-team");
            case NOT_OWNER -> msg.send(p, "not-leader");
            default -> p.sendMessage(msg.raw("<red>Tag too long (max " + plugin.getPluginConfig().maxTagLength() + " chars).</red>"));
        }
    }

    private void handleColor(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.color", msg)) return;
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr color <color></red>")); return; }
        String color = args[1].toLowerCase(Locale.ROOT);
        if (!VALID_COLORS.contains(color)) {
            p.sendMessage(msg.raw("<red>Invalid color. Use standard names like gold, red, aqua, green, etc.</red>"));
            return;
        }
        switch (teams.setColor(p.getUniqueId(), color)) {
            case SUCCESS -> p.sendMessage(msg.raw("<green>Team color set to <" + color + ">" + color + "</" + color + ">.</green>"));
            case NOT_IN_TEAM -> msg.send(p, "not-in-team");
            default -> msg.send(p, "not-leader");
        }
    }

    private void handleTitle(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.title", msg)) return;
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr title <player> [title]</red>")); return; }
        OfflinePlayer target = findOffline(args[1]);
        if (target == null) { msg.send(p, "player-not-found", Map.of("player", args[1])); return; }
        String title = args.length < 3 ? "" : String.join(" ", Arrays.copyOfRange(args, 2, args.length));
        switch (teams.setMemberTitle(p.getUniqueId(), target.getUniqueId(), title)) {
            case SUCCESS -> p.sendMessage(msg.raw("<green>Updated title for <yellow>" + args[1] + "</yellow>.</green>"));
            case NOT_IN_TEAM -> msg.send(p, "not-in-team");
            case NOT_OWNER -> msg.send(p, "not-leader");
            case TARGET_NOT_FOUND -> msg.send(p, "player-not-found", Map.of("player", args[1]));
            default -> p.sendMessage(msg.raw("<red>Title is too long (max 24 chars).</red>"));
        }
    }

    private void handleList(CommandSender sender, Messages msg) {
        if (!policy.checkPermission(sender, "teamranks.cmd.list", msg)) return;
        List<Team> all = teams.getLadder().getOrderedTeams();
        if (all.isEmpty()) { msg.send(sender, "no-teams"); return; }
        sender.sendMessage(msg.raw("<gold><bold>Teams (" + all.size() + ")</bold></gold>"));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < all.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(all.get(i).getName());
        }
        sender.sendMessage(msg.parse("<white>" + sb + "</white>"));
    }

    private void handleRankQuery(CommandSender sender, String[] args, Messages msg) {
        if (!policy.checkPermission(sender, "teamranks.cmd.rank", msg)) return;
        Optional<Team> opt;
        if (args.length >= 2) {
            opt = teams.getTeamByName(args[1]);
            if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[1])); return; }
        } else if (sender instanceof Player p) {
            opt = teams.getTeamOf(p.getUniqueId());
            if (opt.isEmpty()) { msg.send(p, "not-in-team"); return; }
        } else {
            sender.sendMessage(msg.raw("<red>Usage: /tr rank <team></red>"));
            return;
        }
        Team t = opt.get();
        sender.sendMessage(msg.raw("<gold>" + t.getName() + "</gold> <gray>is rank</gray> <yellow>#" + teams.getRank(t.getId()) + "</yellow>."));
    }

    private void handleChatToggle(CommandSender sender, ChatService.Channel target, String permKey, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd." + permKey, msg)) return;
        if (teams.getTeamOf(p.getUniqueId()).isEmpty()) { msg.send(p, "not-in-team"); return; }
        ChatService.Channel now = chat.toggleChannel(p.getUniqueId(), target);
        p.sendMessage(msg.raw("<green>Chat channel set to <yellow>" + now.name() + "</yellow>.</green>"));
    }

    private void handleAlly(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.ally", msg)) return;
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr ally <team></red>")); return; }
        switch (teams.requestAlly(p.getUniqueId(), args[1])) {
            case SUCCESS -> p.sendMessage(msg.raw("<green>Alliance update with <gold>" + args[1] + "</gold> scheduled (takes effect in <yellow>"
                    + Messages.formatDuration(plugin.getPluginConfig().allianceChangeDelaySeconds()) + "</yellow>).</green>"));
            case NOT_IN_TEAM -> msg.send(p, "not-in-team");
            case NOT_OWNER -> msg.send(p, "not-leader");
            case TEAM_NOT_FOUND -> msg.send(p, "team-not-found", Map.of("team", args[1]));
            case SELF_TEAM -> p.sendMessage(msg.raw("<red>You cannot ally with your own team.</red>"));
            case ALREADY_IN_STATE -> p.sendMessage(msg.raw("<gray>Already allied or pending alliance with that team.</gray>"));
            case LIMIT_REACHED -> msg.send(p, "ally-limit-reached", Map.of("max", String.valueOf(plugin.getPluginConfig().maxAllies())));
        }
    }

    private void handleNeutral(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.neutral", msg)) return;
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr neutral <team></red>")); return; }
        switch (teams.requestNeutral(p.getUniqueId(), args[1])) {
            case SUCCESS -> p.sendMessage(msg.raw("<green>Neutral update with <gold>" + args[1] + "</gold> scheduled (takes effect in <yellow>"
                    + Messages.formatDuration(plugin.getPluginConfig().allianceChangeDelaySeconds()) + "</yellow>).</green>"));
            case NOT_IN_TEAM -> msg.send(p, "not-in-team");
            case NOT_OWNER -> msg.send(p, "not-leader");
            case TEAM_NOT_FOUND -> msg.send(p, "team-not-found", Map.of("team", args[1]));
            case SELF_TEAM -> p.sendMessage(msg.raw("<red>Invalid target team.</red>"));
            case ALREADY_IN_STATE -> p.sendMessage(msg.raw("<gray>Already neutral or pending neutral with that team.</gray>"));
        }
    }

    private void handlePvp(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.pvp", msg)) return;
        Optional<Team> opt = teams.getTeamOf(p.getUniqueId());
        if (opt.isEmpty()) { msg.send(p, "not-in-team"); return; }
        boolean next = args.length >= 2 ? parseToggle(args[1], opt.get().isPvpEnabled()) : !opt.get().isPvpEnabled();
        switch (teams.setPvp(p.getUniqueId(), next)) {
            case SUCCESS -> p.sendMessage(msg.raw("<green>Team friendly fire is now " + (next ? "<red>ON</red>" : "<gray>OFF</gray>") + ".</green>"));
            case NOT_AUTHORIZED -> msg.send(p, "not-admin-or-owner");
            default -> msg.send(p, "not-in-team");
        }
    }

    private static boolean parseToggle(String arg, boolean current) {
        return switch (arg.toLowerCase(Locale.ROOT)) {
            case "on", "true", "enable", "enabled", "open" -> true;
            case "off", "false", "disable", "disabled", "closed" -> false;
            default -> !current;
        };
    }

    private OfflinePlayer findOffline(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online;
        return Bukkit.getOfflinePlayerIfCached(name);
    }
}
