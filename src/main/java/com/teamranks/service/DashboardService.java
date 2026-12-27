package com.teamranks.service;

import com.teamranks.config.Messages;
import com.teamranks.config.PluginConfig;
import com.teamranks.core.GameMode;
import com.teamranks.core.Team;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Built-in live sidebar scoreboard / points dashboard using Paper's Adventure Scoreboard API.
 * Uses NumberFormat.blank() and Score#customName(Component) so there are no ugly numbers,
 * zero legacy color codes, and no flicker. Players can toggle it via /tr board.
 */
public final class DashboardService implements Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String OBJECTIVE_NAME = "teamranks_dash";
    private static final int MAX_LINES = 15;

    private static final Set<String> SAFE_COLORS = Set.of(
            "black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple",
            "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple",
            "yellow", "white"
    );

    private final Plugin plugin;
    private final TeamService teams;
    private final CombatService combat;
    private final RewardService rewards;
    private volatile PluginConfig config;

    private final Set<UUID> hiddenPlayers = new HashSet<>();
    private final Map<UUID, Scoreboard> playerBoards = new HashMap<>();
    private BukkitTask task;

    public DashboardService(
            Plugin plugin,
            TeamService teams,
            CombatService combat,
            RewardService rewards,
            PluginConfig config
    ) {
        this.plugin = plugin;
        this.teams = teams;
        this.combat = combat;
        this.rewards = rewards;
        this.config = config;
    }

    public void setConfig(PluginConfig config) {
        this.config = config;
        if (!config.dashboardEnabled()) {
            clearAll();
        }
        startScheduler();
    }

    public void startScheduler() {
        stopScheduler();
        if (!config.dashboardEnabled()) {
            return;
        }
        long period = Math.max(5L, config.dashboardRefreshTicks());
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAll, 10L, period);
    }

    public void stopScheduler() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    public boolean togglePlayer(Player player) {
        UUID id = player.getUniqueId();
        if (hiddenPlayers.remove(id)) {
            if (config.dashboardEnabled()) {
                updatePlayer(player);
            }
            return true;
        }
        hiddenPlayers.add(id);
        clearPlayer(player);
        return false;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        updatePlayer(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        handleQuit(event.getPlayer().getUniqueId());
    }

    public void handleQuit(UUID playerId) {
        playerBoards.remove(playerId);
    }

    public void clearAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            clearPlayer(p);
        }
        playerBoards.clear();
    }

    private void clearPlayer(Player player) {
        playerBoards.remove(player.getUniqueId());
        if (Bukkit.getScoreboardManager() != null) {
            player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        }
    }

    private void tickAll() {
        if (!config.dashboardEnabled()) {
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!hiddenPlayers.contains(p.getUniqueId())) {
                updatePlayer(p);
            }
        }
    }

    public void updatePlayer(Player player) {
        if (!config.dashboardEnabled() || hiddenPlayers.contains(player.getUniqueId())) {
            return;
        }
        if (Bukkit.getScoreboardManager() == null) {
            return;
        }

        UUID id = player.getUniqueId();
        Scoreboard board = playerBoards.get(id);
        if (board == null) {
            board = Bukkit.getScoreboardManager().getNewScoreboard();
            Objective obj = board.registerNewObjective(OBJECTIVE_NAME, Criteria.DUMMY, MM.deserialize(config.dashboardTitle()));
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
            obj.numberFormat(NumberFormat.blank());
            playerBoards.put(id, board);
        }
        if (player.getScoreboard() != board) {
            player.setScoreboard(board);
        }

        Objective obj = board.getObjective(OBJECTIVE_NAME);
        if (obj == null) {
            obj = board.registerNewObjective(OBJECTIVE_NAME, Criteria.DUMMY, MM.deserialize(config.dashboardTitle()));
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
            obj.numberFormat(NumberFormat.blank());
        }
        obj.displayName(MM.deserialize(config.dashboardTitle()));

        List<Component> lines = buildLines(player);
        int count = Math.min(MAX_LINES, lines.size());

        // Set lines from top (higher score) to bottom (lower score)
        for (int i = 0; i < MAX_LINES; i++) {
            String entryKey = "tr_line_" + i;
            if (i < count) {
                Score score = obj.getScore(entryKey);
                score.setScore(MAX_LINES - i);
                score.customName(lines.get(i));
            } else {
                board.resetScores(entryKey);
            }
        }
    }

    private List<Component> buildLines(Player player) {
        List<Component> lines = new ArrayList<>();
        GameMode mode = teams.getActiveMode();
        String modeLabel = mode == null
                ? "<gray>Unstarted</gray>"
                : "<aqua>" + mode.name() + "</aqua>" + (teams.isRunning() ? "" : " <yellow>(Paused)</yellow>");
        lines.add(MM.deserialize("<gray>Mode:</gray> " + modeLabel));

        long tagSec = combat.getTagRemainingSeconds(player.getUniqueId());
        if (tagSec > 0) {
            lines.add(MM.deserialize("<red><bold>TAGGED:</bold></red> <yellow>" + tagSec + "s</yellow>"));
        }

        lines.add(MM.deserialize("<dark_gray>────────────</dark_gray>"));

        Optional<Team> teamOpt = teams.getTeamOf(player.getUniqueId());
        if (teamOpt.isEmpty()) {
            lines.add(MM.deserialize("<gray>Team:</gray> <white>None</white>"));
        } else {
            Team team = teamOpt.get();
            int rank = teams.getRank(team.getId());
            String color = sanitizeColor(team.getColor());
            lines.add(MM.deserialize("<gray>Team:</gray> <" + color + ">" + escape(team.getName()) + "</" + color + "> <yellow>#" + rank + "</yellow>"));
            if (mode == GameMode.POINTS) {
                lines.add(MM.deserialize("<gray>Points:</gray> <aqua><bold>" + team.getPoints() + "</bold></aqua>"));
            }
            if (team.getChosenWeapon() != null) {
                lines.add(MM.deserialize("<gray>Weapon:</gray> <gold>" + team.getChosenWeapon().name() + "</gold>"));
            }
            if (teams.isRunning()) {
                long holdSec = rewards.getRemainingSeconds(team.getId());
                if (holdSec > 0) {
                    lines.add(MM.deserialize("<gray>Hold:</gray> <yellow>" + Messages.formatDuration(holdSec) + "</yellow>"));
                }
            }
        }

        int topLimit = config.dashboardTopTeams();
        List<Team> ordered = teams.getLadder().getOrderedTeams();
        if (topLimit > 0 && !ordered.isEmpty()) {
            lines.add(MM.deserialize("<dark_gray>────────────</dark_gray>"));
            lines.add(MM.deserialize("<gold><bold>Leaderboard</bold></gold>"));
            int show = Math.min(topLimit, Math.min(ordered.size(), MAX_LINES - lines.size()));
            for (int i = 0; i < show; i++) {
                Team t = ordered.get(i);
                String c = sanitizeColor(t.getColor());
                String name = t.getName().length() > 10 ? t.getName().substring(0, 10) : t.getName();
                if (mode == GameMode.POINTS) {
                    lines.add(MM.deserialize("<yellow>#" + (i + 1) + "</yellow> <" + c + ">" + escape(name) + "</" + c + "> <aqua>" + t.getPoints() + "</aqua>"));
                } else {
                    lines.add(MM.deserialize("<yellow>#" + (i + 1) + "</yellow> <" + c + ">" + escape(name) + "</" + c + "> <gray>(" + t.getRosterSize() + ")</gray>"));
                }
            }
        }
        return lines;
    }

    private static String sanitizeColor(String raw) {
        if (raw == null) return "gold";
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        return SAFE_COLORS.contains(lower) ? lower : "gold";
    }

    private static String escape(String text) {
        return text == null ? "" : MM.escapeTags(text);
    }
}
