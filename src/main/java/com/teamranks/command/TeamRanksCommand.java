package com.teamranks.command;

import com.teamranks.TeamRanksPlugin;
import com.teamranks.config.Messages;
import com.teamranks.config.PluginConfig;
import com.teamranks.core.GameMode;
import com.teamranks.core.Team;
import com.teamranks.service.AnnouncementService;
import com.teamranks.service.TeamService;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Root /tr command dispatcher and tab completer.
 */
public final class TeamRanksCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN_PERM = "teamranks.admin";

    private final TeamRanksPlugin plugin;
    private final TeamService teams;
    private final AnnouncementService announcements;

    public TeamRanksCommand(TeamRanksPlugin plugin, TeamService teams, AnnouncementService announcements) {
        this.plugin = plugin;
        this.teams = teams;
        this.announcements = announcements;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Messages msg = plugin.getMessages();
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendHelp(sender, msg);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "create" -> handleCreate(sender, args, msg);
            case "invite" -> handleInvite(sender, args, msg);
            case "accept" -> handleAccept(sender, args, msg);
            case "leave" -> handleLeave(sender, msg);
            case "kick" -> handleKick(sender, args, msg);
            case "disband" -> handleDisband(sender, msg);
            case "top" -> handleTop(sender, msg);
            case "info" -> handleInfo(sender, args, msg);
            case "storage", "claim" -> msg.send(sender, "not-implemented");
            case "start", "stop", "reset", "setrank", "setpoints" -> {
                if (!sender.hasPermission(ADMIN_PERM)) {
                    msg.send(sender, "no-permission");
                    return true;
                }
                msg.send(sender, "not-implemented");
            }
            case "reload" -> {
                if (!sender.hasPermission(ADMIN_PERM)) {
                    msg.send(sender, "no-permission");
                    return true;
                }
                plugin.reloadPluginConfig();
                msg.send(sender, "reloaded");
            }
            default -> msg.send(sender, "unknown-subcommand");
        }
        return true;
    }

    private void handleCreate(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player player)) {
            msg.send(sender, "player-only");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(msg.raw("<red>Usage: /tr create <name></red>"));
            return;
        }
        PluginConfig cfg = plugin.getPluginConfig();
        String name = args[1];
        switch (teams.createTeam(player.getUniqueId(), name)) {
            case SUCCESS -> msg.send(player, "team-created", Map.of("team", name));
            case ALREADY_IN_TEAM -> msg.send(player, "already-in-team");
            case ON_COOLDOWN -> sendCooldown(player, msg);
            case INVALID_NAME -> msg.send(player, "invalid-team-name", Map.of(
                    "min", String.valueOf(cfg.minNameLength()),
                    "max", String.valueOf(cfg.maxNameLength())
            ));
            case NAME_TAKEN -> msg.send(player, "team-exists");
        }
    }

    private void handleInvite(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player player)) {
            msg.send(sender, "player-only");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(msg.raw("<red>Usage: /tr invite <player></red>"));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            msg.send(player, "player-not-found", Map.of("player", args[1]));
            return;
        }
        TeamService.InviteResult res = teams.invitePlayer(player.getUniqueId(), target.getUniqueId());
        switch (res) {
            case SUCCESS -> {
                Team team = teams.getTeamOf(player.getUniqueId()).orElseThrow();
                msg.send(player, "invite-sent", Map.of("player", target.getName(), "team", team.getName()));
                msg.send(target, "invite-received", Map.of("team", team.getName()));
            }
            case NOT_IN_TEAM -> msg.send(player, "not-in-team");
            case NOT_LEADER -> msg.send(player, "not-leader");
            case ROSTER_LOCKED -> msg.send(player, "roster-locked");
            case TARGET_ALREADY_IN_TEAM -> msg.send(player, "already-in-team");
            case TEAM_FULL -> msg.send(player, "team-full", Map.of("max", String.valueOf(plugin.getPluginConfig().maxTeamSize())));
        }
    }

    private void handleAccept(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player player)) {
            msg.send(sender, "player-only");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(msg.raw("<red>Usage: /tr accept <team></red>"));
            return;
        }
        String teamName = args[1];
        TeamService.AcceptResult res = teams.acceptInvite(player.getUniqueId(), teamName);
        switch (res) {
            case SUCCESS -> {
                Team team = teams.getTeamOf(player.getUniqueId()).orElseThrow();
                announcements.sendToTeam(team, msg.get("player-joined", Map.of(
                        "player", player.getName(),
                        "team", team.getName()
                )));
            }
            case ALREADY_IN_TEAM -> msg.send(player, "already-in-team");
            case ON_COOLDOWN -> sendCooldown(player, msg);
            case TEAM_NOT_FOUND -> msg.send(player, "team-not-found", Map.of("team", teamName));
            case NO_INVITE -> msg.send(player, "no-invite", Map.of("team", teamName));
            case ROSTER_LOCKED -> msg.send(player, "roster-locked");
            case TEAM_FULL -> msg.send(player, "team-full", Map.of("max", String.valueOf(plugin.getPluginConfig().maxTeamSize())));
        }
    }

    private void handleLeave(CommandSender sender, Messages msg) {
        if (!(sender instanceof Player player)) {
            msg.send(sender, "player-only");
            return;
        }
        Optional<Team> before = teams.getTeamOf(player.getUniqueId());
        TeamService.LeaveResult res = teams.leaveTeam(player.getUniqueId());
        switch (res) {
            case SUCCESS -> {
                if (before.isPresent()) {
                    Team team = before.get();
                    if (teams.getLadder().getById(team.getId()).isPresent()) {
                        announcements.sendToTeam(team, msg.get("player-left", Map.of(
                                "player", player.getName(),
                                "team", team.getName()
                        )));
                    } else {
                        msg.send(player, "team-disbanded", Map.of("team", team.getName()));
                    }
                    msg.send(player, "player-left", Map.of("player", player.getName(), "team", team.getName()));
                }
            }
            case NOT_IN_TEAM -> msg.send(player, "not-in-team");
            case ROSTER_LOCKED -> msg.send(player, "roster-locked");
        }
    }

    private void handleKick(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player player)) {
            msg.send(sender, "player-only");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(msg.raw("<red>Usage: /tr kick <player></red>"));
            return;
        }
        OfflinePlayer target = findOfflinePlayer(args[1]);
        if (target == null) {
            msg.send(player, "player-not-found", Map.of("player", args[1]));
            return;
        }
        Optional<Team> before = teams.getTeamOf(player.getUniqueId());
        TeamService.KickResult res = teams.kickMember(player.getUniqueId(), target.getUniqueId());
        switch (res) {
            case SUCCESS -> {
                String targetName = target.getName() != null ? target.getName() : args[1];
                if (before.isPresent()) {
                    Team team = before.get();
                    announcements.sendToTeam(team, msg.get("player-kicked", Map.of(
                            "player", targetName,
                            "team", team.getName()
                    )));
                    Player onlineTarget = target.getPlayer();
                    if (onlineTarget != null) {
                        msg.send(onlineTarget, "player-kicked", Map.of(
                                "player", targetName,
                                "team", team.getName()
                        ));
                    }
                }
            }
            case NOT_IN_TEAM -> msg.send(player, "not-in-team");
            case NOT_LEADER -> msg.send(player, "not-leader");
            case CANNOT_KICK_SELF -> msg.send(player, "cannot-kick-self");
            case ROSTER_LOCKED -> msg.send(player, "roster-locked");
            case NOT_IN_YOUR_TEAM -> msg.send(player, "player-not-found", Map.of("player", args[1]));
        }
    }

    private void handleDisband(CommandSender sender, Messages msg) {
        if (!(sender instanceof Player player)) {
            msg.send(sender, "player-only");
            return;
        }
        Optional<Team> before = teams.getTeamOf(player.getUniqueId());
        TeamService.DisbandResult res = teams.disbandTeam(player.getUniqueId());
        switch (res) {
            case SUCCESS -> before.ifPresent(team ->
                    announcements.sendToTeam(team, msg.get("team-disbanded", Map.of("team", team.getName()))));
            case NOT_IN_TEAM -> msg.send(player, "not-in-team");
            case NOT_LEADER -> msg.send(player, "not-leader");
            case ROSTER_LOCKED -> msg.send(player, "roster-locked");
        }
    }

    private void handleTop(CommandSender sender, Messages msg) {
        List<Team> ordered = teams.getLadder().getOrderedTeams();
        if (ordered.isEmpty()) {
            sender.sendMessage(msg.raw("<gray>No teams exist yet.</gray>"));
            return;
        }
        String modeLabel = teams.getActiveMode() == null
                ? "Unstarted"
                : teams.getActiveMode().name() + (teams.isRunning() ? "" : " (Paused)");
        sender.sendMessage(msg.raw("<gold><bold>Team Leaderboard</bold></gold> <gray>(" + modeLabel + ")</gray>"));
        for (int i = 0; i < ordered.size(); i++) {
            Team team = ordered.get(i);
            String pointsPart = teams.getActiveMode() == GameMode.POINTS
                    ? " <gray>-</gray> <aqua>" + team.getPoints() + " pts</aqua>"
                    : "";
            sender.sendMessage(msg.parse("<yellow>#" + (i + 1) + "</yellow> <gold>" + team.getName()
                    + "</gold> <gray>(" + team.getRosterSize() + "/" + plugin.getPluginConfig().maxTeamSize() + ")</gray>"
                    + pointsPart));
        }
    }

    private void handleInfo(CommandSender sender, String[] args, Messages msg) {
        Optional<Team> opt;
        if (args.length >= 2) {
            opt = teams.getTeamByName(args[1]);
            if (opt.isEmpty()) {
                msg.send(sender, "team-not-found", Map.of("team", args[1]));
                return;
            }
        } else if (sender instanceof Player player) {
            opt = teams.getTeamOf(player.getUniqueId());
            if (opt.isEmpty()) {
                msg.send(player, "not-in-team");
                return;
            }
        } else {
            sender.sendMessage(msg.raw("<red>Usage: /tr info <team></red>"));
            return;
        }

        Team team = opt.get();
        int rank = teams.getRank(team.getId());
        String leaderName = nameOf(team.getLeaderId());
        List<String> memberNames = new ArrayList<>();
        for (UUID m : team.getMembers()) {
            memberNames.add(nameOf(m));
        }
        sender.sendMessage(msg.raw("<gold><bold>" + team.getName() + "</bold></gold> <gray>(Rank #" + rank + ")</gray>"));
        sender.sendMessage(msg.parse("<gray>Leader:</gray> <yellow>" + leaderName + "</yellow>"));
        sender.sendMessage(msg.parse("<gray>Members (" + team.getRosterSize() + "/" + plugin.getPluginConfig().maxTeamSize()
                + "):</gray> <white>" + String.join(", ", memberNames) + "</white>"));
        if (teams.getActiveMode() == GameMode.POINTS) {
            sender.sendMessage(msg.parse("<gray>Points:</gray> <aqua>" + team.getPoints() + "</aqua>"));
        }
    }

    private void sendHelp(CommandSender sender, Messages msg) {
        sender.sendMessage(msg.raw("<gold><bold>TeamRanks Commands</bold></gold>"));
        sender.sendMessage(msg.parse("<yellow>/tr create <name></yellow> <gray>- Create a team</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr invite <player></yellow> <gray>- Invite a player</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr accept <team></yellow> <gray>- Accept a team invite</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr leave</yellow> <gray>- Leave your current team</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr kick <player></yellow> <gray>- Kick a member (leader)</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr disband</yellow> <gray>- Disband your team (leader)</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr top</yellow> <gray>- View team rankings</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr info [team]</yellow> <gray>- View team details</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr storage | claim</yellow> <gray>- Extra storage & rewards</gray>"));
        if (sender.hasPermission(ADMIN_PERM)) {
            sender.sendMessage(msg.parse("<red>/tr start <wipe|points> | stop | reset | setrank | setpoints | reload</red>"));
        }
    }

    private void sendCooldown(Player player, Messages msg) {
        long remMs = teams.getCooldowns().getRemainingMillis(player.getUniqueId(), System.currentTimeMillis());
        long remSec = Math.max(1L, (remMs + 999L) / 1000L);
        msg.send(player, "rejoin-cooldown", Map.of("time", Messages.formatDuration(remSec)));
    }

    private OfflinePlayer findOfflinePlayer(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online;
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        return cached;
    }

    private String nameOf(UUID id) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        return op.getName() != null ? op.getName() : id.toString().substring(0, 8);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(List.of(
                    "create", "invite", "accept", "leave", "kick", "disband", "top", "info", "storage", "claim", "help"
            ));
            if (sender.hasPermission(ADMIN_PERM)) {
                subs.addAll(List.of("start", "stop", "reset", "setrank", "setpoints", "reload"));
            }
            return filterPrefix(subs, args[0]);
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            return switch (sub) {
                case "invite" -> filterPrefix(onlinePlayerNames(), args[1]);
                case "accept" -> sender instanceof Player p
                        ? filterPrefix(new ArrayList<>(teams.getPendingInviteTeamNames(p.getUniqueId())), args[1])
                        : List.of();
                case "kick" -> {
                    if (!(sender instanceof Player p)) yield List.of();
                    Optional<Team> opt = teams.getTeamOf(p.getUniqueId());
                    if (opt.isEmpty()) yield List.of();
                    List<String> members = new ArrayList<>();
                    for (UUID m : opt.get().getMembers()) {
                        if (!m.equals(p.getUniqueId())) members.add(nameOf(m));
                    }
                    yield filterPrefix(members, args[1]);
                }
                case "info", "setrank", "setpoints" -> filterPrefix(teamNames(), args[1]);
                case "start" -> sender.hasPermission(ADMIN_PERM)
                        ? filterPrefix(List.of("wipe", "points"), args[1])
                        : List.of();
                default -> List.of();
            };
        }
        return List.of();
    }

    private List<String> onlinePlayerNames() {
        List<String> names = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            names.add(p.getName());
        }
        return names;
    }

    private List<String> teamNames() {
        List<String> names = new ArrayList<>();
        for (Team t : teams.getLadder().getOrderedTeams()) {
            names.add(t.getName());
        }
        return names;
    }

    private static List<String> filterPrefix(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String o : options) {
            if (o.toLowerCase(Locale.ROOT).startsWith(lower)) {
                out.add(o);
            }
        }
        return out;
    }
}
