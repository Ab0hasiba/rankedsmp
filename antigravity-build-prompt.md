# Task: build the whole plugin

You are building a Paper plugin from scratch. The full specification is at the end of this prompt. Build all of it, phases 1 to 10.

## Rules
1. The specification is the source of truth. Do not change its numbers or rules. If something is unclear, contradictory or impossible, ask me.
2. Use only the public Paper/Bukkit API: no NMS, CraftBukkit imports or reflection into the server.
3. Keep the `core` package free of Bukkit imports and cover it with unit tests.
4. Check API details and build coordinates in the official Paper docs, not from memory.
5. Do not copy code or assets from the original Ranked SMP or Better Teams plugins.
6. Section 8 is out of scope. Treat the defaults in section 9 as decided.

## How to work
- Start by showing a plan, the file layout and any questions. Wait for my approval.
- Then build one phase at a time, in the order in section 6.
- After each phase: run the build and all tests, show the real output, commit, and give me short in-game test steps. Wait for my OK before the next phase.
- Never report something as working if you have not run it. Say what only I can test.
- Do not delete or weaken a test to make it pass.

## Final delivery
- One jar that targets 1.21.11 and 26.1 to 26.4.
- `config.yml` and `rewards.yml` with a comment on every setting.
- `README.md` covering installation, commands, permissions, both modes and buff formulas.
- A test checklist for each Minecraft version, marked with what has and has not been tested.

---

# Specification


A team-based plugin inspired by Ranked SMP, written from scratch. The original is All Rights Reserved, so use none of its code or assets and pick a different name ("TeamRanks" below is a placeholder).

## 1. Versions and build

| Item | Choice |
|---|---|
| Server | Paper (Purpur should work; Spigot is not targeted) |
| Minecraft | 1.21.11, 26.1, 26.2, 26.3, 26.4 (including patch releases) |
| Jar | One jar for all versions |
| Compile against | `paper-api:1.21.11-R0.1-SNAPSHOT` |
| Bytecode | Java 21 (1.21.11 servers run 21; 26.x servers need Java 25, which runs 21 bytecode) |
| `plugin.yml` | `api-version: '1.21.11'` |
| Build | Gradle (Kotlin DSL), JUnit 5 |

Rules that keep one jar working:
- Use only the Paper/Bukkit API: no NMS, CraftBukkit imports or reflection into server internals.
- Avoid APIs deprecated for removal.
- In CI, also compile the source against each 26.x API (needs a Java 25 toolchain).
- Check the Paper build status of 26.3 and 26.4 before release. Some builds are marked alpha, so list those as experimental.

## 2. Modes

The admin picks one mode at start. It is saved and stays fixed until reset.

### 2.1 Wipe mode
1. An attempt opens when a lower team kills a member of a higher team.
2. It can open only if at least half the defending roster is online.
3. The members online at that moment must each die to the attacking team within 10 minutes. One death each is enough.
4. Success swaps the two teams' ranks. On timeout, progress resets.
5. Combat logging counts as a death. During an open attempt, any logout by a required defender also counts.
6. Both teams are told when an attempt opens, and their rosters lock until it ends.

### 2.2 Points mode
- Teams start at 100 points in random order. Ties keep the earlier order.
- `gap` is the number of places between the two teams.

| Death | Base amount |
|---|---|
| Lower team kills higher team | `10 + 2 × gap` |
| Higher team kills lower team | `max(5, 10 − 2 × gap)` |
| Environment, mobs, teammate, unranked player | 5 lost, nobody gains |

- Repeat kills of the same player within 30 minutes of the first: the killer's gain is 100%, then 50%, then 0% (round down).
- Enemy kill: `gain = min(victimPoints, floor(base × repeatFactor))`.
- Victim loss: `min(victimPoints, max(5, gain))`.
- Points never drop below 0.

### 2.3 Combat tag (both modes)
An enemy hit (melee, projectile or owned pet) tags the player for 15 seconds. Any death while tagged is credited to the last enemy who hit them. Logging out while tagged kills the player.

Player-caused hazards count as hits:
- Record who placed lava or fire, lit TNT, or set off an end crystal, respawn anchor or bed.
- Damage from an enemy's hazard tags the victim for 15 seconds, like a melee hit.
- Flowing lava and spreading fire keep the original owner.
- Your own or a teammate's hazard is not an enemy hit and does not clear an existing tag.
- A placed lava or fire source stays credited for 5 minutes.
- Hazards nobody caused count as environment damage, unless the victim is already tagged.

## 3. Buffs

```
strength   = max(0, 1 − (rank − 1) / 20)          # rank 1 = 1.00, rank 20 = 0.05
sizeFactor = 1 / (1 + 0.25 × (rosterSize − 1))
```

| Buff | Value |
|---|---|
| Max health (hearts) | `10 + 10 × strength × sizeFactor`, to the nearest half heart |
| Potion duration | `1 + 1.0 × strength × sizeFactor` |
| XP multiplier | `1 + 2.0 × strength × sizeFactor` |
| Extra slots | `baseSlots[rank] × sizeFactor`, to the nearest row of 9 |

`baseSlots` for ranks 1–10 is a config list, default `54,54,54,45,45,36,27,27,18,18`. Ranks above 10 get none.

`rosterSize` counts all members, online or not. Unranked players get no buffs.

Implementation notes:
- **Health:** one attribute modifier on `MAX_HEALTH` with the plugin's own key. Remove and re-add it on join, respawn and any rank or roster change.
- **Potions:** handle `EntityPotionEffectEvent` for beneficial effects from potions only. Guard against the handler triggering itself, and skip infinite effects.
- **XP:** handle `PlayerExpChangeEvent`, positive amounts only, carrying fractions over.
- **Extra storage:** per player, opened with `/tr storage`. If it shrinks, items in removed slots can be taken out but not put back. Never delete items.

### 3.1 Hold rewards
- When a team gets a new rank (up or down, including its first), a 24-hour timer starts.
- Another rank change cancels it and starts a new one. A team must hold a rank for the full 24 hours.
- At zero, the team gets the reward for its current rank, once. The next timer starts at the next rank change.
- The timer uses real time, is saved, and keeps running while the server is off. `/tr stop` pauses it and `/tr reset` clears it.
- Recipients are members who were on the team when the timer started and are still on it at zero. Offline members get theirs on next join.
- Item amounts are multiplied by `sizeFactor`, rounded down, minimum 1. Commands run unchanged, once per recipient.
- If an inventory is full, the rest is held for `/tr claim`. Each reward is delivered only once, even after a crash or restart.
- Teams see the time left in `/tr info`.

Rewards come from `rewards.yml`, keyed by rank. A rank with no entry gives nothing. These values are examples:

```yaml
ranks:
  1:
    items:
      - { material: DIAMOND, amount: 16 }
    commands:
      - "xp add {player} 30 levels"
  2:
    items:
      - { material: DIAMOND, amount: 8 }
```

## 4. Teams and commands

Maximum roster is 5 by default (configurable; print a console warning if set above 8). Each team can have only 1 ally by default (configurable). Leaving or being kicked starts a 24-hour wait before joining another team.

| Command | Who |
|---|---|
| `/tr create <name>`, `invite`, `accept`, `leave` | players |
| `/tr kick <player>` | admin and owner |
| `/tr disband` | owner |
| `/tr top`, `info [team]`, `storage`, `claim` | players |
| `/tr start <wipe\|points>`, `stop`, `reset` | `teamranks.admin` |
| `/tr setrank`, `setpoints`, `reload` | `teamranks.admin` |

Teams created after the start enter at the bottom. A disbanded team's place closes up.

### 4.1 Team features (modelled on Better Teams, written from scratch)

`/team` is an alias for `/tr` and replaces the vanilla `/team` command for players. Roles are owner, admin and member. A role can only kick, ban or change roles below its own.

| Area | Commands | Who |
|---|---|---|
| Membership | `join`, `open` (invite-only or open), `ban`, `unban` | join: anyone; open: owner; ban: admin and owner |
| Roles | `promote`, `demote`, `setowner` | owner |
| Identity | `name`, `description`, `tag`, `color`, `title` | owner |
| Information | `list`, `info [team/player]`, `top`, `rank [team]`, `help` | anyone |
| Chat | `chat`, `allychat` | members |
| Alliances | `ally`, `neutral` | owner |
| Friendly fire | `pvp` | admin and owner |
| Home and warps | `home`, `warp`, `warps` | members |
| Managing them | `sethome`, `delhome`, `setwarp`, `delwarp` (optional passwords) | admin and owner |
| Team ender chest | `echest` | members |
| Chest claims | `chest claim`, `chest remove` | admin and owner |
| Remove all claims | `chest removeall` | owner |
| Money (needs Vault) | `bal`, `baltop`, `deposit` | members |
| Money (needs Vault) | `withdraw` | admin and owner |

Admin commands are under `/tr admin`: create, disband, join, leave, invite, promote, demote, setowner, rename, edit identity, home and warps, chest claims, view echest, money, points, set rank, teleport team, chat spy, purge points, holograms, reload and version.

Also included: a permission node per command, per-command cooldown and cost, teleport warm-up, an editable messages file (English, translatable), PlaceholderAPI placeholders and leaderboard holograms (DecentHolograms). All integrations are optional.

How these fit the ranking rules:
- **One score:** ladder points are the team score. There is no separate score or paid `rankup`, so rank cannot be bought.
- **Allies:** kills between allies move no points and cannot open a wipe attempt. A new or ended alliance takes effect after 24 hours. Each team can have at most 1 ally by default (configurable in `config.yml`).
- **Wipe announcements:** announce immediately when a wipe attempt succeeds in Wipe mode, or in Points mode when every online member of a team (with at least 2 online) dies to one enemy team within 10 minutes (no extra points).
- **Promotion & demotion announcements:** when ranks change, send one message listing every team that moved with old and new rank (promoted/demoted). In Points mode, batch changes and announce at most once per minute (skipping teams that ended where they started). If more than 10 teams moved, truncate the list and point to `/tr top`.
- **Announcement presentation:** both announcements send chat to everyone and play `ENTITY_LIGHTNING_BOLT_THUNDER` at each online player's own location (all worlds, sound only — no lightning strike, fire, or damage). A wipe that also changes ranks sends one combined message and one sound. Messages, sound, volume, and on/off switches are configurable.

### 4.2 Weapon abilities (passives & ultimates)

Access:
- **Ultimates:** rank `#1` only by default (config: list of ranks).
- **Passives:** all other ranked teams by default (config: list of ranks). Teams with ultimates keep passives too. Unranked players get neither.
- **Activation:** sneak + swap-hands (`F`) holding the weapon. Main hand takes priority; the shield ultimate works when no other listed weapon is held.
- **Ultimate cooldown:** `120s × (1 + 0.25 × (rosterSize − 1))`, per player, one cooldown shared by all weapons. Shown on the action bar.

| Weapon | Passive | Ultimate |
|---|---|---|
| **Sword** | After 3 hits in a row (max 3s apart), every next hit is a crit until the combo breaks. | 15s, needs a sword in each hand: `+50%` attack speed, every hit crits. |
| **Axe** | Every 5th crit stuns for 1s (target can't move or attack). | 7s: axe crits deal `×2` damage. |
| **Trident** | Melee damage equals a Sharpness V netherite sword; hits disable shields. | 10s: hits strike lightning, `+4` damage, no fire or block damage. |
| **Shield** | Take `20%` less damage while your shield is disabled. | 15s bubble: no damage taken, attackers are knocked away. |
| **Bow** | Every 3rd shot gives a random debuff for 10s (slowness, weakness, poison, or blindness). | Fires 3 aimed laser beams, `6` damage each, blocked by walls. |
| **Crossbow** | Arrows go through shields; `30%` chance to make the target glow for 5s. | 15s: Power V damage and Quick Charge V speed. |
| **Mace** | Attack cooldown halved. | 30s: no attack cooldown, plus Wind Burst II. |
| **Spear** | Swings like a netherite sword (same speed, `+1` damage). | Dash forward like Lunge III with no cooldown, for 10s. |

Rules:
- Every number, duration, and on/off switch goes in `config.yml`.
- A forced crit is `×1.5` and never stacks with a natural crit.
- Never permanently enchant or change a player's item. Effects vanish on expiry, death, quit, rank loss, or server restart.
- If an enchantment does not work on an item in vanilla (e.g., Power on crossbows), reproduce its effect in code.
- Ally and teammate hits do not trigger abilities.
- Cover pure logic with unit tests and list which abilities require in-game verification.
- **Teleports:** `home` and `warp` are blocked while combat tagged. A hit during warm-up cancels the teleport.
- **Open teams:** joining still obeys the roster limit, rejoin cooldown, bans and wipe lock.
- **Wipe lock:** join, leave, kick, ban and disband are blocked during an open attempt.
- **Ender chest:** the shared team chest is separate from the per-player ranked storage and is not affected by rank.
- **Disband:** shared items and money go to the owner, held for `/tr claim` if needed. Claims, warps and holograms are removed.

## 5. Code layout

| Package | Contents |
|---|---|
| `core` | Team, ladder, points math, wipe attempts, buff math. Plain Java with no Bukkit imports |
| `listener` | Death, damage, quit, join, respawn, potion, XP, inventory |
| `service` | Buff application, combat tag, announcements |
| `storage` | Teams, points, cooldowns, extra inventories |
| `command` | Command tree and tab completion |

Data is stored in YAML: snapshot on the main thread, write off the main thread to a temporary file, then rename over the old one. Save after every rank or inventory change, and on shutdown. Every number in sections 2–4 goes in `config.yml` and is validated on load.

## 6. Build order

| Phase | Work | Done when |
|---|---|---|
| 1 | Project setup, teams, roles, commands, permissions, storage | Teams survive a restart |
| 2 | Chat, alliances, identity, open and banned lists, friendly fire | Role and ally rules pass tests |
| 3 | Home, warps, team ender chest, chest claims, money | No item or money loss or duplication |
| 4 | `core` math and unit tests | Tests in section 7 pass |
| 5 | Health, potion, XP buffs | Values match the formulas after join, respawn and roster change |
| 6 | Extra storage | No item loss or duplication on shrink, quit or restart |
| 7 | Combat tag and points mode | Every row of the death table behaves as listed |
| 8 | Wipe mode | Success, timeout and logout cases behave as listed |
| 9 | Hold rewards | Timer restarts, survives restarts and pays once |
| 10 | Placeholders, holograms, messages, config, version testing | Test matrix passes |

## 7. Testing

Unit tests:
- Rank 1 hearts for roster sizes 1–5: 20, 18, 16.5, 15.5, 15.
- Kill amounts at gaps 1, 3 and 10, in both directions.
- Repeat factor and the 30-minute expiry.
- A victim with 0, 3 or 5 points.
- Team features: role hierarchy, ally delay, bans, teleport blocking, disband payout.
- Claimed chests cannot be opened, broken or drained by hoppers or explosions from outside the team.
- Hazard credit: owner carried by flow, 5-minute expiry, teammate hazard ignored.
- Wipe attempt: success, timeout, too few online, repeat death of one member.
- Hold rewards: rank change restarts the timer, one payout only, late joiners excluded, offline delivery.

In-game, on each of 1.21.11, 26.1, 26.2, 26.3 and 26.4:
- Plugin loads with no warnings or errors.
- Buffs apply and clear correctly.
- A kill, an environment death and a combat log each score correctly.
- Deaths to an enemy's lava, fire, TNT, crystal, anchor and bed are credited to that enemy.
- Extra storage survives a restart.
- `stop` and `reset` remove all health modifiers.

## 8. Not in this version
The custom mace, TAB hook, rank management GUI, Dragon Egg locator, the Better Teams extension system, developer API, metadata commands, anchor commands and paid rank-ups.

## 9. Defaults to confirm
These were chosen for the plan and are easy to change now:
- Modes are separate rather than running together.
- Maximum team size is 5.
- Ladder points replace Better Teams score, and `rankup` is left out.
- Allied kills are worth nothing, with a 24-hour alliance delay.
- Extra storage is per player, not shared by the team.
- Logging out during a wipe attempt counts as a death.
- Hold rewards pay once per rank change, to each member, scaled by team size.
