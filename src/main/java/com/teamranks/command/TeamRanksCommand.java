package com.teamranks.command;

import com.teamranks.TeamRanksPlugin;
import com.teamranks.config.Messages;
import com.teamranks.config.PluginConfig;
import com.teamranks.core.GameMode;
import com.teamranks.core.Team;
import com.teamranks.core.TeamRole;
import com.teamranks.core.WeaponAbilityState;
import com.teamranks.integration.IntegrationService;
import com.teamranks.service.AdminGuiService;
import com.teamranks.service.AnnouncementService;
import com.teamranks.service.ChatService;
import com.teamranks.service.ChestClaimService;
import com.teamranks.service.CommandPolicyService;
import com.teamranks.service.DashboardService;
import com.teamranks.service.EconomyService;
import com.teamranks.service.ModeService;
import com.teamranks.service.RewardService;
import com.teamranks.service.StorageService;
import com.teamranks.service.TeamEnderChestService;
import com.teamranks.service.TeamService;
import com.teamranks.service.TeleportService;
import com.teamranks.service.WeaponChoiceGuiService;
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
 * Root /tr (aliases: /teamranks, /team) command dispatcher and tab completer.
 */
public final class TeamRanksCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN_PERM = "teamranks.admin";

    private final TeamRanksPlugin plugin;
    private final TeamService teams;
    private final ChatService chat;
    private final AnnouncementService announcements;
    private final CommandPolicyService policy;
    private final TeamSocialCommands social;
    private final TeamWorldCommands world;
    private final TeamAdminCommands admin;
    private final TeamEnderChestService echests;
    private final ChestClaimService claims;
    private final EconomyService economy;
    private final StorageService storage;
    private final ModeService modes;
    private final RewardService rewards;
    private final WeaponChoiceGuiService weaponPicker;
    private final DashboardService dashboard;

    public TeamRanksCommand(
            TeamRanksPlugin plugin,
            TeamService teams,
            ChatService chat,
            TeleportService teleports,
            TeamEnderChestService echests,
            ChestClaimService claims,
            EconomyService economy,
            StorageService storage,
            ModeService modes,
            RewardService rewards,
            IntegrationService integrations,
            AdminGuiService adminGui,
            WeaponChoiceGuiService weaponPicker,
            DashboardService dashboard,
            AnnouncementService announcements,
            CommandPolicyService policy
    ) {
        this.plugin = plugin;
        this.teams = teams;
        this.chat = chat;
        this.echests = echests;
        this.claims = claims;
        this.economy = economy;
        this.storage = storage;
        this.modes = modes;
        this.rewards = rewards;
        this.weaponPicker = weaponPicker;
        this.dashboard = dashboard;
        this.announcements = announcements;
        this.policy = policy;
        this.social = new TeamSocialCommands(plugin, teams, chat, announcements, policy);
        this.world = new TeamWorldCommands(plugin, teams, teleports, echests, claims, economy, policy);
        this.admin = new TeamAdminCommands(plugin, teams, chat, claims, echests, modes, integrations, adminGui);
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
            case "admin" -> admin.handle(sender, args, msg);
            case "weapon" -> handleWeapon(sender, args, msg);
            case "board", "dashboard", "scoreboard" -> {
                if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return true; }
                if (!policy.checkPermission(p, "teamranks.cmd.board", msg)) return true;
                boolean shown = dashboard.togglePlayer(p);
                p.sendMessage(msg.raw("<green>Points dashboard is now " + (shown ? "<yellow>ON</yellow>" : "<gray>OFF</gray>") + ".</green>"));
            }
            case "storage" -> {
                if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return true; }
                if (!policy.checkPermission(p, "teamranks.cmd.storage", msg)) return true;
                storage.open(p);
            }
            case "claim" -> {
                if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return true; }
                if (!policy.checkPermission(p, "teamranks.cmd.claim", msg)) return true;
                int claimed = rewards.claimOverflow(p);
                if (claimed == 0 && !rewards.hasUnclaimedItems(p.getUniqueId())) {
                    p.sendMessage(msg.raw("<gray>You have no unclaimed reward items.</gray>"));
                } else if (rewards.hasUnclaimedItems(p.getUniqueId())) {
                    p.sendMessage(msg.raw("<yellow>Claimed <green>" + claimed + "</green> stack(s). Clear space and run <gold>/tr claim</gold> for the rest.</yellow>"));
                } else {
                    p.sendMessage(msg.raw("<green>Claimed <yellow>" + claimed + "</yellow> reward stack(s)!</green>"));
                }
            }
            case "start" -> handleStart(sender, args, msg);
            case "stop" -> {
                if (!policy.checkPermission(sender, "teamranks.admin.stop", msg)) return true;
                modes.stopMode();
                sender.sendMessage(msg.raw("<yellow>TeamRanks stopped. Health modifiers removed.</yellow>"));
            }
            case "reset" -> {
                if (!policy.checkPermission(sender, "teamranks.admin.reset", msg)) return true;
                modes.resetMode();
                sender.sendMessage(msg.raw("<red>TeamRanks reset. Mode, points, and health modifiers cleared.</red>"));
            }
            case "setpoints" -> handleSetPoints(sender, args, msg);
            case "setrank" -> handleSetRankShortcut(sender, args, msg);
            case "reload" -> {
                if (!policy.checkPermission(sender, "teamranks.admin.reload", msg)) {
                    return true;
                }
                plugin.reloadPluginConfig();
                msg.send(sender, "reloaded");
            }
            default -> {
                if (!social.handle(sender, sub, args, msg) && !world.handle(sender, sub, args, msg)) {
                    msg.send(sender, "unknown-subcommand");
                }
            }
        }
        return true;
    }

    private void handleAdminStub(CommandSender sender, String[] args, Messages msg) {
        if (!sender.hasPermission(ADMIN_PERM)) {
            msg.send(sender, "no-permission");
            return;
        }
        if (args.length >= 2 && args[1].equalsIgnoreCase("reload")) {
            plugin.reloadPluginConfig();
            msg.send(sender, "reloaded");
            return;
        }
        if (args.length >= 2 && args[1].equalsIgnoreCase("version")) {
            sender.sendMessage(msg.raw("<gold>TeamRanks</gold> <gray>v" + plugin.getPluginMeta().getVersion() + "</gray>"));
            return;
        }
        if (args.length >= 2 && args[1].equalsIgnoreCase("spy")) {
            if (!(sender instanceof Player p)) { msg.send(sender, "player-only"); return; }
            boolean enabled = chat.toggleSpy(p.getUniqueId());
            p.sendMessage(msg.raw("<green>Chat spy is now " + (enabled ? "<yellow>ON</yellow>" : "<gray>OFF</gray>") + ".</green>"));
            return;
        }
        msg.send(sender, "not-implemented");
    }

    private void handleSetRankShortcut(CommandSender sender, String[] args, Messages msg) {
        if (!policy.checkPermission(sender, "teamranks.admin.setrank", msg)) {
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(msg.raw("<red>Usage: /tr setrank <team> <rank></red>"));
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

    private void handleStart(CommandSender sender, String[] args, Messages msg) {
        if (!policy.checkPermission(sender, "teamranks.admin.start", msg)) {
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(msg.raw("<red>Usage: /tr start <wipe|points></red>"));
            return;
        }
        GameMode mode;
        try {
            mode = GameMode.valueOf(args[1].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            sender.sendMessage(msg.raw("<red>Usage: /tr start <wipe|points></red>"));
            return;
        }
        if (!modes.startMode(mode)) {
            msg.send(sender, "no-teams");
            return;
        }
        announcements.broadcastGlobal(msg.raw("<green><bold>Started " + mode.name() + " mode!</bold></green>"));
    }

    private void handleSetPoints(CommandSender sender, String[] args, Messages msg) {
        if (!policy.checkPermission(sender, "teamranks.admin.setpoints", msg)) {
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(msg.raw("<red>Usage: /tr setpoints <team> <points></red>"));
            return;
        }
        Optional<Team> opt = teams.getTeamByName(args[1]);
        if (opt.isEmpty()) {
            msg.send(sender, "team-not-found", Map.of("team", args[1]));
            return;
        }
        int pts;
        try {
            pts = Math.max(0, Integer.parseInt(args[2]));
        } catch (NumberFormatException e) {
            sender.sendMessage(msg.raw("<red>Invalid points number.</red>"));
            return;
        }
        Team team = opt.get();
        modes.setTeamPoints(team.getId(), pts);
        sender.sendMessage(msg.raw("<green>Set <gold>" + team.getName() + "</gold> points to <aqua>" + pts + "</aqua>.</green>"));
    }

    private void handleCreate(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player player)) {
            msg.send(sender, "player-only");
            return;
        }
        if (!policy.checkPermission(player, "teamranks.cmd.create", msg)
                || !policy.checkCooldown(player, "create", msg)) {
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(msg.raw("<red>Usage: /tr create <name></red>"));
            return;
        }
        PluginConfig cfg = plugin.getPluginConfig();
        String name = args[1];
        switch (teams.createTeam(player.getUniqueId(), name)) {
            case SUCCESS -> {
                policy.markUsed(player, "create");
                msg.send(player, "team-created", Map.of("team", name));
            }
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
        if (!policy.checkPermission(player, "teamranks.cmd.invite", msg)) {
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
            case NOT_AUTHORIZED -> msg.send(player, "not-admin-or-owner");
            case ROSTER_LOCKED -> msg.send(player, "roster-locked");
            case TARGET_BANNED -> msg.send(player, "team-banned", Map.of("team", teams.getTeamOf(player.getUniqueId()).map(Team::getName).orElse("")));
            case TARGET_ALREADY_IN_TEAM -> msg.send(player, "already-in-team");
            case TEAM_FULL -> msg.send(player, "team-full", Map.of("max", String.valueOf(plugin.getPluginConfig().maxTeamSize())));
        }
    }

    private void handleAccept(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player player)) {
            msg.send(sender, "player-only");
            return;
        }
        if (!policy.checkPermission(player, "teamranks.cmd.accept", msg)) {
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
            case BANNED -> msg.send(player, "team-banned", Map.of("team", teamName));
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
        if (!policy.checkPermission(player, "teamranks.cmd.leave", msg)) {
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
        if (!policy.checkPermission(player, "teamranks.cmd.kick", msg)) {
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
            case NOT_AUTHORIZED -> msg.send(player, "not-admin-or-owner");
            case ROLE_TOO_HIGH -> msg.send(player, "cannot-target-role");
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
        if (!policy.checkPermission(player, "teamranks.cmd.disband", msg)) {
            return;
        }
        Optional<Team> before = teams.getTeamOf(player.getUniqueId());
        TeamService.DisbandResult res = teams.disbandTeam(player.getUniqueId());
        switch (res) {
            case SUCCESS -> before.ifPresent(team -> {
                handleDisbandPayout(player, team);
                announcements.sendToTeam(team, msg.get("team-disbanded", Map.of("team", team.getName())));
            });
            case NOT_IN_TEAM -> msg.send(player, "not-in-team");
            case NOT_OWNER -> msg.send(player, "not-leader");
            case ROSTER_LOCKED -> msg.send(player, "roster-locked");
        }
    }

    private void handleDisbandPayout(Player owner, Team team) {
        claims.removeAllForTeam(team.getId());
        List<org.bukkit.inventory.ItemStack> overflow = new ArrayList<>();
        for (var item : echests.removeAndDrain(team.getId())) {
            var leftover = owner.getInventory().addItem(item);
            overflow.addAll(leftover.values());
        }
        if (!overflow.isEmpty()) {
            rewards.queueItemsForClaim(owner.getUniqueId(), overflow);
            owner.sendMessage(plugin.getMessages().raw("<yellow>Some disbanded team items did not fit. Run <gold>/tr claim</gold> to receive them.</yellow>"));
        }
        if (team.getBalance() > 0 && economy.isAvailable()) {
            economy.deposit(owner, team.getBalance());
            team.setBalance(0.0);
        }
    }

    private void handleTop(CommandSender sender, Messages msg) {
        if (!policy.checkPermission(sender, "teamranks.cmd.top", msg)) {
            return;
        }
        List<Team> ordered = teams.getLadder().getOrderedTeams();
        if (ordered.isEmpty()) {
            msg.send(sender, "no-teams");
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
        if (!policy.checkPermission(sender, "teamranks.cmd.info", msg)) {
            return;
        }
        Optional<Team> opt;
        if (args.length >= 2) {
            opt = teams.getTeamByName(args[1]);
            if (opt.isEmpty()) {
                OfflinePlayer p = findOfflinePlayer(args[1]);
                if (p != null) {
                    opt = teams.getTeamOf(p.getUniqueId());
                }
            }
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
        String ownerName = nameOf(team.getOwnerId());
        List<String> memberLabels = new ArrayList<>();
        for (UUID m : team.getMembers()) {
            TeamRole role = team.getRole(m);
            String tag = role == TeamRole.OWNER ? "*" : (role == TeamRole.ADMIN ? "+" : "");
            memberLabels.add(tag + nameOf(m));
        }
        sender.sendMessage(msg.raw("<gold><bold>" + team.getName() + "</bold></gold> <gray>(Rank #" + rank + ")</gray>"));
        sender.sendMessage(msg.parse("<gray>Owner:</gray> <yellow>" + ownerName + "</yellow> <gray>| Open:</gray> <white>" + (team.isOpen() ? "Yes" : "No") + "</white>"));
        sender.sendMessage(msg.parse("<gray>Members (" + team.getRosterSize() + "/" + plugin.getPluginConfig().maxTeamSize()
                + "):</gray> <white>" + String.join(", ", memberLabels) + "</white>"));
        if (teams.getActiveMode() == GameMode.POINTS) {
            sender.sendMessage(msg.parse("<gray>Points:</gray> <aqua>" + team.getPoints() + "</aqua>"));
        }
        if (teams.isRunning()) {
            long remSec = rewards.getRemainingSeconds(team.getId());
            if (rewards.isPaid(team.getId())) {
                sender.sendMessage(msg.parse("<gray>Hold reward:</gray> <green>Claimed for this rank</green>"));
            } else if (remSec > 0) {
                sender.sendMessage(msg.parse("<gray>Hold reward in:</gray> <yellow>" + Messages.formatDuration(remSec) + "</yellow>"));
            }
        }
        String weaponLabel = team.getChosenWeapon() == null ? "Not chosen" : team.getChosenWeapon().name();
        sender.sendMessage(msg.parse("<gray>Weapon:</gray> <gold>" + weaponLabel + "</gold>"));
    }

    private void handleWeapon(CommandSender sender, String[] args, Messages msg) {
        if (!(sender instanceof Player p)) {
            msg.send(sender, "player-only");
            return;
        }
        if (!policy.checkPermission(p, "teamranks.cmd.weapon", msg)) {
            return;
        }
        if (args.length < 2) {
            weaponPicker.open(p);
            return;
        }
        WeaponAbilityState.WeaponType weapon;
        try {
            weapon = WeaponAbilityState.WeaponType.valueOf(args[1].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            p.sendMessage(msg.raw("<red>Usage: /tr weapon [sword|axe|trident|shield|bow|crossbow|mace|spear]</red>"));
            return;
        }
        weaponPicker.select(p, weapon);
    }

    private void sendHelp(CommandSender sender, Messages msg) {
        sender.sendMessage(msg.raw("<gold><bold>TeamRanks Commands</bold></gold> <gray>(alias: /team)</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr create <name></yellow> <gray>- Create a team</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr invite <player></yellow> <gray>- Invite a player (admin/owner)</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr accept <team></yellow> <gray>- Accept a team invite</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr leave</yellow> <gray>- Leave your current team</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr kick <player></yellow> <gray>- Kick a lower-role member (admin/owner)</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr disband</yellow> <gray>- Disband your team (owner)</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr top</yellow> <gray>- View team rankings</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr info [team|player]</yellow> <gray>- View team details</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr weapon [type]</yellow> <gray>- Choose your team's weapon (owner)</gray>"));
        sender.sendMessage(msg.parse("<yellow>/tr board</yellow> <gray>- Toggle the live points dashboard</gray>"));
        if (sender.hasPermission(ADMIN_PERM)) {
            sender.sendMessage(msg.parse("<red>/rank set <team> <rank> | /rank start</red> <gray>- Manual/random ranks</gray>"));
            sender.sendMessage(msg.parse("<red>/tr admin <subcommand> | reload</red>"));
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
        return Bukkit.getOfflinePlayerIfCached(name);
    }

    private String nameOf(UUID id) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        return op.getName() != null ? op.getName() : id.toString().substring(0, 8);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(List.of(
                    "create", "invite", "accept", "join", "leave", "kick", "disband",
                    "open", "ban", "unban", "promote", "demote", "setowner",
                    "name", "description", "tag", "color", "title",
                    "top", "info", "list", "rank", "chat", "allychat", "ally", "neutral", "pvp",
                    "home", "sethome", "delhome", "warp", "warps", "setwarp", "delwarp",
                    "echest", "chest", "bal", "baltop", "deposit", "withdraw",
                    "storage", "claim", "weapon", "board", "dashboard", "help"
            ));
            if (sender.hasPermission(ADMIN_PERM)) {
                subs.addAll(List.of("admin", "start", "stop", "reset", "setrank", "setpoints", "reload"));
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
                case "weapon" -> filterPrefix(List.of("sword", "axe", "trident", "shield", "bow", "crossbow", "mace", "spear"), args[1]);
                case "start" -> sender.hasPermission(ADMIN_PERM)
                        ? filterPrefix(List.of("wipe", "points"), args[1])
                        : List.of();
                case "admin" -> sender.hasPermission(ADMIN_PERM)
                        ? filterPrefix(TeamAdminCommands.SUBCOMMANDS, args[1])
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
