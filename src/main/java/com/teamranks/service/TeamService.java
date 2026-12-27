package com.teamranks.service;

import com.teamranks.config.AbilitiesConfig;
import com.teamranks.config.PluginConfig;
import com.teamranks.core.AllianceState;
import com.teamranks.core.CooldownTracker;
import com.teamranks.core.GameMode;
import com.teamranks.core.Ladder;
import com.teamranks.core.Team;
import com.teamranks.core.TeamRole;
import com.teamranks.core.WeaponAbilityState;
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
    private final AllianceState alliances = new AllianceState();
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

    // Optional hook fired whenever ranks, rosters, or running state change (wired to BuffService & RewardService)
    private Runnable onRosterOrRankChange = () -> {};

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

    public void setOnRosterOrRankChange(Runnable onRosterOrRankChange) {
        this.onRosterOrRankChange = onRosterOrRankChange == null ? (() -> {}) : onRosterOrRankChange;
    }

    public void notifyChanged() {
        onRosterOrRankChange.run();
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

    public AllianceState getAlliances() {
        return alliances;
    }

    public boolean areAllied(UUID teamA, UUID teamB) {
        return alliances.areAllied(teamA, teamB, System.currentTimeMillis());
    }

    public Set<UUID> getAlliesOf(UUID teamId) {
        return alliances.getAlliesOf(teamId, System.currentTimeMillis());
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
        alliances.clear();
        if (loaded.alliances() != null) {
            for (AllianceState.Pair p : loaded.alliances().snapshotActive()) {
                alliances.loadActive(p);
            }
            for (AllianceState.Transition t : loaded.alliances().snapshotPending()) {
                alliances.loadPending(t);
            }
        }
        alliances.advanceTo(now);
        cooldowns.clearAll();
        cooldownStore.loadInto(cooldowns, now);
    }

    public void saveAsync() {
        long now = System.currentTimeMillis();
        saveQueue.enqueue(teamStore.getFile(), teamStore.serializeSnapshot(activeMode, running, ladder, alliances));
        saveQueue.enqueue(cooldownStore.getFile(), cooldownStore.serializeSnapshot(cooldowns, now));
    }

    public void saveNow() {
        long now = System.currentTimeMillis();
        saveQueue.writeNow(teamStore.getFile(), teamStore.serializeSnapshot(activeMode, running, ladder, alliances));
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
        notifyChanged();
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
        notifyChanged();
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
        notifyChanged();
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
        notifyChanged();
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
            alliances.removeTeam(team.getId());
            clearInvitesForTeam(team.getId());
        } else {
            ladder.removeMember(team.getId(), playerId);
        }
        cooldowns.setCooldown(playerId, now, config.rejoinCooldownSeconds() * 1000L);
        saveAsync();
        notifyChanged();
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
        notifyChanged();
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
        alliances.removeTeam(team.getId());
        clearInvitesForTeam(team.getId());
        saveAsync();
        notifyChanged();
        return DisbandResult.SUCCESS;
    }

    public JoinResult joinOpenTeam(UUID playerId, String teamName) {
        if (ladder.getTeamOfPlayer(playerId).isPresent()) {
            return JoinResult.ALREADY_IN_TEAM;
        }
        long now = System.currentTimeMillis();
        if (cooldowns.isOnCooldown(playerId, now)) {
            return JoinResult.ON_COOLDOWN;
        }
        Optional<Team> opt = ladder.getByName(teamName);
        if (opt.isEmpty()) {
            return JoinResult.TEAM_NOT_FOUND;
        }
        Team team = opt.get();
        if (!team.isOpen()) {
            return JoinResult.NOT_OPEN;
        }
        if (team.isBanned(playerId)) {
            return JoinResult.BANNED;
        }
        if (isRosterLocked(team.getId())) {
            return JoinResult.ROSTER_LOCKED;
        }
        if (!ladder.addMember(team.getId(), playerId, config.maxTeamSize())) {
            return JoinResult.TEAM_FULL;
        }
        pendingInvites.remove(playerId);
        saveAsync();
        notifyChanged();
        return JoinResult.SUCCESS;
    }

    public SimpleResult setOpen(UUID actorId, boolean open) {
        Optional<Team> opt = ladder.getTeamOfPlayer(actorId);
        if (opt.isEmpty()) return SimpleResult.NOT_IN_TEAM;
        Team team = opt.get();
        if (!team.isOwner(actorId)) return SimpleResult.NOT_OWNER;
        team.setOpen(open);
        saveAsync();
        return SimpleResult.SUCCESS;
    }

    public SimpleResult setPvp(UUID actorId, boolean enabled) {
        Optional<Team> opt = ladder.getTeamOfPlayer(actorId);
        if (opt.isEmpty()) return SimpleResult.NOT_IN_TEAM;
        Team team = opt.get();
        if (!team.isAdminOrOwner(actorId)) return SimpleResult.NOT_AUTHORIZED;
        team.setPvpEnabled(enabled);
        saveAsync();
        return SimpleResult.SUCCESS;
    }

    public BanResult banPlayer(UUID actorId, UUID targetId) {
        Optional<Team> opt = ladder.getTeamOfPlayer(actorId);
        if (opt.isEmpty()) return BanResult.NOT_IN_TEAM;
        Team team = opt.get();
        TeamRole actorRole = team.getRole(actorId);
        if (actorRole == null || !actorRole.canManageTeam()) return BanResult.NOT_AUTHORIZED;
        if (actorId.equals(targetId)) return BanResult.CANNOT_TARGET_SELF;
        if (isRosterLocked(team.getId())) return BanResult.ROSTER_LOCKED;
        if (team.hasMember(targetId)) {
            TeamRole targetRole = team.getRole(targetId);
            if (!actorRole.canBan(targetRole)) return BanResult.ROLE_TOO_HIGH;
            ladder.removeMember(team.getId(), targetId);
            cooldowns.setCooldown(targetId, System.currentTimeMillis(), config.rejoinCooldownSeconds() * 1000L);
        }
        team.ban(targetId);
        saveAsync();
        notifyChanged();
        return BanResult.SUCCESS;
    }

    public SimpleResult unbanPlayer(UUID actorId, UUID targetId) {
        Optional<Team> opt = ladder.getTeamOfPlayer(actorId);
        if (opt.isEmpty()) return SimpleResult.NOT_IN_TEAM;
        Team team = opt.get();
        if (!team.isAdminOrOwner(actorId)) return SimpleResult.NOT_AUTHORIZED;
        if (!team.unban(targetId)) return SimpleResult.TARGET_NOT_FOUND;
        saveAsync();
        return SimpleResult.SUCCESS;
    }

    public RoleChangeResult promoteMember(UUID ownerId, UUID targetId) {
        Optional<Team> opt = ladder.getTeamOfPlayer(ownerId);
        if (opt.isEmpty()) return RoleChangeResult.NOT_IN_TEAM;
        Team team = opt.get();
        if (!team.isOwner(ownerId)) return RoleChangeResult.NOT_OWNER;
        if (!team.hasMember(targetId)) return RoleChangeResult.NOT_IN_YOUR_TEAM;
        TeamRole current = team.getRole(targetId);
        if (!TeamRole.OWNER.canPromoteTo(current, TeamRole.ADMIN)) return RoleChangeResult.INVALID_TRANSITION;
        team.setRole(targetId, TeamRole.ADMIN);
        saveAsync();
        return RoleChangeResult.SUCCESS;
    }

    public RoleChangeResult demoteMember(UUID ownerId, UUID targetId) {
        Optional<Team> opt = ladder.getTeamOfPlayer(ownerId);
        if (opt.isEmpty()) return RoleChangeResult.NOT_IN_TEAM;
        Team team = opt.get();
        if (!team.isOwner(ownerId)) return RoleChangeResult.NOT_OWNER;
        if (!team.hasMember(targetId)) return RoleChangeResult.NOT_IN_YOUR_TEAM;
        TeamRole current = team.getRole(targetId);
        if (!TeamRole.OWNER.canDemoteFrom(current)) return RoleChangeResult.INVALID_TRANSITION;
        team.setRole(targetId, TeamRole.MEMBER);
        saveAsync();
        return RoleChangeResult.SUCCESS;
    }

    public RoleChangeResult transferOwnership(UUID ownerId, UUID targetId) {
        Optional<Team> opt = ladder.getTeamOfPlayer(ownerId);
        if (opt.isEmpty()) return RoleChangeResult.NOT_IN_TEAM;
        Team team = opt.get();
        if (!team.isOwner(ownerId)) return RoleChangeResult.NOT_OWNER;
        if (!team.hasMember(targetId)) return RoleChangeResult.NOT_IN_YOUR_TEAM;
        if (ownerId.equals(targetId)) return RoleChangeResult.INVALID_TRANSITION;
        team.setOwnerId(targetId);
        saveAsync();
        return RoleChangeResult.SUCCESS;
    }

    public SimpleResult renameTeam(UUID ownerId, String newName) {
        Optional<Team> opt = ladder.getTeamOfPlayer(ownerId);
        if (opt.isEmpty()) return SimpleResult.NOT_IN_TEAM;
        Team team = opt.get();
        if (!team.isOwner(ownerId)) return SimpleResult.NOT_OWNER;
        if (!isValidTeamName(newName)) return SimpleResult.INVALID_VALUE;
        Optional<Team> existing = ladder.getByName(newName);
        if (existing.isPresent() && !existing.get().getId().equals(team.getId())) {
            return SimpleResult.ALREADY_EXISTS;
        }
        team.setName(newName);
        saveAsync();
        notifyChanged();
        return SimpleResult.SUCCESS;
    }

    public SimpleResult setDescription(UUID ownerId, String desc) {
        Optional<Team> opt = ladder.getTeamOfPlayer(ownerId);
        if (opt.isEmpty()) return SimpleResult.NOT_IN_TEAM;
        Team team = opt.get();
        if (!team.isOwner(ownerId)) return SimpleResult.NOT_OWNER;
        if (desc.length() > config.maxDescriptionLength()) return SimpleResult.INVALID_VALUE;
        team.setDescription(desc);
        saveAsync();
        return SimpleResult.SUCCESS;
    }

    public SimpleResult setTag(UUID ownerId, String tag) {
        Optional<Team> opt = ladder.getTeamOfPlayer(ownerId);
        if (opt.isEmpty()) return SimpleResult.NOT_IN_TEAM;
        Team team = opt.get();
        if (!team.isOwner(ownerId)) return SimpleResult.NOT_OWNER;
        if (tag.length() > config.maxTagLength()) return SimpleResult.INVALID_VALUE;
        team.setTag(tag);
        saveAsync();
        notifyChanged();
        return SimpleResult.SUCCESS;
    }

    public SimpleResult setColor(UUID ownerId, String color) {
        Optional<Team> opt = ladder.getTeamOfPlayer(ownerId);
        if (opt.isEmpty()) return SimpleResult.NOT_IN_TEAM;
        Team team = opt.get();
        if (!team.isOwner(ownerId)) return SimpleResult.NOT_OWNER;
        team.setColor(color);
        saveAsync();
        notifyChanged();
        return SimpleResult.SUCCESS;
    }

    public SimpleResult setMemberTitle(UUID ownerId, UUID targetId, String title) {
        Optional<Team> opt = ladder.getTeamOfPlayer(ownerId);
        if (opt.isEmpty()) return SimpleResult.NOT_IN_TEAM;
        Team team = opt.get();
        if (!team.isOwner(ownerId)) return SimpleResult.NOT_OWNER;
        if (!team.hasMember(targetId)) return SimpleResult.TARGET_NOT_FOUND;
        if (title.length() > 24) return SimpleResult.INVALID_VALUE;
        team.setTitle(targetId, title);
        saveAsync();
        return SimpleResult.SUCCESS;
    }

    public AllianceResult requestAlly(UUID ownerId, String otherTeamName) {
        Optional<Team> opt = ladder.getTeamOfPlayer(ownerId);
        if (opt.isEmpty()) return AllianceResult.NOT_IN_TEAM;
        Team self = opt.get();
        if (!self.isOwner(ownerId)) return AllianceResult.NOT_OWNER;
        Optional<Team> otherOpt = ladder.getByName(otherTeamName);
        if (otherOpt.isEmpty()) return AllianceResult.TEAM_NOT_FOUND;
        Team other = otherOpt.get();
        if (self.getId().equals(other.getId())) return AllianceResult.SELF_TEAM;
        long now = System.currentTimeMillis();
        long delayMs = config.allianceChangeDelaySeconds() * 1000L;
        AllianceState.ScheduleResult res = alliances.scheduleAlly(self.getId(), other.getId(), now, delayMs, config.maxAllies());
        if (res == AllianceState.ScheduleResult.LIMIT_REACHED) {
            return AllianceResult.LIMIT_REACHED;
        }
        if (res != AllianceState.ScheduleResult.SCHEDULED) {
            return AllianceResult.ALREADY_IN_STATE;
        }
        saveAsync();
        return AllianceResult.SUCCESS;
    }

    public AllianceResult requestNeutral(UUID ownerId, String otherTeamName) {
        Optional<Team> opt = ladder.getTeamOfPlayer(ownerId);
        if (opt.isEmpty()) return AllianceResult.NOT_IN_TEAM;
        Team self = opt.get();
        if (!self.isOwner(ownerId)) return AllianceResult.NOT_OWNER;
        Optional<Team> otherOpt = ladder.getByName(otherTeamName);
        if (otherOpt.isEmpty()) return AllianceResult.TEAM_NOT_FOUND;
        Team other = otherOpt.get();
        if (self.getId().equals(other.getId())) return AllianceResult.SELF_TEAM;
        long now = System.currentTimeMillis();
        long delayMs = config.allianceChangeDelaySeconds() * 1000L;
        if (!alliances.scheduleNeutral(self.getId(), other.getId(), now, delayMs)) {
            return AllianceResult.ALREADY_IN_STATE;
        }
        saveAsync();
        return AllianceResult.SUCCESS;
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
    public enum JoinResult { SUCCESS, ALREADY_IN_TEAM, ON_COOLDOWN, TEAM_NOT_FOUND, NOT_OPEN, BANNED, ROSTER_LOCKED, TEAM_FULL }
    public enum BanResult { SUCCESS, NOT_IN_TEAM, NOT_AUTHORIZED, CANNOT_TARGET_SELF, ROSTER_LOCKED, ROLE_TOO_HIGH }
    public enum RoleChangeResult { SUCCESS, NOT_IN_TEAM, NOT_OWNER, NOT_IN_YOUR_TEAM, INVALID_TRANSITION }
    public enum SimpleResult { SUCCESS, NOT_IN_TEAM, NOT_OWNER, NOT_AUTHORIZED, INVALID_VALUE, ALREADY_EXISTS, TARGET_NOT_FOUND }
    public WeaponChoiceResult chooseWeapon(UUID ownerId, WeaponAbilityState.WeaponType weapon, AbilitiesConfig abilCfg) {
        Optional<Team> opt = ladder.getTeamOfPlayer(ownerId);
        if (opt.isEmpty()) return WeaponChoiceResult.NOT_IN_TEAM;
        Team team = opt.get();
        if (!team.isOwner(ownerId)) return WeaponChoiceResult.NOT_OWNER;
        if (weapon == team.getChosenWeapon()) return WeaponChoiceResult.ALREADY_SELECTED;

        long now = System.currentTimeMillis();
        if (!WeaponAbilityState.canChangeTeamWeapon(
                team.getChosenWeapon(),
                team.getWeaponChangedAtMillis(),
                now,
                abilCfg.teamChoiceChangeCooldownSeconds()
        )) {
            return abilCfg.teamChoiceChangeCooldownSeconds() < 0
                    ? WeaponChoiceResult.LOCKED
                    : WeaponChoiceResult.ON_COOLDOWN;
        }
        if (!abilCfg.teamChoiceAllowDuplicates()) {
            for (Team other : ladder.getOrderedTeams()) {
                if (!other.getId().equals(team.getId()) && other.getChosenWeapon() == weapon) {
                    return WeaponChoiceResult.WEAPON_TAKEN;
                }
            }
        }
        team.setChosenWeapon(weapon);
        team.setWeaponChangedAtMillis(now);
        saveAsync();
        notifyChanged();
        return WeaponChoiceResult.SUCCESS;
    }

    public boolean adminSetWeapon(UUID teamId, WeaponAbilityState.WeaponType weapon) {
        Optional<Team> opt = ladder.getById(teamId);
        if (opt.isEmpty()) return false;
        Team team = opt.get();
        team.setChosenWeapon(weapon);
        team.setWeaponChangedAtMillis(weapon == null ? 0L : System.currentTimeMillis());
        saveAsync();
        notifyChanged();
        return true;
    }

    public long getWeaponChangeCooldownRemainingSeconds(Team team, AbilitiesConfig abilCfg) {
        if (team == null || team.getChosenWeapon() == null || abilCfg.teamChoiceChangeCooldownSeconds() <= 0) {
            return 0L;
        }
        long remMs = (team.getWeaponChangedAtMillis() + abilCfg.teamChoiceChangeCooldownSeconds() * 1000L) - System.currentTimeMillis();
        return remMs <= 0L ? 0L : (remMs + 999L) / 1000L;
    }

    public enum AllianceResult { SUCCESS, NOT_IN_TEAM, NOT_OWNER, TEAM_NOT_FOUND, SELF_TEAM, ALREADY_IN_STATE, LIMIT_REACHED }
    public enum WeaponChoiceResult { SUCCESS, NOT_IN_TEAM, NOT_OWNER, ALREADY_SELECTED, ON_COOLDOWN, LOCKED, WEAPON_TAKEN }
}
