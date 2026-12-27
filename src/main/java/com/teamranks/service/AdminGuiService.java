package com.teamranks.service;

import com.teamranks.TeamRanksPlugin;
import com.teamranks.config.Messages;
import com.teamranks.core.GameMode;
import com.teamranks.core.Team;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 4-page chest GUI for admins (/tr admin gui):
 *   MAIN      - Mode control (Start Wipe/Points, Stop, Reset, Randomize, Reload) + navigation
 *   TEAMS     - Paginated team ladder (reorder ranks, adjust points, open team echest)
 *   SETTINGS  - Live config.yml toggles and numeric steppers (auto-saved & reloaded)
 *   ABILITIES - Per-weapon passive & ultimate on/off toggles (auto-saved & reloaded)
 *
 * Uses public Paper APIs only; zero NMS/CraftBukkit/reflection.
 */
public final class AdminGuiService {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final int TEAMS_PER_PAGE = 45;

    public enum Page {
        MAIN,
        TEAMS,
        SETTINGS,
        ABILITIES
    }

    public record AdminGuiHolder(Page page, int subPage) implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private record ToggleSetting(int slot, String path, String label, Material icon, String description) {
    }

    private record IntStepperSetting(int slot, String path, String label, Material icon, int step, int shiftStep, int min, int max, String unit) {
    }

    private record WeaponSlot(int passiveSlot, int ultimateSlot, String key, String display, Material icon) {
    }

    private static final List<ToggleSetting> TOGGLES = List.of(
            new ToggleSetting(10, "tab.enabled", "TAB Rank Display", Material.NAME_TAG, "Show team ranks in TAB menu"),
            new ToggleSetting(11, "tab.sort-by-rank", "TAB Sort by Rank", Material.COMPARATOR, "Put #1 at the top of TAB"),
            new ToggleSetting(12, "tab.show-points", "TAB Show Points", Material.EXPERIENCE_BOTTLE, "Show team points in TAB (Points mode)"),
            new ToggleSetting(13, "tab.header-footer.enabled", "TAB Header/Footer", Material.PAPER, "Show mode header & top teams footer"),
            new ToggleSetting(14, "announcements.wipe.enabled", "Wipe Announcements", Material.TNT, "Announce team wipes in chat"),
            new ToggleSetting(15, "announcements.wipe.play-sound", "Wipe Thunder Sound", Material.LIGHTNING_ROD, "Play thunder sound on wipes"),
            new ToggleSetting(16, "announcements.rank-change.enabled", "Rank Announcements", Material.GOLDEN_APPLE, "Announce promotions & demotions"),
            new ToggleSetting(19, "announcements.rank-change.play-sound", "Rank Thunder Sound", Material.BELL, "Play thunder sound on rank changes"),
            new ToggleSetting(20, "abilities.enabled", "Weapon Abilities", Material.NETHERITE_SWORD, "Master switch for all 8 weapons"),
            new ToggleSetting(21, "abilities.passives-for-all-ranked", "All-Ranked Passives", Material.ENCHANTED_BOOK, "All ranked teams get weapon passives"),
            new ToggleSetting(22, "abilities.team-choice.enabled", "Team Weapon Choice", Material.SMITHING_TABLE, "Each team owner picks one weapon"),
            new ToggleSetting(23, "dashboard.enabled", "Points Dashboard", Material.OAK_SIGN, "Live sidebar points & rank dashboard")
    );

    private static final List<IntStepperSetting> STEPPERS = List.of(
            new IntStepperSetting(28, "teams.max-size", "Max Team Size", Material.PLAYER_HEAD, 1, 2, 1, 50, " players"),
            new IntStepperSetting(29, "alliances.max-allies", "Max Allies per Team", Material.TOTEM_OF_UNDYING, 1, 1, 0, 50, " allies"),
            new IntStepperSetting(30, "combat.tag-duration-seconds", "Combat Tag Duration", Material.IRON_SWORD, 5, 15, 1, 600, "s"),
            new IntStepperSetting(31, "wipe.attempt-duration-seconds", "Wipe Attempt Timer", Material.CLOCK, 60, 300, 10, 86400, "s"),
            new IntStepperSetting(32, "points.environment-loss", "Environment Point Loss", Material.LAVA_BUCKET, 1, 5, 0, 10000, " pts"),
            new IntStepperSetting(33, "abilities.ultimate-base-cooldown-seconds", "Ultimate Cooldown Base", Material.ENDER_PEARL, 10, 30, 0, 3600, "s"),
            new IntStepperSetting(34, "hold-rewards.duration-seconds", "Hold Reward Timer", Material.CHEST, 3600, 21600, 10, 31536000, "s"),
            new IntStepperSetting(37, "teleports.warmup-seconds", "Teleport Warm-up", Material.COMPASS, 1, 5, 0, 120, "s"),
            new IntStepperSetting(38, "abilities.team-choice.change-cooldown-seconds", "Weapon Change Timer", Material.ANVIL, 3600, 21600, -1, 31536000, "s")
    );

    private static final List<WeaponSlot> WEAPONS = List.of(
            new WeaponSlot(10, 19, "sword", "Sword", Material.NETHERITE_SWORD),
            new WeaponSlot(11, 20, "axe", "Axe", Material.NETHERITE_AXE),
            new WeaponSlot(12, 21, "trident", "Trident", Material.TRIDENT),
            new WeaponSlot(13, 22, "shield", "Shield", Material.SHIELD),
            new WeaponSlot(14, 23, "bow", "Bow", Material.BOW),
            new WeaponSlot(15, 24, "crossbow", "Crossbow", Material.CROSSBOW),
            new WeaponSlot(16, 25, "mace", "Mace", Material.MACE),
            new WeaponSlot(17, 26, "spear", "Spear", Material.ARROW)
    );

    private final TeamRanksPlugin plugin;
    private final TeamService teams;
    private final ModeService modes;
    private final TeamEnderChestService echests;
    private final RewardService rewards;
    private final AnnouncementService announcements;

    public AdminGuiService(
            TeamRanksPlugin plugin,
            TeamService teams,
            ModeService modes,
            TeamEnderChestService echests,
            RewardService rewards,
            AnnouncementService announcements
    ) {
        this.plugin = plugin;
        this.teams = teams;
        this.modes = modes;
        this.echests = echests;
        this.rewards = rewards;
        this.announcements = announcements;
    }

    public void openMain(Player player) {
        Inventory inv = Bukkit.createInventory(
                new AdminGuiHolder(Page.MAIN, 0),
                27,
                line("<gold><bold>TeamRanks Admin</bold></gold>")
        );
        fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        String modeLabel = teams.getActiveMode() == null
                ? "<gray>Unstarted</gray>"
                : "<aqua>" + teams.getActiveMode().name() + "</aqua> " + (teams.isRunning() ? "<green>(Running)</green>" : "<yellow>(Paused)</yellow>");

        inv.setItem(4, item(Material.NETHER_STAR, "<gold><bold>Status</bold></gold>", List.of(
                "<gray>Mode: " + modeLabel,
                "<gray>Teams: <white>" + teams.getLadder().size() + "</white>",
                "<gray>Max Size: <white>" + plugin.getPluginConfig().maxTeamSize() + "</white>"
        )));

        inv.setItem(10, item(Material.IRON_SWORD, "<red><bold>Start Wipe Mode</bold></red>", List.of(
                "<gray>Randomizes ranks and starts Wipe mode",
                "<yellow>Click to start"
        )));
        inv.setItem(11, item(Material.EMERALD, "<green><bold>Start Points Mode</bold></green>", List.of(
                "<gray>Sets teams to " + plugin.getPluginConfig().startPoints() + " pts (random order)",
                "<yellow>Click to start"
        )));
        inv.setItem(12, item(Material.ORANGE_CONCRETE, "<gold><bold>Stop Mode</bold></gold>", List.of(
                "<gray>Pauses hold timers & removes health buffs",
                "<yellow>Click to stop"
        )));
        inv.setItem(13, item(Material.RED_CONCRETE, "<dark_red><bold>Reset Mode</bold></dark_red>", List.of(
                "<gray>Clears mode, points, timers & health buffs",
                "<red>Shift-click to confirm reset"
        )));
        inv.setItem(14, item(Material.ENDER_EYE, "<light_purple><bold>Randomize Ranks</bold></light_purple>", List.of(
                "<gray>Same as /rank start",
                "<yellow>Click to shuffle all teams"
        )));
        inv.setItem(15, item(Material.GOLDEN_HELMET, "<aqua><bold>Teams & Ranks</bold></aqua>", List.of(
                "<gray>Promote, demote, edit points & view echests",
                "<yellow>Click to open"
        )));
        inv.setItem(16, item(Material.COMPARATOR, "<yellow><bold>Quick Settings</bold></yellow>", List.of(
                "<gray>Toggle TAB, sounds, abilities & adjust numbers",
                "<yellow>Click to open"
        )));
        inv.setItem(21, item(Material.NETHERITE_SWORD, "<gold><bold>Weapon Abilities</bold></gold>", List.of(
                "<gray>Toggle each weapon's passive & ultimate",
                "<yellow>Click to open"
        )));
        inv.setItem(23, item(Material.BOOK, "<green><bold>Reload Config</bold></green>", List.of(
                "<gray>Reloads config.yml, messages.yml & rewards.yml",
                "<yellow>Click to reload"
        )));

        player.openInventory(inv);
    }

    public void openTeams(Player player, int page) {
        List<Team> ordered = teams.getLadder().getOrderedTeams();
        int maxPage = Math.max(0, (ordered.size() - 1) / TEAMS_PER_PAGE);
        int clampedPage = Math.max(0, Math.min(page, maxPage));

        Inventory inv = Bukkit.createInventory(
                new AdminGuiHolder(Page.TEAMS, clampedPage),
                54,
                line("<aqua><bold>Teams & Ranks</bold></aqua> <gray>(" + (clampedPage + 1) + "/" + (maxPage + 1) + ")</gray>")
        );

        int start = clampedPage * TEAMS_PER_PAGE;
        int end = Math.min(ordered.size(), start + TEAMS_PER_PAGE);
        for (int i = start; i < end; i++) {
            Team team = ordered.get(i);
            int rank = i + 1;
            String ownerName = ownerName(team.getOwnerId());
            long holdSec = rewards.getRemainingSeconds(team.getId());
            List<String> lore = new ArrayList<>();
            lore.add("<gray>Rank: <yellow>#" + rank + "</yellow>");
            lore.add("<gray>Owner: <white>" + escape(ownerName) + "</white>");
            lore.add("<gray>Roster: <white>" + team.getRosterSize() + "/" + plugin.getPluginConfig().maxTeamSize() + "</white>");
            if (teams.getActiveMode() == GameMode.POINTS) {
                lore.add("<gray>Points: <aqua>" + team.getPoints() + "</aqua>");
            }
            if (team.getBalance() > 0) {
                lore.add("<gray>Balance: <green>" + String.format(Locale.US, "%.2f", team.getBalance()) + "</green>");
            }
            if (teams.isRunning() && holdSec > 0) {
                lore.add("<gray>Hold reward: <yellow>" + Messages.formatDuration(holdSec) + "</yellow>");
            }
            lore.add("");
            lore.add("<green>Left-click:</green> <gray>Rank up (#" + Math.max(1, rank - 1) + ")</gray>");
            lore.add("<red>Right-click:</red> <gray>Rank down (#" + Math.min(ordered.size(), rank + 1) + ")</gray>");
            lore.add("<aqua>Shift-L / Shift-R:</aqua> <gray>+10 / -10 points</gray>");
            lore.add("<light_purple>Middle-click / Drop (Q):</light_purple> <gray>View echest</gray>");

            Material banner = colorBanner(team.getColor());
            inv.setItem(i - start, item(banner, "<yellow>#" + rank + "</yellow> <gold><bold>" + escape(team.getName()) + "</bold></gold>", lore));
        }

        fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        inv.setItem(49, item(Material.ARROW, "<yellow>Back to Admin Menu</yellow>", List.of()));
        if (clampedPage > 0) {
            inv.setItem(45, item(Material.SPECTRAL_ARROW, "<aqua>Previous Page</aqua>", List.of()));
        }
        if (clampedPage < maxPage) {
            inv.setItem(53, item(Material.SPECTRAL_ARROW, "<aqua>Next Page</aqua>", List.of()));
        }
        player.openInventory(inv);
    }

    public void openSettings(Player player) {
        Inventory inv = Bukkit.createInventory(
                new AdminGuiHolder(Page.SETTINGS, 0),
                54,
                line("<yellow><bold>Quick Settings</bold></yellow>")
        );
        fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        for (ToggleSetting t : TOGGLES) {
            boolean enabled = plugin.getConfig().getBoolean(t.path(), false);
            inv.setItem(t.slot(), item(
                    enabled ? t.icon() : Material.GRAY_DYE,
                    (enabled ? "<green>✔ " : "<red>✘ ") + t.label(),
                    List.of(
                            "<gray>" + t.description(),
                            "<gray>Status: " + (enabled ? "<green>ON</green>" : "<red>OFF</red>"),
                            "<dark_gray>" + t.path() + "</dark_gray>",
                            "<yellow>Click to toggle"
                    )
            ));
        }

        for (IntStepperSetting s : STEPPERS) {
            int val = plugin.getConfig().getInt(s.path(), s.min());
            String valueDisplay = (s.path().equals("abilities.team-choice.change-cooldown-seconds") && val < 0)
                    ? "LOCKED (-1)"
                    : (s.path().equals("abilities.team-choice.change-cooldown-seconds") && val == 0)
                            ? "Anytime (0s)"
                            : val + s.unit();
            String warn = (s.path().equals("teams.max-size") && val > 8)
                    ? "<red>Warning: >8 may unbalance buffs/wipes</red>"
                    : null;
            List<String> lore = new ArrayList<>();
            lore.add("<gray>Value: <aqua>" + valueDisplay + "</aqua>");
            lore.add("<dark_gray>" + s.path() + "</dark_gray>");
            if (warn != null) lore.add(warn);
            lore.add("<green>Left-click:</green> <gray>+" + s.step() + " (Shift: +" + s.shiftStep() + ")</gray>");
            lore.add("<red>Right-click:</red> <gray>-" + s.step() + " (Shift: -" + s.shiftStep() + ")</gray>");
            inv.setItem(s.slot(), item(s.icon(), "<gold>" + s.label() + "</gold>", lore));
        }

        inv.setItem(49, item(Material.ARROW, "<yellow>Back to Admin Menu</yellow>", List.of()));
        player.openInventory(inv);
    }

    public void openAbilities(Player player) {
        Inventory inv = Bukkit.createInventory(
                new AdminGuiHolder(Page.ABILITIES, 0),
                45,
                line("<gold><bold>Weapon Abilities</bold></gold>")
        );
        fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        boolean master = plugin.getConfig().getBoolean("abilities.enabled", true);
        inv.setItem(4, item(
                master ? Material.BEACON : Material.BARRIER,
                (master ? "<green>Master Switch: ON</green>" : "<red>Master Switch: OFF</red>"),
                List.of(
                        "<gray>Ultimate Ranks: <yellow>" + plugin.getConfig().getIntegerList("abilities.ultimate-ranks") + "</yellow>",
                        "<gray>Base Cooldown: <aqua>" + plugin.getConfig().getInt("abilities.ultimate-base-cooldown-seconds", 120) + "s</aqua>",
                        "<yellow>Click to toggle all abilities"
                )
        ));

        for (WeaponSlot w : WEAPONS) {
            String pPath = "abilities." + w.key() + ".passive.enabled";
            String uPath = "abilities." + w.key() + ".ultimate.enabled";
            boolean pOn = plugin.getConfig().getBoolean(pPath, true);
            boolean uOn = plugin.getConfig().getBoolean(uPath, true);

            inv.setItem(w.passiveSlot(), item(
                    pOn ? w.icon() : Material.GRAY_DYE,
                    (pOn ? "<green>" : "<red>") + w.display() + " Passive",
                    List.of(
                            "<gray>Status: " + (pOn ? "<green>ON</green>" : "<red>OFF</red>"),
                            "<dark_gray>" + pPath + "</dark_gray>",
                            "<yellow>Click to toggle"
                    )
            ));
            inv.setItem(w.ultimateSlot(), item(
                    uOn ? w.icon() : Material.GRAY_DYE,
                    (uOn ? "<gold>" : "<red>") + w.display() + " Ultimate",
                    List.of(
                            "<gray>Status: " + (uOn ? "<green>ON</green>" : "<red>OFF</red>"),
                            "<dark_gray>" + uPath + "</dark_gray>",
                            "<yellow>Click to toggle"
                    )
            ));
        }

        inv.setItem(40, item(Material.ARROW, "<yellow>Back to Admin Menu</yellow>", List.of()));
        player.openInventory(inv);
    }

    public void handleClick(Player player, AdminGuiHolder holder, int rawSlot, ClickType click) {
        Messages msg = plugin.getMessages();
        switch (holder.page()) {
            case MAIN -> handleMainClick(player, rawSlot, click, msg);
            case TEAMS -> handleTeamsClick(player, holder.subPage(), rawSlot, click, msg);
            case SETTINGS -> handleSettingsClick(player, rawSlot, click);
            case ABILITIES -> handleAbilitiesClick(player, rawSlot);
        }
    }

    private void handleMainClick(Player p, int slot, ClickType click, Messages msg) {
        switch (slot) {
            case 10 -> {
                if (modes.startMode(GameMode.WIPE)) {
                    announcements.broadcastGlobal(msg.raw("<green><bold>Started WIPE mode!</bold></green>"));
                    ping(p);
                } else {
                    msg.send(p, "no-teams");
                }
                openMain(p);
            }
            case 11 -> {
                if (modes.startMode(GameMode.POINTS)) {
                    announcements.broadcastGlobal(msg.raw("<green><bold>Started POINTS mode!</bold></green>"));
                    ping(p);
                } else {
                    msg.send(p, "no-teams");
                }
                openMain(p);
            }
            case 12 -> {
                modes.stopMode();
                p.sendMessage(msg.raw("<yellow>TeamRanks stopped. Health modifiers removed.</yellow>"));
                ping(p);
                openMain(p);
            }
            case 13 -> {
                if (!click.isShiftClick()) {
                    p.sendMessage(msg.raw("<red>Shift-click Reset Mode to confirm clearing mode, points, and timers.</red>"));
                    return;
                }
                modes.resetMode();
                p.sendMessage(msg.raw("<red>TeamRanks reset. Mode, points, and health modifiers cleared.</red>"));
                ping(p);
                openMain(p);
            }
            case 14 -> {
                int count = teams.randomizeRanks();
                if (count == 0) {
                    msg.send(p, "no-teams");
                } else {
                    announcements.broadcastGlobal(msg.get("ranks-randomized", java.util.Map.of("count", String.valueOf(count))));
                    modes.announceRanksImmediate();
                    ping(p);
                }
                openMain(p);
            }
            case 15 -> openTeams(p, 0);
            case 16 -> openSettings(p);
            case 21 -> openAbilities(p);
            case 23 -> {
                plugin.reloadPluginConfig();
                msg.send(p, "reloaded");
                ping(p);
                openMain(p);
            }
            default -> {
            }
        }
    }

    private void handleTeamsClick(Player p, int page, int slot, ClickType click, Messages msg) {
        if (slot == 49) {
            openMain(p);
            return;
        }
        if (slot == 45 && page > 0) {
            openTeams(p, page - 1);
            return;
        }
        List<Team> ordered = teams.getLadder().getOrderedTeams();
        int maxPage = Math.max(0, (ordered.size() - 1) / TEAMS_PER_PAGE);
        if (slot == 53 && page < maxPage) {
            openTeams(p, page + 1);
            return;
        }
        if (slot < 0 || slot >= TEAMS_PER_PAGE) {
            return;
        }
        int idx = page * TEAMS_PER_PAGE + slot;
        if (idx >= ordered.size()) {
            return;
        }
        Team team = ordered.get(idx);
        int rank = idx + 1;

        if (click == ClickType.MIDDLE || click == ClickType.DROP || click == ClickType.CONTROL_DROP) {
            echests.open(p, team.getId());
            return;
        }
        if (click.isShiftClick()) {
            int delta = click.isLeftClick() ? 10 : -10;
            modes.setTeamPoints(team.getId(), Math.max(0, team.getPoints() + delta));
            ping(p);
            openTeams(p, page);
            return;
        }
        if (click.isLeftClick() && rank > 1) {
            teams.setRank(team.getId(), rank - 1);
            modes.announceRanksImmediate();
            ping(p);
            openTeams(p, page);
        } else if (click.isRightClick() && rank < ordered.size()) {
            teams.setRank(team.getId(), rank + 1);
            modes.announceRanksImmediate();
            ping(p);
            openTeams(p, page);
        }
    }

    private void handleSettingsClick(Player p, int slot, ClickType click) {
        if (slot == 49) {
            openMain(p);
            return;
        }
        for (ToggleSetting t : TOGGLES) {
            if (t.slot() == slot) {
                boolean current = plugin.getConfig().getBoolean(t.path(), false);
                plugin.getConfig().set(t.path(), !current);
                saveAndReload(p);
                openSettings(p);
                return;
            }
        }
        for (IntStepperSetting s : STEPPERS) {
            if (s.slot() == slot) {
                int current = plugin.getConfig().getInt(s.path(), s.min());
                int delta = click.isShiftClick() ? s.shiftStep() : s.step();
                if (click.isRightClick()) delta = -delta;
                int next = Math.max(s.min(), Math.min(s.max(), current + delta));
                plugin.getConfig().set(s.path(), next);
                saveAndReload(p);
                openSettings(p);
                return;
            }
        }
    }

    private void handleAbilitiesClick(Player p, int slot) {
        if (slot == 40) {
            openMain(p);
            return;
        }
        if (slot == 4) {
            boolean current = plugin.getConfig().getBoolean("abilities.enabled", true);
            plugin.getConfig().set("abilities.enabled", !current);
            saveAndReload(p);
            openAbilities(p);
            return;
        }
        for (WeaponSlot w : WEAPONS) {
            if (slot == w.passiveSlot()) {
                String path = "abilities." + w.key() + ".passive.enabled";
                plugin.getConfig().set(path, !plugin.getConfig().getBoolean(path, true));
                saveAndReload(p);
                openAbilities(p);
                return;
            }
            if (slot == w.ultimateSlot()) {
                String path = "abilities." + w.key() + ".ultimate.enabled";
                plugin.getConfig().set(path, !plugin.getConfig().getBoolean(path, true));
                saveAndReload(p);
                openAbilities(p);
                return;
            }
        }
    }

    private void saveAndReload(Player p) {
        plugin.saveConfig();
        plugin.reloadPluginConfig();
        ping(p);
    }

    private String ownerName(UUID ownerId) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(ownerId);
        return op.getName() != null ? op.getName() : ownerId.toString().substring(0, 8);
    }

    private static Material colorBanner(String color) {
        if (color == null) return Material.ORANGE_BANNER;
        return switch (color.toLowerCase(Locale.ROOT)) {
            case "black" -> Material.BLACK_BANNER;
            case "dark_blue", "blue" -> Material.BLUE_BANNER;
            case "dark_green", "green" -> Material.GREEN_BANNER;
            case "dark_aqua", "aqua" -> Material.CYAN_BANNER;
            case "dark_red", "red" -> Material.RED_BANNER;
            case "dark_purple" -> Material.PURPLE_BANNER;
            case "light_purple" -> Material.MAGENTA_BANNER;
            case "gray", "dark_gray" -> Material.GRAY_BANNER;
            case "yellow" -> Material.YELLOW_BANNER;
            case "white" -> Material.WHITE_BANNER;
            default -> Material.ORANGE_BANNER;
        };
    }

    private static void fillBorder(Inventory inv, Material mat) {
        int size = inv.getSize();
        ItemStack pane = item(mat, " ", List.of());
        for (int i = 0; i < size; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == (size / 9) - 1 || col == 0 || col == 8) {
                inv.setItem(i, pane);
            }
        }
    }

    private static void fillRow(Inventory inv, int startSlot, Material mat) {
        ItemStack pane = item(mat, " ", List.of());
        for (int i = startSlot; i < startSlot + 9 && i < inv.getSize(); i++) {
            inv.setItem(i, pane);
        }
    }

    private static ItemStack item(Material mat, String name, List<String> loreLines) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(line(name));
            if (!loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String l : loreLines) {
                    lore.add(line(l));
                }
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static Component line(String miniMessage) {
        return MM.deserialize(miniMessage).decoration(TextDecoration.ITALIC, false);
    }

    private static String escape(String raw) {
        return raw == null ? "" : MM.escapeTags(raw);
    }

    private static void ping(Player player) {
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
    }
}
