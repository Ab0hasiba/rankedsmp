package com.teamranks.service;

import com.teamranks.config.PluginConfig;
import com.teamranks.core.GameMode;
import com.teamranks.core.Ladder;
import com.teamranks.core.Team;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Displays team ranks, tags, colors, and (in Points mode) points in the built-in
 * Minecraft TAB menu using public Paper APIs only (no external TAB plugin needed).
 */
public final class TabListService {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private static final Set<String> SAFE_COLORS = Set.of(
            "black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple",
            "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple",
            "yellow", "white"
    );

    private final TeamService teams;
    private volatile PluginConfig config;

    public TabListService(TeamService teams, PluginConfig config) {
        this.teams = teams;
        this.config = config;
    }

    public void setConfig(PluginConfig config) {
        this.config = config;
        refreshAll();
    }

    /**
     * Computes a non-negative tab list sort weight so rank #1 appears above rank #2,
     * and unranked players (rank <= 0) appear at the bottom (weight 0).
     */
    public static int computeListOrder(int rank) {
        return Ladder.tabListOrder(rank);
    }

    public void refreshAll() {
        PluginConfig cfg = this.config;
        if (!cfg.tabEnabled()) {
            resetAll();
            return;
        }
        Component header = null;
        Component footer = null;
        if (cfg.tabHeaderFooterEnabled()) {
            header = buildHeader(cfg);
            footer = buildFooter(cfg);
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            applyEntry(player, cfg);
            if (cfg.tabHeaderFooterEnabled()) {
                player.sendPlayerListHeaderAndFooter(header, footer);
            } else {
                player.sendPlayerListHeaderAndFooter(Component.empty(), Component.empty());
            }
        }
    }

    public void refreshPlayer(Player player) {
        PluginConfig cfg = this.config;
        if (!cfg.tabEnabled()) {
            resetPlayer(player);
            return;
        }
        applyEntry(player, cfg);
        if (cfg.tabHeaderFooterEnabled()) {
            player.sendPlayerListHeaderAndFooter(buildHeader(cfg), buildFooter(cfg));
        }
    }

    public void resetAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            resetPlayer(player);
        }
    }

    private void resetPlayer(Player player) {
        player.playerListName(null);
        player.setPlayerListOrder(0);
        player.sendPlayerListHeaderAndFooter(Component.empty(), Component.empty());
    }

    private void applyEntry(Player player, PluginConfig cfg) {
        Optional<Team> opt = teams.getTeamOf(player.getUniqueId());
        if (opt.isEmpty()) {
            String raw = cfg.tabUnrankedFormat().replace("{player}", escape(player.getName()));
            player.playerListName(MM.deserialize(raw));
            player.setPlayerListOrder(cfg.tabSortByRank() ? computeListOrder(0) : 0);
            return;
        }
        Team team = opt.get();
        int rank = teams.getRank(team.getId());
        String color = sanitizeColor(team.getColor());
        String tag = team.getTag().isBlank() ? team.getName() : team.getTag();
        boolean showPts = cfg.tabShowPoints() && teams.getActiveMode() == GameMode.POINTS;

        String template = showPts ? cfg.tabFormatWithPoints() : cfg.tabFormat();
        String rendered = template
                .replace("{rank}", String.valueOf(rank))
                .replace("{team}", escape(team.getName()))
                .replace("{tag}", escape(tag))
                .replace("{color}", color)
                .replace("{points}", String.valueOf(team.getPoints()))
                .replace("{player}", escape(player.getName()));

        player.playerListName(MM.deserialize(rendered));
        player.setPlayerListOrder(cfg.tabSortByRank() ? computeListOrder(rank) : 0);
    }

    private Component buildHeader(PluginConfig cfg) {
        String modeLabel = teams.getActiveMode() == null
                ? "Unstarted"
                : teams.getActiveMode().name() + (teams.isRunning() ? "" : " (Paused)");
        String raw = cfg.tabHeader().replace("{mode}", escape(modeLabel));
        return MM.deserialize(raw);
    }

    private Component buildFooter(PluginConfig cfg) {
        int limit = cfg.tabFooterTopTeams();
        List<Team> ordered = teams.getLadder().getOrderedTeams();
        if (limit <= 0 || ordered.isEmpty()) {
            return Component.empty();
        }
        int count = Math.min(limit, ordered.size());
        boolean showPts = cfg.tabShowPoints() && teams.getActiveMode() == GameMode.POINTS;
        Component footer = MM.deserialize("<gold><bold>Top Teams</bold></gold>");
        for (int i = 0; i < count; i++) {
            Team team = ordered.get(i);
            String color = sanitizeColor(team.getColor());
            String line = "<yellow>#" + (i + 1) + "</yellow> <" + color + ">" + escape(team.getName()) + "</" + color + ">";
            if (showPts) {
                line += " <dark_gray>-</dark_gray> <aqua>" + team.getPoints() + " pts</aqua>";
            }
            footer = footer.append(Component.newline()).append(MM.deserialize(line));
        }
        return footer;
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
