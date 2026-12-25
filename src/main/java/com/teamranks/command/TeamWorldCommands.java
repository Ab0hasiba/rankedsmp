package com.teamranks.command;

import com.teamranks.TeamRanksPlugin;
import com.teamranks.config.Messages;
import com.teamranks.core.Team;
import com.teamranks.core.TeamWarp;
import com.teamranks.service.ChestClaimService;
import com.teamranks.service.CommandPolicyService;
import com.teamranks.service.EconomyService;
import com.teamranks.service.TeamEnderChestService;
import com.teamranks.service.TeamService;
import com.teamranks.service.TeleportService;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Handlers for Phase 3 commands: homes, warps, shared team ender chest,
 * chest claims, and optional Vault economy commands.
 */
final class TeamWorldCommands {

    private final TeamRanksPlugin plugin;
    private final TeamService teams;
    private final TeleportService teleports;
    private final TeamEnderChestService echests;
    private final ChestClaimService claims;
    private final EconomyService economy;
    private final CommandPolicyService policy;

    TeamWorldCommands(
            TeamRanksPlugin plugin,
            TeamService teams,
            TeleportService teleports,
            TeamEnderChestService echests,
            ChestClaimService claims,
            EconomyService economy,
            CommandPolicyService policy
    ) {
        this.plugin = plugin;
        this.teams = teams;
        this.teleports = teleports;
        this.echests = echests;
        this.claims = claims;
        this.economy = economy;
        this.policy = policy;
    }

    boolean handle(CommandSender sender, String sub, String[] args, Messages msg) {
        return switch (sub) {
            case "home" -> { handleHome(sender, msg); yield true; }
            case "sethome" -> { handleSetHome(sender, msg); yield true; }
            case "delhome" -> { handleDelHome(sender, msg); yield true; }
            case "warp" -> { handleWarp(sender, args, msg); yield true; }
            case "warps" -> { handleWarps(sender, msg); yield true; }
            case "setwarp" -> { handleSetWarp(sender, args, msg); yield true; }
            case "delwarp" -> { handleDelWarp(sender, args, msg); yield true; }
            case "echest" -> { handleEchest(sender, msg); yield true; }
            case "chest" -> { handleChest(sender, args, msg); yield true; }
            case "bal" -> { handleBal(sender, msg); yield true; }
            case "baltop" -> { handleBalTop(sender, msg); yield true; }
            case "deposit" -> { handleDeposit(sender, args, msg); yield true; }
            case "withdraw" -> { handleWithdraw(sender, args, msg); yield true; }
            default -> false;
        };
    }

    private void handleHome(CommandSender sender, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.home", msg) || !policy.checkCooldown(p, "home", msg)) return;
        Optional<Team> opt = teams.getTeamOf(p.getUniqueId());
        if (opt.isEmpty()) { msg.send(p, "not-in-team"); return; }
        Team team = opt.get();
        if (team.getHome() == null) { p.sendMessage(msg.raw("<red>Your team has no home set.</red>")); return; }
        if (teleports.requestTeleport(p, team.getHome(), "team home")) {
            policy.markUsed(p, "home");
        }
    }

    private void handleSetHome(CommandSender sender, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.sethome", msg)) return;
        Optional<Team> opt = teams.getTeamOf(p.getUniqueId());
        if (opt.isEmpty()) { msg.send(p, "not-in-team"); return; }
        Team team = opt.get();
        if (!team.isAdminOrOwner(p.getUniqueId())) { msg.send(p, "not-admin-or-owner"); return; }
        team.setHome(TeleportService.fromBukkit(p.getLocation()));
        teams.saveAsync();
        p.sendMessage(msg.raw("<green>Team home set at your current location.</green>"));
    }

    private void handleDelHome(CommandSender sender, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.delhome", msg)) return;
        Optional<Team> opt = teams.getTeamOf(p.getUniqueId());
        if (opt.isEmpty()) { msg.send(p, "not-in-team"); return; }
        Team team = opt.get();
        if (!team.isAdminOrOwner(p.getUniqueId())) { msg.send(p, "not-admin-or-owner"); return; }
        team.setHome(null);
        teams.saveAsync();
        p.sendMessage(msg.raw("<green>Team home removed.</green>"));
    }

    private void handleWarp(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.warp", msg) || !policy.checkCooldown(p, "warp", msg)) return;
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr warp <name> [password]</red>")); return; }
        Optional<Team> opt = teams.getTeamOf(p.getUniqueId());
        if (opt.isEmpty()) { msg.send(p, "not-in-team"); return; }
        Optional<TeamWarp> wOpt = opt.get().getWarp(args[1]);
        if (wOpt.isEmpty()) { p.sendMessage(msg.raw("<red>Warp not found: <yellow>" + args[1] + "</yellow>.</red>")); return; }
        TeamWarp warp = wOpt.get();
        if (warp.hasPassword()) {
            String candidate = args.length >= 3 ? args[2] : null;
            if (!TeleportService.verifyPassword(warp.passwordHash(), candidate)) {
                p.sendMessage(msg.raw("<red>Incorrect warp password.</red>"));
                return;
            }
        }
        if (teleports.requestTeleport(p, warp.location(), "warp " + warp.name())) {
            policy.markUsed(p, "warp");
        }
    }

    private void handleWarps(CommandSender sender, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.warps", msg)) return;
        Optional<Team> opt = teams.getTeamOf(p.getUniqueId());
        if (opt.isEmpty()) { msg.send(p, "not-in-team"); return; }
        Map<String, TeamWarp> warps = opt.get().getWarps();
        if (warps.isEmpty()) { p.sendMessage(msg.raw("<gray>Your team has no warps set.</gray>")); return; }
        List<String> names = new ArrayList<>();
        for (TeamWarp w : warps.values()) {
            names.add(w.hasPassword() ? w.name() + " (pw)" : w.name());
        }
        p.sendMessage(msg.raw("<gold>Team Warps:</gold> <white>" + String.join(", ", names) + "</white>"));
    }

    private void handleSetWarp(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.setwarp", msg)) return;
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr setwarp <name> [password]</red>")); return; }
        Optional<Team> opt = teams.getTeamOf(p.getUniqueId());
        if (opt.isEmpty()) { msg.send(p, "not-in-team"); return; }
        Team team = opt.get();
        if (!team.isAdminOrOwner(p.getUniqueId())) { msg.send(p, "not-admin-or-owner"); return; }
        String warpName = args[1];
        String pwHash = args.length >= 3 ? TeleportService.hashPassword(args[2]) : null;
        team.setWarp(new TeamWarp(warpName, TeleportService.fromBukkit(p.getLocation()), pwHash));
        teams.saveAsync();
        p.sendMessage(msg.raw("<green>Warp <yellow>" + warpName + "</yellow> set" + (pwHash != null ? " with password" : "") + ".</green>"));
    }

    private void handleDelWarp(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.delwarp", msg)) return;
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr delwarp <name></red>")); return; }
        Optional<Team> opt = teams.getTeamOf(p.getUniqueId());
        if (opt.isEmpty()) { msg.send(p, "not-in-team"); return; }
        Team team = opt.get();
        if (!team.isAdminOrOwner(p.getUniqueId())) { msg.send(p, "not-admin-or-owner"); return; }
        if (!team.removeWarp(args[1])) { p.sendMessage(msg.raw("<red>Warp not found: <yellow>" + args[1] + "</yellow>.</red>")); return; }
        teams.saveAsync();
        p.sendMessage(msg.raw("<green>Removed warp <yellow>" + args[1] + "</yellow>.</green>"));
    }

    private void handleEchest(CommandSender sender, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.echest", msg)) return;
        Optional<Team> opt = teams.getTeamOf(p.getUniqueId());
        if (opt.isEmpty()) { msg.send(p, "not-in-team"); return; }
        echests.open(p, opt.get().getId());
    }

    private void handleChest(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.chest", msg)) return;
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr chest <claim|remove|removeall></red>")); return; }
        Optional<Team> opt = teams.getTeamOf(p.getUniqueId());
        if (opt.isEmpty()) { msg.send(p, "not-in-team"); return; }
        Team team = opt.get();
        String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "removeall" -> {
                if (!team.isOwner(p.getUniqueId())) { msg.send(p, "not-leader"); return; }
                int removed = claims.removeAllForTeam(team.getId());
                p.sendMessage(msg.raw("<green>Removed <yellow>" + removed + "</yellow> chest claim(s).</green>"));
            }
            case "claim", "remove" -> {
                if (!team.isAdminOrOwner(p.getUniqueId())) { msg.send(p, "not-admin-or-owner"); return; }
                Block target = p.getTargetBlockExact(5);
                if (target == null || !(target.getState() instanceof Chest)) {
                    p.sendMessage(msg.raw("<red>Look at a chest within 5 blocks.</red>"));
                    return;
                }
                if (action.equals("claim")) {
                    switch (claims.claim(target, team.getId())) {
                        case SUCCESS -> p.sendMessage(msg.raw("<green>Chest claimed for your team.</green>"));
                        case ALREADY_CLAIMED_BY_YOU -> p.sendMessage(msg.raw("<gray>Your team already claimed this chest.</gray>"));
                        case CLAIMED_BY_OTHER -> p.sendMessage(msg.raw("<red>This chest is already claimed by another team.</red>"));
                        case LIMIT_REACHED -> p.sendMessage(msg.raw("<red>Team claim limit reached (" + plugin.getPluginConfig().maxClaimsPerTeam() + ").</red>"));
                    }
                } else {
                    if (claims.unclaim(target, team.getId())) {
                        p.sendMessage(msg.raw("<green>Chest claim removed.</green>"));
                    } else {
                        p.sendMessage(msg.raw("<red>This chest is not claimed by your team.</red>"));
                    }
                }
            }
            default -> p.sendMessage(msg.raw("<red>Usage: /tr chest <claim|remove|removeall></red>"));
        }
    }

    private void handleBal(CommandSender sender, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.bal", msg)) return;
        if (!economy.isAvailable()) { msg.send(p, "vault-missing"); return; }
        Optional<Team> opt = teams.getTeamOf(p.getUniqueId());
        if (opt.isEmpty()) { msg.send(p, "not-in-team"); return; }
        Team team = opt.get();
        p.sendMessage(msg.raw("<gold>" + team.getName() + "</gold> <gray>balance:</gray> <green>" + String.format(Locale.US, "%.2f", team.getBalance()) + "</green>"));
    }

    private void handleBalTop(CommandSender sender, Messages msg) {
        if (!policy.checkPermission(sender, "teamranks.cmd.baltop", msg)) return;
        if (!economy.isAvailable()) { msg.send(sender, "vault-missing"); return; }
        List<Team> sorted = new ArrayList<>(teams.getLadder().getOrderedTeams());
        sorted.sort(Comparator.comparingDouble(Team::getBalance).reversed());
        if (sorted.isEmpty()) { msg.send(sender, "no-teams"); return; }
        sender.sendMessage(msg.raw("<gold><bold>Team Balances</bold></gold>"));
        int limit = Math.min(10, sorted.size());
        for (int i = 0; i < limit; i++) {
            Team t = sorted.get(i);
            sender.sendMessage(msg.parse("<yellow>#" + (i + 1) + "</yellow> <gold>" + t.getName()
                    + "</gold> <gray>-</gray> <green>" + String.format(Locale.US, "%.2f", t.getBalance()) + "</green>"));
        }
    }

    private void handleDeposit(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.deposit", msg)) return;
        if (!economy.isAvailable()) { msg.send(p, "vault-missing"); return; }
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr deposit <amount></red>")); return; }
        Optional<Team> opt = teams.getTeamOf(p.getUniqueId());
        if (opt.isEmpty()) { msg.send(p, "not-in-team"); return; }
        double amount = parsePositiveAmount(args[1]);
        if (amount <= 0) { p.sendMessage(msg.raw("<red>Enter a positive amount.</red>")); return; }
        if (!economy.withdraw(p, amount)) { p.sendMessage(msg.raw("<red>Insufficient funds.</red>")); return; }
        Team team = opt.get();
        team.setBalance(team.getBalance() + amount);
        teams.saveAsync();
        p.sendMessage(msg.raw("<green>Deposited <gold>" + String.format(Locale.US, "%.2f", amount) + "</gold> into team bank.</green>"));
    }

    private void handleWithdraw(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
        if (!policy.checkPermission(p, "teamranks.cmd.withdraw", msg)) return;
        if (!economy.isAvailable()) { msg.send(sender, "vault-missing"); return; }
        if (args.length < 2) { p.sendMessage(msg.raw("<red>Usage: /tr withdraw <amount></red>")); return; }
        Optional<Team> opt = teams.getTeamOf(p.getUniqueId());
        if (opt.isEmpty()) { msg.send(p, "not-in-team"); return; }
        Team team = opt.get();
        if (!team.isAdminOrOwner(p.getUniqueId())) { msg.send(p, "not-admin-or-owner"); return; }
        double amount = parsePositiveAmount(args[1]);
        if (amount <= 0) { p.sendMessage(msg.raw("<red>Enter a positive amount.</red>")); return; }
        if (team.getBalance() < amount) { p.sendMessage(msg.raw("<red>Team bank does not have enough funds.</red>")); return; }
        if (!economy.deposit(p, amount)) { p.sendMessage(msg.raw("<red>Economy deposit failed.</red>")); return; }
        team.setBalance(team.getBalance() - amount);
        teams.saveAsync();
        p.sendMessage(msg.raw("<green>Withdrew <gold>" + String.format(Locale.US, "%.2f", amount) + "</gold> from team bank.</green>"));
    }

    private static double parsePositiveAmount(String raw) {
        try {
            double v = Double.parseDouble(raw);
            if (Double.isNaN(v) || Double.isInfinite(v) || v <= 0.0) return -1.0;
            return v;
        } catch (NumberFormatException e) {
            return -1.0;
        }
    }
}
