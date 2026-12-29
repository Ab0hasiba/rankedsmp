# TeamRanks

A team-based competitive Paper plugin built from scratch with **Wipe** and **Points** modes, Better Teams-style team management, rank-scaled buffs, hold rewards, and configurable weapon abilities.

## Requirements & Versions
- **Server:** Paper (Purpur should work; Spigot is not targeted)
- **Minecraft:** `1.21.11`, `26.1`, `26.2`, `26.3`, `26.4` (single jar, `api-version: '1.21.11'`, Java 21 bytecode)
- **Optional dependencies (soft-depend):** `Vault` (for team bank commands), `PlaceholderAPI`, `DecentHolograms`

## Installation
1. Build with `./gradlew build` (outputs `build/libs/TeamRanks-0.1.0.jar`).
2. Drop the jar into your server's `plugins/` folder and start the server.
3. Configure `plugins/TeamRanks/config.yml`, `messages.yml`, and `rewards.yml`.

## Game Modes
- **Wipe mode (`/tr start wipe`):** A lower-ranked team killing a higher-ranked defender opens a 10-minute wipe attempt if ≥50% of the defending roster is online. Every required defender must die to the attacking team (combat log or logout by a required defender counts). Success swaps ranks and broadcasts one combined wipe + rank-change announcement with thunder sound; timeout resets progress. Rosters lock during open attempts.
- **Points mode (`/tr start points`):** Teams start at `100` points in random order. Lower kills higher: `10 + 2 × gap`. Higher kills lower: `max(5, 10 − 2 × gap)`. Environment/mob/teammate/unranked/ally deaths lose `5`. Repeat kills of the same victim within 30 minutes scale gain `100% → 50% → 0%`. Rank changes batch and announce at most once per minute.

## Buff Formulas
```text
strength   = max(0, 1 − (rank − 1) / 20)
sizeFactor = 1 / (1 + 0.25 × (rosterSize − 1))
```
- **Max health (hearts):** `10 + 10 × strength × sizeFactor` (nearest half heart)
- **Potion duration:** `1 + 1.0 × strength × sizeFactor`
- **XP multiplier:** `1 + 2.0 × strength × sizeFactor`
- **Extra storage slots (`/tr storage`):** `baseSlots[rank] × sizeFactor` (nearest row of 9; defaults `54,54,54,45,45,36,27,27,18,18`; take-only when shrunk)

## Weapon Abilities (Phase 9.5)
- **Team weapon choice:** Each team owner chooses **one** weapon via **`/tr weapon`** (opens a picker GUI) or **`/tr weapon <type>`** (admin override: `/tr admin weapon <team> <type|none>`). Configurable under `abilities.team-choice:` in `config.yml` (default: restricts both passives & ultimates, 24h switch cooldown, duplicates allowed).
- **Ultimates:** rank `#1` by default (configurable `abilities.ultimate-ranks`). Activated with **sneak + swap-hands (`F`)**.
- **Passives:** all ranked teams by default (configurable). Teams with ultimates keep passives.
- **Shared ultimate cooldown:** `120s × (1 + 0.25 × (rosterSize − 1))` shown on the action bar.
- Never permanently enchants or mutates items; ally/teammate hits do not trigger abilities.
- Full per-weapon settings live under `abilities:` in `config.yml`.

## Tab Menu Display
Built-in (no TAB plugin required) and configurable under `tab:` in `config.yml`:
- Shows each player's team rank, tag, color, and (in Points mode) team points in the player list.
- Sorts players by team rank (`#1` at the top, unranked at the bottom) using `setPlayerListOrder`.
- Includes a header showing the current mode and a footer listing the top teams (toggleable via `tab.header-footer.enabled`).
- Updates live on join, rank changes, roster changes, team rename/tag/color updates, mode start/stop/reset, and `/tr reload`.

## Commands
- **Alias:** `/team` is registered as an alias for `/tr`.
- **Player:** `create`, `invite`, `accept`, `join`, `leave`, `kick` (admin/owner), `disband` (owner), `open`, `ban`, `unban`, `promote`, `demote`, `setowner`, `name`, `description`, `tag`, `color`, `title`, `list`, `info [team|player]`, `top`, `rank [team]`, `chat`, `allychat`, `ally`, `neutral`, `pvp`, `home`, `sethome`, `delhome`, `warp`, `warps`, `setwarp`, `delwarp`, `echest`, `chest claim|remove|removeall`, `bal`, `baltop`, `deposit`, `withdraw`, `storage`, `claim`, `help`.
- **Admin (`teamranks.admin`):** `/tr admin gui` (4-page management & config GUI), `/rank set <team> <rank>`, `/rank start`, `/tr start <wipe|points>`, `/tr stop`, `/tr reset`, `/tr setrank`, `/tr setpoints`, `/tr reload`, and `/tr admin <subcommand>`.

## Version & Test Checklist

| Minecraft Version | Paper Build Status | Compiled (`-Xlint:deprecation -Xlint:removal`) | Unit Tests (JUnit 5) | In-Game Testing |
|---|---|---|---|---|
| `1.21.11` | Stable (`1.21.11-R0.1-SNAPSHOT`) | ✅ Verified (local & CI, `0` warnings) | ✅ 37/37 passed | ⏳ Pending user in-game test |
| `26.1` | Stable (`26.1.2.build.74-stable`) | ✅ Verified (CI run `51786095543`) | — | ⏳ Pending user in-game test |
| `26.2` | Stable (`26.2.build.134-stable`) | ✅ Verified (CI run `51786095543`) | — | ⏳ Pending user in-game test |
| `26.3` | Stable (`26.3.build.206-stable`) | ✅ Verified (CI run `51786095543`) | — | ⏳ Pending user in-game test |
| `26.4` | Beta/Experimental (`26.4.1.build.90-beta`) | ✅ Verified (CI run `51786095543`) | — | ⏳ Pending user in-game test |

### In-Game Test Items (Requires Live Server)
- Plugin loads with no warnings or errors
- Health, potion, and XP buffs apply and clear cleanly on join/respawn/rank/roster change/`stop`/`reset`
- Kill, environment death, and combat-log scoring (Points & Wipe modes)
- Enemy lava, fire (including flow/spread), TNT, end crystal, respawn anchor, and bed attribution
- Shared team `/tr echest` and ranked `/tr storage` (shrink take-only) survive restart
- Chest claims block non-team open, break, hopper drain, and explosions
- 24h hold rewards restart on rank change, survive restart, and pay once
- All 8 weapon passives & ultimates (sneak + `F`, action bar cooldown, zero leftover modifiers/enchants)
- Wipe and promotion/demotion thunder sound played across all worlds (sound only, combined when both fire).
