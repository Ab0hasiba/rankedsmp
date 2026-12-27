package com.teamranks.service;

import com.teamranks.TeamRanksPlugin;
import com.teamranks.config.AbilitiesConfig;
import com.teamranks.config.Messages;
import com.teamranks.core.Team;
import com.teamranks.core.WeaponAbilityState.WeaponType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Clean 27-slot picker GUI for team owners (/tr weapon) to choose their team's weapon.
 */
public final class WeaponChoiceGuiService {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    public record PickerHolder(UUID teamId) implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private record Entry(int slot, WeaponType weapon, Material icon, String title, String passiveDesc, String ultDesc) {
    }

    private static final List<Entry> ENTRIES = List.of(
            new Entry(10, WeaponType.SWORD, Material.NETHERITE_SWORD, "Sword", "3-hit combo → forced crits", "15s dual-wield: +50% speed, all crits"),
            new Entry(11, WeaponType.AXE, Material.NETHERITE_AXE, "Axe", "Every 5th crit stuns 1s", "7s: crits deal x2 damage"),
            new Entry(12, WeaponType.TRIDENT, Material.TRIDENT, "Trident", "Sharp V melee + disables shields", "10s: lightning hits (+4 dmg)"),
            new Entry(13, WeaponType.SHIELD, Material.SHIELD, "Shield", "20% less dmg while disabled", "15s bubble: immune + knockback"),
            new Entry(14, WeaponType.BOW, Material.BOW, "Bow", "Every 3rd shot: 10s debuff", "3 aimed lasers (6 dmg, wall-blocked)"),
            new Entry(15, WeaponType.CROSSBOW, Material.CROSSBOW, "Crossbow", "Shield pierce + 30% glow", "15s: Power V + instant Quick Charge V"),
            new Entry(16, WeaponType.MACE, Material.MACE, "Mace", "Attack cooldown halved", "30s: no cooldown + Wind Burst II"),
            new Entry(22, WeaponType.SPEAR, Material.ARROW, "Spear", "Sword speed, +1 damage", "10s: Lunge III dash, no cooldown")
    );

    private final TeamRanksPlugin plugin;
    private final TeamService teams;
    private final WeaponAbilityService abilities;
    private final AnnouncementService announcements;

    public WeaponChoiceGuiService(
            TeamRanksPlugin plugin,
            TeamService teams,
            WeaponAbilityService abilities,
            AnnouncementService announcements
    ) {
        this.plugin = plugin;
        this.teams = teams;
        this.abilities = abilities;
        this.announcements = announcements;
    }

    public void open(Player player) {
        Messages msg = plugin.getMessages();
        Optional<Team> opt = teams.getTeamOf(player.getUniqueId());
        if (opt.isEmpty()) {
            msg.send(player, "not-in-team");
            return;
        }
        Team team = opt.get();
        if (!team.isOwner(player.getUniqueId())) {
            String cur = team.getChosenWeapon() == null ? "None chosen yet" : team.getChosenWeapon().name();
            player.sendMessage(msg.raw("<gray>Your team's weapon:</gray> <gold>" + cur + "</gold> <gray>(only the owner can change it).</gray>"));
            return;
        }

        Inventory inv = Bukkit.createInventory(
                new PickerHolder(team.getId()),
                27,
                line("<gold><bold>Choose Team Weapon</bold></gold>")
        );
        ItemStack border = makeItem(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, border);
        }

        AbilitiesConfig cfg = abilities.getConfig();
        for (Entry e : ENTRIES) {
            boolean selected = team.getChosenWeapon() == e.weapon();
            List<String> lore = new ArrayList<>();
            lore.add("<gray>Passive: <white>" + e.passiveDesc());
            lore.add("<gray>Ultimate: <yellow>" + e.ultDesc());
            lore.add("");
            if (selected) {
                lore.add("<green>✔ Currently Selected");
            } else {
                lore.add("<yellow>Click to select for your team");
            }
            if (!cfg.teamChoiceAllowDuplicates()) {
                for (Team other : teams.getLadder().getOrderedTeams()) {
                    if (!other.getId().equals(team.getId()) && other.getChosenWeapon() == e.weapon()) {
                        lore.add("<red>Taken by " + MM.escapeTags(other.getName()));
                        break;
                    }
                }
            }
            inv.setItem(e.slot(), makeItem(
                    e.icon(),
                    (selected ? "<green>✔ " : "<gold>") + e.title(),
                    lore
            ));
        }

        player.openInventory(inv);
    }

    public void handleClick(Player player, int rawSlot) {
        for (Entry e : ENTRIES) {
            if (e.slot() == rawSlot) {
                select(player, e.weapon());
                player.closeInventory();
                return;
            }
        }
    }

    public void select(Player player, WeaponType weapon) {
        Messages msg = plugin.getMessages();
        AbilitiesConfig cfg = abilities.getConfig();
        TeamService.WeaponChoiceResult res = teams.chooseWeapon(player.getUniqueId(), weapon, cfg);
        switch (res) {
            case SUCCESS -> {
                Team team = teams.getTeamOf(player.getUniqueId()).orElseThrow();
                player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.5f, 1.4f);
                announcements.sendToTeam(team, msg.raw("<green>Team weapon set to <gold><bold>" + weapon.name() + "</bold></gold>!</green>"));
            }
            case NOT_IN_TEAM -> msg.send(player, "not-in-team");
            case NOT_OWNER -> msg.send(player, "not-leader");
            case ALREADY_SELECTED -> player.sendMessage(msg.raw("<gray>Your team already selected <gold>" + weapon.name() + "</gold>.</gray>"));
            case LOCKED -> player.sendMessage(msg.raw("<red>Team weapon cannot be changed once chosen (admin only).</red>"));
            case WEAPON_TAKEN -> player.sendMessage(msg.raw("<red>Another team has already claimed <gold>" + weapon.name() + "</gold>.</red>"));
            case ON_COOLDOWN -> {
                Team team = teams.getTeamOf(player.getUniqueId()).orElse(null);
                long rem = teams.getWeaponChangeCooldownRemainingSeconds(team, cfg);
                player.sendMessage(msg.raw("<red>You must wait <yellow>" + Messages.formatDuration(rem) + "</yellow> before changing your team's weapon.</red>"));
            }
        }
    }

    private static ItemStack makeItem(Material mat, String name, List<String> loreLines) {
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

    private static Component line(String raw) {
        return MM.deserialize(raw).decoration(TextDecoration.ITALIC, false);
    }
}
