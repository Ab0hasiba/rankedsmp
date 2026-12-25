package com.teamranks.command;

import com.teamranks.TeamRanksPlugin;
import com.teamranks.config.Messages;
import com.teamranks.core.Team;
import com.teamranks.service.AnnouncementService;
import com.teamranks.service.ModeService;
import com.teamranks.service.TeamService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Admin-only /rank command:
 *   /rank set <team> <rank>  - Manually sets a team's 1-based rank.
 *   /rank start              - Randomly assigns ranks to all existing teams.
 */
public final class RankCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN_PERM = "teamranks.admin";

    private final TeamRanksPlugin plugin;
    private final TeamService teams;
    private final ModeService modes;
    private final AnnouncementService announcements;

    public RankCommand(TeamRanksPlugin plugin, TeamService teams, ModeService modes, AnnouncementService announcements) {
        this.plugin = plugin;
        this.teams = teams;
        this.modes = modes;
        this.announcements = announcements;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Messages msg = plugin.getMessages();
        if (!sender.hasPermission(ADMIN_PERM)) {
            msg.send(sender, "no-permission");
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(msg.raw("<red>Usage: /rank <set <team> <rank>|start></red>"));
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "set" -> handleSet(sender, args, msg);
            case "start" -> handleStart(sender, msg);
            default -> sender.sendMessage(msg.raw("<red>Usage: /rank <set <team> <rank>|start></red>"));
        }
        return true;
    }

    private void handleSet(CommandSender sender, String[] args, Messages msg) {
        if (args.length < 3) {
            sender.sendMessage(msg.raw("<red>Usage: /rank set <team> <rank></red>"));
            return;
        }
        Optional<Team> opt = teams.getTeamByName(args[1]);
        if (opt.isEmpty()) {
            msg.send(sender, "team-not-found", Map.of("team", args[1]));
            return;
        }
        int max = teams.getLadder().size();
        int rank;
        try {
            rank = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            msg.send(sender, "invalid-rank", Map.of("max", String.valueOf(max)));
            return;
        }
        if (rank < 1 || rank > max) {
            msg.send(sender, "invalid-rank", Map.of("max", String.valueOf(max)));
            return;
        }
        Team team = opt.get();
        teams.setRank(team.getId(), rank);
        msg.send(sender, "rank-set", Map.of("team", team.getName(), "rank", String.valueOf(rank)));
        modes.announceRanksImmediate();
    }

    private void handleStart(CommandSender sender, Messages msg) {
        int count = teams.randomizeRanks();
        if (count == 0) {
            msg.send(sender, "no-teams");
            return;
        }
        announcements.broadcastGlobal(msg.get("ranks-randomized", Map.of("count", String.valueOf(count))));
        modes.announceRanksImmediate();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(ADMIN_PERM)) {
            return List.of();
        }
        if (args.length == 1) {
            return filterPrefix(List.of("set", "start"), args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("set")) {
            List<String> names = new ArrayList<>();
            for (Team t : teams.getLadder().getOrderedTeams()) {
                names.add(t.getName());
            }
            return filterPrefix(names, args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("set")) {
            int max = teams.getLadder().size();
            List<String> ranks = new ArrayList<>(max);
            for (int i = 1; i <= max; i++) {
                ranks.add(String.valueOf(i));
            }
            return filterPrefix(ranks, args[2]);
        }
        return List.of();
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
