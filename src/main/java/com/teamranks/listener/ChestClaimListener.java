package com.teamranks.listener;

import com.teamranks.config.Messages;
import com.teamranks.core.Team;
import com.teamranks.service.ChestClaimService;
import com.teamranks.service.TeamService;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.InventoryHolder;

import java.util.Optional;
import java.util.UUID;

/**
 * Protects claimed chests from non-team opening, breaking, hopper draining, and explosions.
 */
public final class ChestClaimListener implements Listener {

    private final ChestClaimService claims;
    private final TeamService teams;
    private final Messages messages;

    public ChestClaimListener(ChestClaimService claims, TeamService teams, Messages messages) {
        this.claims = claims;
        this.teams = teams;
        this.messages = messages;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || !(block.getState() instanceof Chest)) {
            return;
        }
        Optional<UUID> ownerTeam = claims.getOwnerTeam(block);
        if (ownerTeam.isEmpty()) {
            return;
        }
        Player player = event.getPlayer();
        if (player.hasPermission("teamranks.admin.chest")) {
            return;
        }
        Optional<Team> playerTeam = teams.getTeamOf(player.getUniqueId());
        if (playerTeam.isEmpty() || !playerTeam.get().getId().equals(ownerTeam.get())) {
            event.setCancelled(true);
            player.sendMessage(messages.raw("<red>This chest is claimed by another team.</red>"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (!(block.getState() instanceof Chest)) {
            return;
        }
        Optional<UUID> ownerTeam = claims.getOwnerTeam(block);
        if (ownerTeam.isEmpty()) {
            return;
        }
        Player player = event.getPlayer();
        if (player.hasPermission("teamranks.admin.chest")) {
            claims.unclaim(block, ownerTeam.get());
            return;
        }
        Optional<Team> playerTeam = teams.getTeamOf(player.getUniqueId());
        if (playerTeam.isEmpty() || !playerTeam.get().getId().equals(ownerTeam.get())) {
            event.setCancelled(true);
            player.sendMessage(messages.raw("<red>This chest is claimed by another team.</red>"));
            return;
        }
        claims.unclaim(block, ownerTeam.get());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHopperMove(InventoryMoveItemEvent event) {
        UUID sourceOwner = ownerOfHolder(event.getSource().getHolder());
        if (sourceOwner == null) {
            return;
        }
        UUID destOwner = ownerOfHolder(event.getDestination().getHolder());
        // Block any hopper/dropper/minecart draining a claimed chest unless destination belongs to the exact same team
        if (!sourceOwner.equals(destOwner)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::isProtectedClaim);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::isProtectedClaim);
    }

    private boolean isProtectedClaim(Block block) {
        return block.getState() instanceof Chest && claims.getOwnerTeam(block).isPresent();
    }

    private UUID ownerOfHolder(InventoryHolder holder) {
        if (holder instanceof Chest chest) {
            return claims.getOwnerTeam(chest.getBlock()).orElse(null);
        }
        if (holder instanceof DoubleChest dc) {
            if (dc.getLeftSide() instanceof Chest left) {
                Optional<UUID> o = claims.getOwnerTeam(left.getBlock());
                if (o.isPresent()) return o.get();
            }
            if (dc.getRightSide() instanceof Chest right) {
                Optional<UUID> o = claims.getOwnerTeam(right.getBlock());
                if (o.isPresent()) return o.get();
            }
        }
        return null;
    }
}
