package com.teamranks.service;

import com.teamranks.config.PluginConfig;
import com.teamranks.core.CooldownTracker;
import com.teamranks.core.GameMode;
import com.teamranks.core.Ladder;
import com.teamranks.core.Team;
import com.teamranks.core.TeamRole;
import com.teamranks.storage.CooldownDataStore;
import com.teamranks.storage.TeamDataStore;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Manages teams, roles, invites, roster changes, rejoin cooldowns, ranking operations,
 * and persistence triggers.
 */
public final class TeamService {

    private static final Pattern NAME_PATTERN = Pattern.compile("^[A-Za-z0-9_]+$");

    private final Ladder ladder;
    private final CooldownTracker cooldowns;
    private final TeamDataStore teamStore;
    private final CooldownDataStore cooldownStore;
    private final AsyncSaveQueue saveQueue;
    private final Random random = new Random();
    private volatile PluginConfig config;

    private GameMode activeMode;
    private boolean running;

    // Pending invites: inviteeUuid -> (teamId -> expiryMillis)
    private final Map<UUID, Map<UUID, Long>> pendingInvites = new HashMap<>();

    // Optional roster lock predicate (wired by Wipe mode in Phase 8)
    private Predicate<UUID> rosterLockCheck = teamId -> false;

    public TeamService(
            Ladder ladder,
            CooldownTracker cooldowns,
            TeamDataStore teamStore,
            CooldownDataStore cooldownStore,
            AsyncSaveQueue saveQueue,
            PluginConfig config
    ) {
        this.ladder = ladder;
        this.cooldowns = cooldowns;
        this.teamStore = teamStore;
        this.cooldownStore = cooldownStore;
        this.saveQueue = saveQueue;
        this.config = config;
    }

    public void setConfig(PluginConfig config) {
        this.config = config;
    }

    public void setRosterLockCheck(Predicate<UUID> rosterLockCheck) {
        this.rosterLockCheck = rosterLockCheck == null ? (id -> false) : rosterLockCheck;
    }

    public boolean isRosterLocked(UUID teamId) {
        return rosterLockCheck.test(teamId);
    }

    public Ladder getLadder() {
        return ladder;
    }

    public CooldownTracker getCooldowns() {
        return cooldowns;
    }

    public GameMode getActiveMode() {
        return activeMode;
    }

    public void setActiveMode(GameMode activeMode) {
        this.activeMode = activeMode;
    }

    public boolean isRunning() {
        return running;
    }

    public void setRunning(boolean running) {
        this.running = running;
    }

    public void loadAll() {
        long now = System.currentTimeMillis();
        TeamDataStore.LoadedState loaded = teamStore.load();
        ladder.clear();
        for (Team team : loaded.teams()) {
            ladder.addTeam(team);
        }
        this.activeMode = loaded.mode();
        this.running = loaded.running();
        cooldowns.clearAll();
        cooldownStore.loadInto(cooldowns, now);
    }

    public void saveAsync() {
        long now = System.currentTimeMillis();
        saveQueue.enqueue(teamStore.getFile(), teamStore.serializeSnapshot(activeMode, running, ladder));
        saveQueue.enqueue(cooldownStore.getFile(), cooldownStore.serializeSnapshot(cooldowns, now));
    }

    public void saveNow() {
        long now = System.currentTimeMillis();
        saveQueue.writeNow(teamStore.getFile(), teamStore.serializeSnapshot(activeMode, running, ladder));
        saveQueue.writeNow(cooldownStore.getFile(), cooldownStore.serializeSnapshot(cooldowns, now));
    }

    public boolean isValidTeamName(String name) {
        if (name == null) return false;
        int len = name.length();
        return len >= config.minNameLength()
                && len <= config.maxNameLength()
                && NAME_PATTERN.matcher(name).matches();
    }

    public Optional<Team> getTeamOf(UUID playerId) {
        return ladder.getTeamOfPlayer(playerId);
    }

    public Optional<Team> getTeamByName(String name) {
        return ladder.getByName(name);
    }

    public int getRank(UUID teamId) {
        return ladder.getRank(teamId);
    }

    /**
     * Admin operation: manually sets a team's 1-based rank on the ladder.
     */
    public boolean setRank(UUID teamId, int targetRank) {
        if (ladder.getById(teamId).isEmpty()) {
            return false;
        }
        if (targetRank < 1 || targetRank > ladder.size()) {
            return false;
        }
        ladder.moveToRank(teamId, targetRank);
        saveAsync();
        return true;
    }

    /**
     * Admin operation: randomly assigns every existing team a rank on the ladder.
     */
    public int randomizeRanks() {
        if (ladder.size() == 0) {
            return 0;
        }
        ladder.shuffle(random, null);
        saveAsync();
        return ladder.size();
    }

    public CreateResult createTeam(UUID ownerId, String name) {
        if (ladder.getTeamOfPlayer(ownerId).isPresent()) {
            return CreateResult.ALREADY_IN_TEAM;
        }
        long now = System.currentTimeMillis();
        if (cooldowns.isOnCooldown(ownerId, now)) {
            return CreateResult.ON_COOLDOWN;
        }
        if (!isValidTeamName(name)) {
            return CreateResult.INVALID_NAME;
        }
        if (ladder.getByName(name).isPresent()) {
            return CreateResult.NAME_TAKEN;
        }
        int startPoints = (activeMode == GameMode.POINTS && running) ? config.startPoints() : 0;
        Team team = Team.create(name, ownerId, startPoints);
        ladder.addTeam(team);
        saveAsync();
        return CreateResult.SUCCESS;
    }

    public InviteResult invitePlayer(UUID inviterId, UUID targetId) {
        Optional<Team> opt = ladder.getTeamOfPlayer(inviterId);
        if (opt.isEmpty()) {
            return InviteResult.NOT_IN_TEAM;
        }
        Team team = opt.get();
        if (!team.isAdminOrOwner(inviterId)) {
            return InviteResult.NOT_AUTHORIZED;
        }
        if (isRosterLocked(team.getId())) {
            return InviteResult.ROSTER_LOCKED;
        }
        if (team.isBanned(targetId)) {
            return InviteResult.TARGET_BANNED;
        }
        if (ladder.getTeamOfPlayer(targetId).isPresent()) {
            return InviteResult.TARGET_ALREADY_IN_TEAM;
        }
        if (team.getRosterSize() >= config.maxTeamSize()) {
            return InviteResult.TEAM_FULL;
        }
        long expiry = System.currentTimeMillis() + config.inviteExpireSeconds() * 1000L;
        pendingInvites.computeIfAbsent(targetId, k -> new HashMap<>()).put(team.getId(), expiry);
        return InviteResult.SUCCESS;
    }

    public AcceptResult acceptInvite(UUID playerId, String teamName) {
        if (ladder.getTeamOfPlayer(playerId).isPresent()) {
            return AcceptResult.ALREADY_IN_TEAM;
        }
        long now = System.currentTimeMillis();
        if (cooldowns.isOnCooldown(playerId, now)) {
            return AcceptResult.ON_COOLDOWN;
        }
        Optional<Team> opt = ladder.getByName(teamName);
        if (opt.isEmpty()) {
            return AcceptResult.TEAM_NOT_FOUND;
        }
        Team team = opt.get();
        if (team.isBanned(playerId)) {
            return AcceptResult.BANNED;
        }
        Map<UUID, Long> invites = pendingInvites.get(playerId);
        Long expiry = invites == null ? null : invites.get(team.getId());
        if (expiry == null || expiry <= now) {
            if (invites != null) invites.remove(team.getId());
            return AcceptResult.NO_INVITE;
        }
        if (isRosterLocked(team.getId())) {
            return AcceptResult.ROSTER_LOCKED;
        }
        if (!ladder.addMember(team.getId(), playerId, config.maxTeamSize())) {
            return AcceptResult.TEAM_FULL;
        }
        pendingInvites.remove(playerId);
        saveAsync();
        return AcceptResult.SUCCESS;
    }

    public LeaveResult leaveTeam(UUID playerId) {
        Optional<Team> opt = ladder.getTeamOfPlayer(playerId);
        if (opt.isEmpty()) {
            return LeaveResult.NOT_IN_TEAM;
        }
        Team team = opt.get();
        if (isRosterLocked(team.getId())) {
            return LeaveResult.ROSTER_LOCKED;
        }
        long now = System.currentTimeMillis();
        if (team.getRosterSize() == 1) {
            ladder.removeTeam(team.getId());
            clearInvitesForTeam(team.getId());
        } else {
            ladder.removeMember(team.getId(), playerId);
        }
        cooldowns.setCooldown(playerId, now, config.rejoinCooldownSeconds() * 1000L);
        saveAsync();
        return LeaveResult.SUCCESS;
    }

    public KickResult kickMember(UUID actorId, UUID targetId) {
        Optional<Team> opt = ladder.getTeamOfPlayer(actorId);
        if (opt.isEmpty()) {
            return KickResult.NOT_IN_TEAM;
        }
        Team team = opt.get();
        TeamRole actorRole = team.getRole(actorId);
        if (actorRole == null || !actorRole.canManageTeam()) {
            return KickResult.NOT_AUTHORIZED;
        }
        if (actorId.equals(targetId)) {
            return KickResult.CANNOT_KICK_SELF;
        }
        if (isRosterLocked(team.getId())) {
            return KickResult.ROSTER_LOCKED;
        }
        if (!team.hasMember(targetId)) {
            return KickResult.NOT_IN_YOUR_TEAM;
        }
        TeamRole targetRole = team.getRole(targetId);
        if (!actorRole.canKick(targetRole)) {
            return KickResult.ROLE_TOO_HIGH;
        }
        ladder.removeMember(team.getId(), targetId);
        cooldowns.setCooldown(targetId, System.currentTimeMillis(), config.rejoinCooldownSeconds() * 1000L);
        saveAsync();
        return KickResult.SUCCESS;
    }

    public DisbandResult disbandTeam(UUID ownerId) {
        Optional<Team> opt = ladder.getTeamOfPlayer(ownerId);
        if (opt.isEmpty()) {
            return DisbandResult.NOT_IN_TEAM;
        }
        Team team = opt.get();
        if (!team.isOwner(ownerId)) {
            return DisbandResult.NOT_OWNER;
        }
        if (isRosterLocked(team.getId())) {
            return DisbandResult.ROSTER_LOCKED;
        }
        ladder.removeTeam(team.getId());
        clearInvitesForTeam(team.getId());
        saveAsync();
        return DisbandResult.SUCCESS;
    }

    public Set<String> getPendingInviteTeamNames(UUID playerId) {
        long now = System.currentTimeMillis();
        Map<UUID, Long> invites = pendingInvites.get(playerId);
        if (invites == null || invites.isEmpty()) {
            return Set.of();
        }
        Set<String> names = new HashSet<>();
        invites.entrySet().removeIf(e -> e.getValue() <= now);
        for (UUID teamId : invites.keySet()) {
            ladder.getById(teamId).ifPresent(t -> names.add(t.getName()));
        }
        return names;
    }

    private void clearInvitesForTeam(UUID teamId) {
        for (Map<UUID, Long> map : pendingInvites.values()) {
            map.remove(teamId);
        }
    }

    public enum CreateResult { SUCCESS, ALREADY_IN_TEAM, ON_COOLDOWN, INVALID_NAME, NAME_TAKEN }
    public enum InviteResult { SUCCESS, NOT_IN_TEAM, NOT_AUTHORIZED, ROSTER_LOCKED, TARGET_BANNED, TARGET_ALREADY_IN_TEAM, TEAM_FULL }
    public enum AcceptResult { SUCCESS, ALREADY_IN_TEAM, ON_COOLDOWN, TEAM_NOT_FOUND, BANNED, NO_INVITE, ROSTER_LOCKED, TEAM_FULL }
    public enum LeaveResult { SUCCESS, NOT_IN_TEAM, ROSTER_LOCKED }
    public enum KickResult { SUCCESS, NOT_IN_TEAM, NOT_AUTHORIZED, CANNOT_KICK_SELF, ROSTER_LOCKED, NOT_IN_YOUR_TEAM, ROLE_TOO_HIGH }
    public enum DisbandResult { SUCCESS, NOT_IN_TEAM, NOT_OWNER, ROSTER_LOCKED }
}
