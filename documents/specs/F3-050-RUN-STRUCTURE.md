# F3-050 — Run structure

- Status: Outline (2026-12-15); expanded to template depth when I3-570 starts
- Phase: 4
- Module / package: `games/ember-shooter`
- Depends on: F3-044 (the game module and slots), F3-045 to F3-049, F3-040 (world persistence), GD3-001 ("The run",
  decisions 1 and 5)
- Task: I3-570

## Goal
Tie the slice into one run with clear rules: how a world starts, what a death costs, what happens when the boss falls,
and that everything the player has is saved and comes back exactly as it was.

## Proposed scope
- **A new world:** a seed (random; typed only in dev builds), sector (0, 0)'s safe room, the pistol, 6 health, no
  scrap, no upgrades.
- **Death:** back to the sector's safe room at full health (decision 1); the fight in progress resets; weapons and
  upgrades are kept; **half of the unspent scrap is lost** (rounded down), shown on the screen ("Lost 7 scrap").
- **The sector's end:** `BossDefeated` shows the victory screen — time played, rooms cleared, enemies defeated,
  upgrades taken — then play goes on: the sector's exits open and new sectors generate with the same content.
- **Run statistics:** play time, rooms cleared, enemies defeated, deaths, scrap earned; shown on the victory screen and
  the slot's summary.
- **The save** gathers every part: world flags (F3-040), the player's sector, stats (F3-045), inventory and held
  weapon (F3-046/F3-048), upgrade purchases and treasure choices, run statistics, the boss's state; one `RunSave`
  format with a version, read and written in one place.
- **Save points:** as `demo-world` plus a purchase and a weapon swap; a save after the victory.
- **Resume:** the player at the safe room of the saved sector with the saved health, weapon, upgrades and scrap.

## Owns / uses
- **Owns:** the run's rules, statistics, the victory screen, the save format of a run.
- **Uses:** all of Phase 4's parts and `WorldState`.
- **Used by:** F3-051 (the title's slots show the summary), F3-053.

## Non-goals
- Meta progression between worlds; difficulty settings; a game-over screen (a death is not the end).
- Saving mid-fight state (a fight resets on resume, as in `demo-world`).

## Open questions
1. Resume at the saved sector's safe room (proposed, as `demo-world`) or at the room the player was in?
2. Health on resume: as saved (proposed) or full?
3. Statistics kept as world flags (simple) or the run's own save keys (proposed: `run.stats.*` keys)?
