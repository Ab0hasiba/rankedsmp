# TeamRanks

A competitive team-based ranked SMP plugin for **Paper** — built from scratch with **Wipe** and **Points** modes, Better Teams-style team management, rank-scaled buffs, 24-hour hold rewards, owner-chosen weapon abilities, built-in TAB ranks, a live sidebar points dashboard, and a 4-page Admin GUI.

> **No NMS, no CraftBukkit, no reflection into server internals.** One universal Java 21 jar for Paper `1.21.11` and `26.1–26.4`.

---

## Features

- **Two Competitive Modes** (picked at `/tr start <wipe|points>`)
  - **Wipe mode:** A lower-ranked team killing a higher-ranked defender (with ≥50% of their roster online) opens a 10-minute wipe attempt. Eliminate every required defender (logouts & combat logs count!) to swap ranks. Rosters lock during open attempts.
  - **Points mode:** Teams start at `100` points in random order. Scaling gains (`10 + 2 × gap` upset / `max(5, 10 − 2 × gap)` favored), repeat-kill diminishing returns (`100% → 50% → 0%` within 30 minutes), and 60s-batched promotion/demotion broadcasts.
- **Full Combat Tag & Hazard Attribution (both modes)**
  - 15s combat tag across melee, projectiles, and owned pets — combat logging kills the player.
  - Tracks player-caused **lava & fire** (including flow/spread inheritance for 5 minutes), **TNT**, **end crystals**, **respawn anchors**, and **beds**.
- **Wipe & Rank-Change Announcements**
  - Global chat + `ENTITY_LIGHTNING_BOLT_THUNDER` played at each online player's position across all worlds (sound only — no lightning, fire, or damage).
  - Combined single message + single sound when a wipe swaps ranks; lists truncate above 10 teams with a pointer to `/tr top`.
- **Rank-Scaled Buffs & Extra Storage**
  - `strength = max(0, 1 − (rank − 1) / 20)` · `sizeFactor = 1 / (1 + 0.25 × (rosterSize − 1))`
  - Max health (`10 + 10 × strength × sizeFactor` hearts), potion duration multiplier, XP multiplier with fractional carry, and per-player `/tr storage` (shrink-safe take-only protection).
- **24-Hour Real-Time Hold Rewards**
  - Persisted across restarts, resets on rank change, pauses on `/tr stop`, clears on `/tr reset`.
  - Scaled item amounts, once-only payout per rank hold, offline delivery on join, and `/tr claim` overflow queue.
- **8 Configurable Weapon Abilities (Passives & Ultimates)**
  - Each team **Owner** picks one weapon via **`/tr weapon`** (GUI picker or command).
  - **Sword · Axe · Trident · Shield · Bow · Crossbow · Mace · Spear**
  - Rank `#1` unlocks ultimates (default) activated with **Sneak + Swap Hands (`F`)** on a shared roster-scaled cooldown shown on the action bar.
  - Never permanently enchants or mutates player items. Ally/teammate hits never trigger abilities.
- **Built-in Team Management (`/tr` & `/team`)**
  - Roles (`OWNER`, `ADMIN`, `MEMBER`), `open`/`join`/`ban`/`unban`, `promote`/`demote`/`setowner`, identity (`name`, `description`, `tag`, `color`, `title`), `chat`, `allychat`, `pvp`, **24h alliances** (default 1 ally per team), homes & passworded warps (warm-up + combat-tag cancel), shared 27-slot team **`/tr echest`**, chest claims (blocks open, break, hopper drain, explosions), and optional **Vault** team bank.
- **Built-in TAB Ranks & Live Points Dashboard**
  - Native Paper TAB menu formatting (`[#1] <TAG> <Player>` + points), rank sorting, mode header & top-teams footer — no external TAB plugin needed.
  - Live sidebar points dashboard toggled per player with **`/tr board`** (mode, combat tag, team rank/points/weapon/hold timer, top leaderboard).
- **4-Page Admin GUI (`/tr admin gui`)**
  - Start/stop/reset/randomize modes, paginated team rank & points editor (+ view team echest), live config toggles & numeric steppers, and per-weapon passive/ultimate toggles.

---

## Optional Dependencies
All integrations are optional (`softdepend`):
- **Vault** — enables team bank commands (`/tr bal`, `/tr baltop`, `/tr deposit`, `/tr withdraw`)
- **PlaceholderAPI** — detected at startup
- **DecentHolograms** — detected at startup

---

## Quick Start Commands
- **Players:** `/tr create <name>`, `/tr invite <player>`, `/tr accept <team>`, `/tr join <team>`, `/tr weapon`, `/tr echest`, `/tr storage`, `/tr claim`, `/tr board`, `/tr top`, `/tr info [team|player]`, `/tr home`, `/tr warp <name>`, `/tr chest claim` *(alias: `/team`)*
- **Admins (`teamranks.admin`):** `/tr admin gui`, `/rank set <team> <rank>`, `/rank start`, `/tr start <wipe|points>`, `/tr stop`, `/tr reset`, `/tr setrank`, `/tr setpoints`, `/tr reload`, `/tr admin <subcommand>`

---

## Compatibility & Notes
- **Server:** Paper (Purpur should work; Spigot is not targeted)
- **Java:** Java 21 bytecode — runs on Java 21 (`1.21.11`) and Java 25 (`26.1–26.4`)
- **Beta status (`0.1.0`):**
  - `1.21.11` — live server boot, console commands, config validation & restart persistence verified.
  - `26.1`, `26.2`, `26.3` — CI compile-verified against stable Paper APIs.
  - `26.4` — CI compile-verified against `26.4.1.build.90-beta` (experimental).
  - Older versions (`≤ 1.21.10`) are **not** supported.

---

## License
MIT License — see `LICENSE`.
