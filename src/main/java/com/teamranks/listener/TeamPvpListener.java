package com.teamranks.listener;

import com.teamranks.core.Team;
import com.teamranks.service.TeamService;
import org.bukkit.entity.AnimalTamer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.Optional;
import java.util.UUID;

/**
 * Blocks friendly fire between teammates when their team's PvP toggle is disabled.
 */
public final class TeamPvpListener implements Listener {

    private final TeamService teams;

    public TeamPvpListener(TeamService teams) {
        this.teams = teams;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        UUID attackerId = resolvePlayerAttacker(event.getDamager());
        if (attackerId == null || attackerId.equals(victim.getUniqueId())) {
            return;
        }
        Optional<Team> victimTeam = teams.getTeamOf(victim.getUniqueId());
        if (victimTeam.isEmpty()) {
            return;
        }
        Team team = victimTeam.get();
        if (team.hasMember(attackerId) && !team.isPvpEnabled()) {
            event.setCancelled(true);
        }
    }

    public static UUID resolvePlayerAttacker(Entity damager) {
        if (damager instanceof Player p) {
            return p.getUniqueId();
        }
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player shooter) {
            return shooter.getUniqueId();
        }
        if (damager instanceof Tameable tame && tame.isTamed()) {
            AnimalTamer owner = tame.getOwner();
            if (owner != null) {
                return owner.getUniqueId();
            }
        }
        return null;
    }
}
