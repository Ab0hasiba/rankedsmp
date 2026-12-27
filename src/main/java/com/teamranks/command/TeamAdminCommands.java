package com.teamranks.command;

import com.teamranks.TeamRanksPlugin;
import com.teamranks.config.Messages;
import com.teamranks.core.Team;
import com.teamranks.core.TeamRole;
import com.teamranks.core.WeaponAbilityState;
import com.teamranks.integration.IntegrationService;
import com.teamranks.service.AdminGuiService;
import com.teamranks.service.ChatService;
import com.teamranks.service.ChestClaimService;
import com.teamranks.service.ModeService;
import com.teamranks.service.TeamEnderChestService;
import com.teamranks.service.TeamService;
import com.teamranks.service.TeleportService;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Full /tr admin <subcommand> suite.
 */
final class TeamAdminCommands {

    static final List<String> SUBCOMMANDS = List.of(
            "gui", "weapon", "create", "disband", "join", "leave", "invite", "promote", "demote", "setowner",
            "rename", "description", "tag", "color", "title", "home", "sethome", "delhome",
            "warp", "delwarp", "chest", "echest", "money", "points", "setrank", "tp", "spy",
            "purge", "hologram", "reload", "version"
    );

    private final TeamRanksPlugin plugin;
    private final TeamService teams;
    private final ChatService chat;
    private final ChestClaimService claims;
    private final TeamEnderChestService echests;
    private final ModeService modes;
    private final IntegrationService integrations;
    private final AdminGuiService gui;

    TeamAdminCommands(
            TeamRanksPlugin plugin,
            TeamService teams,
            ChatService chat,
            ChestClaimService claims,
            TeamEnderChestService echests,
            ModeService modes,
            IntegrationService integrations,
            AdminGuiService gui
    ) {
        this.plugin = plugin;
        this.teams = teams;
        this.chat = chat;
        this.claims = claims;
        this.echests = echests;
        this.modes = modes;
        this.integrations = integrations;
        this.gui = gui;
    }

    void handle(CommandSender sender, String[] args, Messages msg) {
        if (!sender.hasPermission("teamranks.admin")) {
            msg.send(sender, "no-permission");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(msg.raw("<gold>Admin subcommands:</gold> <gray>" + String.join(", ", SUBCOMMANDS) + "</gray>"));
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "gui" -> {
                if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
                gui.openMain(p);
            }
            case "weapon" -> {
                if (args.length < 4) {
                    sender.sendMessage(msg.raw("<red>Usage: /tr admin weapon <team> <sword|axe|trident|shield|bow|crossbow|mace|spear|none></red>"));
                    return;
                }
                Optional<Team> opt = teams.getTeamByName(args[2]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
                String wName = args[3].toUpperCase(Locale.ROOT);
                WeaponAbilityState.WeaponType parsed;
                if (wName.equals("NONE") || wName.equals("CLEAR")) {
                    parsed = null;
                } else {
                    try {
                        parsed = WeaponAbilityState.WeaponType.valueOf(wName);
                    } catch (IllegalArgumentException e) {
                        sender.sendMessage(msg.raw("<red>Unknown weapon: " + args[3] + "</red>"));
                        return;
                    }
                }
                teams.adminSetWeapon(opt.get().getId(), parsed);
                String label = parsed == null ? "NONE" : parsed.name();
                sender.sendMessage(msg.raw("<green>Set <gold>" + opt.get().getName() + "</gold> weapon to <yellow>" + label + "</yellow>.</green>"));
            }
            case "reload" -> {
                plugin.reloadPluginConfig();
                msg.send(sender, "reloaded");
            }
            case "version" -> sender.sendMessage(msg.raw("<gold>TeamRanks</gold> <gray>v" + plugin.getPluginMeta().getVersion()
                    + " | Vault: " + (Bukkit.getPluginManager().isPluginEnabled("Vault") ? "ON" : "OFF")
                    + " | PlaceholderAPI: " + (integrations.hasPlaceholderApi() ? "ON" : "OFF")
                    + " | DecentHolograms: " + (integrations.hasDecentHolograms() ? "ON" : "OFF") + "</gray>"));
            case "spy" -> {
                if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
                boolean on = chat.toggleSpy(p.getUniqueId());
                p.sendMessage(msg.raw("<green>Chat spy is now " + (on ? "<yellow>ON</yellow>" : "<gray>OFF</gray>") + ".</green>"));
            }
            case "create" -> {
                if (args.length < 4) { sender.sendMessage(msg.raw("<red>Usage: /tr admin create <name> <owner></red>")); return; }
                OfflinePlayer owner = findOffline(args[3]);
                if (owner == null) { msg.send(sender, "player-not-found", Map.of("player", args[3])); return; }
                if (teams.getTeamByName(args[2]).isPresent()) { msg.send(sender, "team-exists"); return; }
                Team t = Team.create(args[2], owner.getUniqueId(), 0);
                teams.getLadder().addTeam(t);
                teams.saveAsync();
                teams.notifyChanged();
                sender.sendMessage(msg.raw("<green>Created team <gold>" + t.getName() + "</gold>.</green>"));
            }
            case "disband" -> {
                if (args.length < 3) { sender.sendMessage(msg.raw("<red>Usage: /tr admin disband <team></red>")); return; }
                Optional<Team> opt = teams.getTeamByName(args[2]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
                Team t = opt.get();
                claims.removeAllForTeam(t.getId());
                echests.removeAndDrain(t.getId());
                teams.getLadder().removeTeam(t.getId());
                teams.getAlliances().removeTeam(t.getId());
                teams.saveAsync();
                teams.notifyChanged();
                sender.sendMessage(msg.raw("<green>Force-disbanded <gold>" + t.getName() + "</gold>.</green>"));
            }
            case "join" -> {
                if (args.length < 4) { sender.sendMessage(msg.raw("<red>Usage: /tr admin join <team> <player></red>")); return; }
                Optional<Team> opt = teams.getTeamByName(args[2]);
                OfflinePlayer target = findOffline(args[3]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
                if (target == null) { msg.send(sender, "player-not-found", Map.of("player", args[3])); return; }
                if (!teams.getLadder().addMember(opt.get().getId(), target.getUniqueId(), plugin.getPluginConfig().maxTeamSize())) {
                    sender.sendMessage(msg.raw("<red>Could not add player (already in a team or team full).</red>"));
                    return;
                }
                teams.saveAsync();
                teams.notifyChanged();
                sender.sendMessage(msg.raw("<green>Added <yellow>" + args[3] + "</yellow> to <gold>" + opt.get().getName() + "</gold>.</green>"));
            }
            case "leave" -> {
                if (args.length < 3) { sender.sendMessage(msg.raw("<red>Usage: /tr admin leave <player></red>")); return; }
                OfflinePlayer target = findOffline(args[2]);
                if (target == null) { msg.send(sender, "player-not-found", Map.of("player", args[2])); return; }
                Optional<Team> opt = teams.getTeamOf(target.getUniqueId());
                if (opt.isEmpty()) { sender.sendMessage(msg.raw("<red>Player is not in a team.</red>")); return; }
                Team t = opt.get();
                if (t.getRosterSize() == 1) {
                    teams.getLadder().removeTeam(t.getId());
                } else {
                    teams.getLadder().removeMember(t.getId(), target.getUniqueId());
                }
                teams.saveAsync();
                teams.notifyChanged();
                sender.sendMessage(msg.raw("<green>Removed <yellow>" + args[2] + "</yellow> from <gold>" + t.getName() + "</gold>.</green>"));
            }
            case "invite" -> {
                if (args.length < 4) { sender.sendMessage(msg.raw("<red>Usage: /tr admin invite <team> <player></red>")); return; }
                Optional<Team> opt = teams.getTeamByName(args[2]);
                Player target = Bukkit.getPlayerExact(args[3]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
                if (target == null) { msg.send(sender, "player-not-found", Map.of("player", args[3])); return; }
                teams.invitePlayer(opt.get().getOwnerId(), target.getUniqueId());
                msg.send(target, "invite-received", Map.of("team", opt.get().getName()));
                sender.sendMessage(msg.raw("<green>Sent invite from <gold>" + opt.get().getName() + "</gold> to <yellow>" + target.getName() + "</yellow>.</green>"));
            }
            case "promote", "demote", "setowner" -> {
                if (args.length < 4) { sender.sendMessage(msg.raw("<red>Usage: /tr admin " + sub + " <team> <player></red>")); return; }
                Optional<Team> opt = teams.getTeamByName(args[2]);
                OfflinePlayer target = findOffline(args[3]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
                if (target == null || !opt.get().hasMember(target.getUniqueId())) { msg.send(sender, "player-not-found", Map.of("player", args[3])); return; }
                Team t = opt.get();
                if (sub.equals("setowner")) t.setOwnerId(target.getUniqueId());
                else if (sub.equals("promote")) t.setRole(target.getUniqueId(), TeamRole.ADMIN);
                else if (!t.isOwner(target.getUniqueId())) t.setRole(target.getUniqueId(), TeamRole.MEMBER);
                teams.saveAsync();
                sender.sendMessage(msg.raw("<green>Updated role for <yellow>" + args[3] + "</yellow> in <gold>" + t.getName() + "</gold>.</green>"));
            }
            case "rename" -> {
                if (args.length < 4) { sender.sendMessage(msg.raw("<red>Usage: /tr admin rename <team> <newName></red>")); return; }
                Optional<Team> opt = teams.getTeamByName(args[2]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
                opt.get().setName(args[3]);
                teams.saveAsync();
                teams.notifyChanged();
                sender.sendMessage(msg.raw("<green>Renamed team to <gold>" + args[3] + "</gold>.</green>"));
            }
            case "description", "tag", "color" -> {
                if (args.length < 4) { sender.sendMessage(msg.raw("<red>Usage: /tr admin " + sub + " <team> <value></red>")); return; }
                Optional<Team> opt = teams.getTeamByName(args[2]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
                String val = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
                if (sub.equals("description")) opt.get().setDescription(val);
                else if (sub.equals("tag")) opt.get().setTag(val);
                else opt.get().setColor(args[3].toLowerCase(Locale.ROOT));
                teams.saveAsync();
                teams.notifyChanged();
                sender.sendMessage(msg.raw("<green>Updated " + sub + " for <gold>" + opt.get().getName() + "</gold>.</green>"));
            }
            case "title" -> {
                if (args.length < 4) { sender.sendMessage(msg.raw("<red>Usage: /tr admin title <team> <player> [title]</red>")); return; }
                Optional<Team> opt = teams.getTeamByName(args[2]);
                OfflinePlayer target = findOffline(args[3]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
                if (target == null) { msg.send(sender, "player-not-found", Map.of("player", args[3])); return; }
                String title = args.length < 5 ? "" : String.join(" ", Arrays.copyOfRange(args, 4, args.length));
                opt.get().setTitle(target.getUniqueId(), title);
                teams.saveAsync();
                sender.sendMessage(msg.raw("<green>Updated title for <yellow>" + args[3] + "</yellow>.</green>"));
            }
            case "sethome" -> {
                if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
                if (args.length < 3) { sender.sendMessage(msg.raw("<red>Usage: /tr admin sethome <team></red>")); return; }
                Optional<Team> opt = teams.getTeamByName(args[2]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
                opt.get().setHome(TeleportService.fromBukkit(p.getLocation()));
                teams.saveAsync();
                sender.sendMessage(msg.raw("<green>Set home for <gold>" + opt.get().getName() + "</gold>.</green>"));
            }
            case "delhome" -> {
                if (args.length < 3) { sender.sendMessage(msg.raw("<red>Usage: /tr admin delhome <team></red>")); return; }
                Optional<Team> opt = teams.getTeamByName(args[2]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
                opt.get().setHome(null);
                teams.saveAsync();
                sender.sendMessage(msg.raw("<green>Removed home for <gold>" + opt.get().getName() + "</gold>.</green>"));
            }
            case "home", "warp" -> {
                if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
                if (args.length < 3) { sender.sendMessage(msg.raw("<red>Usage: /tr admin " + sub + " <team> [warp]</red>")); return; }
                Optional<Team> opt = teams.getTeamByName(args[2]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
                var loc = sub.equals("home") ? opt.get().getHome()
                        : (args.length >= 4 ? opt.get().getWarp(args[3]).map(w -> w.location()).orElse(null) : null);
                if (loc == null) { sender.sendMessage(msg.raw("<red>Location not found.</red>")); return; }
                var world = Bukkit.getWorld(loc.worldName());
                if (world == null) { sender.sendMessage(msg.raw("<red>World not loaded.</red>")); return; }
                p.teleportAsync(new org.bukkit.Location(world, loc.x(), loc.y(), loc.z(), loc.yaw(), loc.pitch()));
            }
            case "delwarp" -> {
                if (args.length < 4) { sender.sendMessage(msg.raw("<red>Usage: /tr admin delwarp <team> <warp></red>")); return; }
                Optional<Team> opt = teams.getTeamByName(args[2]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
                opt.get().removeWarp(args[3]);
                teams.saveAsync();
                sender.sendMessage(msg.raw("<green>Removed warp <yellow>" + args[3] + "</yellow>.</green>"));
            }
            case "chest" -> {
                if (args.length < 4 || !args[2].equalsIgnoreCase("removeall")) {
                    sender.sendMessage(msg.raw("<red>Usage: /tr admin chest removeall <team></red>"));
                    return;
                }
                Optional<Team> opt = teams.getTeamByName(args[3]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[3])); return; }
                int removed = claims.removeAllForTeam(opt.get().getId());
                sender.sendMessage(msg.raw("<green>Removed <yellow>" + removed + "</yellow> claim(s) from <gold>" + opt.get().getName() + "</gold>.</green>"));
            }
            case "echest" -> {
                if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
                if (args.length < 3) { sender.sendMessage(msg.raw("<red>Usage: /tr admin echest <team></red>")); return; }
                Optional<Team> opt = teams.getTeamByName(args[2]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
                echests.open(p, opt.get().getId());
            }
            case "money" -> handleMoney(sender, args, msg);
            case "points" -> handlePoints(sender, args, msg);
            case "setrank" -> {
                if (args.length < 4) { sender.sendMessage(msg.raw("<red>Usage: /tr admin setrank <team> <rank></red>")); return; }
                Optional<Team> opt = teams.getTeamByName(args[2]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
                int max = teams.getLadder().size();
                try {
                    int rank = Integer.parseInt(args[3]);
                    if (rank < 1 || rank > max) { msg.send(sender, "invalid-rank", Map.of("max", String.valueOf(max))); return; }
                    teams.setRank(opt.get().getId(), rank);
                    msg.send(sender, "rank-set", Map.of("team", opt.get().getName(), "rank", String.valueOf(rank)));
                    modes.announceRanksImmediate();
                } catch (NumberFormatException e) {
                    msg.send(sender, "invalid-rank", Map.of("max", String.valueOf(max)));
                }
            }
            case "tp" -> {
                if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
                if (args.length < 3) { sender.sendMessage(msg.raw("<red>Usage: /tr admin tp <team></red>")); return; }
                Optional<Team> opt = teams.getTeamByName(args[2]);
                if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
                int count = 0;
                for (UUID m : opt.get().getMembers()) {
                    Player member = Bukkit.getPlayer(m);
                    if (member != null && member.isOnline()) {
                        member.teleportAsync(p.getLocation());
                        count++;
                    }
                }
                sender.sendMessage(msg.raw("<green>Teleported <yellow>" + count + "</yellow> member(s) of <gold>" + opt.get().getName() + "</gold>.</green>"));
            }
            case "purge" -> {
                if (args.length < 3 || !args[2].equalsIgnoreCase("points")) {
                    sender.sendMessage(msg.raw("<red>Usage: /tr admin purge points</red>"));
                    return;
                }
                for (Team t : teams.getLadder().getOrderedTeams()) {
                    t.setPoints(0);
                }
                teams.saveAsync();
                teams.notifyChanged();
                sender.sendMessage(msg.raw("<green>Purged points for all teams.</green>"));
            }
            case "hologram" -> {
                if (!integrations.hasDecentHolograms()) {
                    sender.sendMessage(msg.raw("<red>DecentHolograms is not installed on this server.</red>"));
                    return;
                }
                sender.sendMessage(msg.raw("<green>DecentHolograms detected. Leaderboard hologram refresh hook is active.</green>"));
            }
            default -> sender.sendMessage(msg.raw("<red>Unknown admin subcommand.</red>"));
        }
    }

    private void handleMoney(CommandSender sender, String[] args, Messages msg) {
        if (args.length < 5) { sender.sendMessage(msg.raw("<red>Usage: /tr admin money <team> <set|add|remove> <amount></red>")); return; }
        Optional<Team> opt = teams.getTeamByName(args[2]);
        if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
        double amt;
        try {
            amt = Double.parseDouble(args[4]);
        } catch (NumberFormatException e) {
            sender.sendMessage(msg.raw("<red>Invalid amount.</red>"));
            return;
        }
        Team t = opt.get();
        double next = switch (args[3].toLowerCase(Locale.ROOT)) {
            case "set" -> amt;
            case "add" -> t.getBalance() + amt;
            case "remove" -> t.getBalance() - amt;
            default -> t.getBalance();
        };
        t.setBalance(next);
        teams.saveAsync();
        sender.sendMessage(msg.raw("<green><gold>" + t.getName() + "</gold> balance is now <green>" + String.format(Locale.US, "%.2f", t.getBalance()) + "</green>.</green>"));
    }

    private void handlePoints(CommandSender sender, String[] args, Messages msg) {
        if (args.length < 5) { sender.sendMessage(msg.raw("<red>Usage: /tr admin points <team> <set|add|remove> <amount></red>")); return; }
        Optional<Team> opt = teams.getTeamByName(args[2]);
        if (opt.isEmpty()) { msg.send(sender, "team-not-found", Map.of("team", args[2])); return; }
        int amt;
        try {
            amt = Integer.parseInt(args[4]);
        } catch (NumberFormatException e) {
            sender.sendMessage(msg.raw("<red>Invalid points number.</red>"));
            return;
        }
        Team t = opt.get();
        int next = switch (args[3].toLowerCase(Locale.ROOT)) {
            case "set" -> amt;
            case "add" -> t.getPoints() + amt;
            case "remove" -> t.getPoints() - amt;
            default -> t.getPoints();
        };
        modes.setTeamPoints(t.getId(), Math.max(0, next));
        sender.sendMessage(msg.raw("<green><gold>" + t.getName() + "</gold> points are now <aqua>" + t.getPoints() + "</aqua>.</green>"));
    }

    private OfflinePlayer findOffline(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online;
        return Bukkit.getOfflinePlayerIfCached(name);
    }
}
