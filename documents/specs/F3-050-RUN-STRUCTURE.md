# F3-050 — Run structure

- Status: Implemented (2026-12-15); approved (2026-12-15, under the developer's approval for the session: "dont stop for my approval proceed
  with default approval for this session"); outline 2026-12-15, expanded when I3-570 started
- Phase: 4
- Module / package: `games/ember-shooter`
- Depends on: F3-044 (the game module and slots), F3-045 to F3-049, F3-040 (world persistence), F3-041 (door locks),
  GD3-001 ("The run", decisions 1 and 5)
- Task: I3-570

## Goal
Tie the slice into one run with clear rules: what a death costs, what opens when the boss falls, and that everything
the player has is saved and comes back as it was.

## Scope
- **A new world** is as before: a random seed, sector (0, 0)'s safe room, the pistol, 6 health, no scrap or upgrades.
- **The exits of sector (0, 0) are locked** until the Warden falls. Walking up to one says "The way out opens when the
  Warden falls". Other sectors' exits are open, as they have no Warden.
- **Death** costs half of the unspent scrap, rounded down, at the moment of the death, so quitting does not avoid it.
  The return to the safe room says "Back in the safe room - lost 7 scrap". Weapons and upgrades are kept, and the
  fight resets (as before).
- **Victory:** 2 s after the Warden falls, a screen over the paused game shows the run's totals and "Go on". It is
  shown once a world; leaving before it appears shows it on the next Continue.
- **Totals:** fights won, enemies defeated, deaths and scrap earned, kept in the save, with the play time and upgrades.
- **The slot's summary** ends with "Warden defeated" after the victory.
- **The save** adds the health and the totals (`RunSave.Carry`). A weapon swap and the victory now save too.
- **Resume:** the saved sector's safe room (as before) with the saved health; a save made while dead resumes at full
  health.

## Non-goals
- Meta progression; difficulty settings; a game-over screen; saving the middle of a fight.
- Resuming in the room the player was in.

## User-facing behaviour
Die with 15 scrap: "Back in the safe room - lost 7 scrap". Beat the Warden: the doors open, then "Victory" lists
"Time 18 min", "Fights won 9", "Enemies defeated 41", "Deaths 2", "Scrap earned 120" and "Upgrades 4"; after "Go on"
the sector's exits open as the player walks up to them.

## API sketch (game code, package-private)
```java
final class RunTotals {
    int fights; int kills; int deaths; int scrap; boolean victoryShown;
    void save(SaveData into); void load(SaveData from);
}
final class RunRules {                                     // create it after Rooms
    RunRules(World world, EventBus events, WorldStreamer streamer, WorldState state, SectorLayout first,
            int player, RunTotals totals);
    boolean wardenDefeated(); int lastLoss();
    static List<String> summary(RunTotals totals, float playSeconds, int upgrades);
    void dispose();
}
record Carry(Stats stats, Inventory inventory, String weapon, int purchases, int health, RunTotals totals,
        boolean wardenDefeated) { }
```

## API review
- A locked exit is a `Door.lock` with the tag `warden`, for which no key exists: `Rooms` keeps it shut and publishes
  `DoorLocked` as for the boss door. The Warden's death clears the tag. No kit change.
- Whether the Warden is defeated is read from the world (its room is cleared), so the two cannot disagree after a
  load.

## Data model
New keys in the slot: `run.health` (int, left out while dead) and `run.totals` (`f`, `k`, `d`, `s`, `v`). Older slots
without them load with full health and empty totals.

## Dependencies
`kit.procgen`, `kit.inventory`, `kit.common`, `ember.save`, `ember.ui`. No new library.

## Lifecycle/resource ownership
`RunRules` belongs to the run scene, which disposes it with `Rooms`.

## Error handling
Missing keys take their defaults; negative totals load as 0.

## Performance considerations
Event handlers only; nothing per frame beyond the victory's countdown. The save grows by about 60 bytes.

## Worked example
15 scrap, death: 15 / 2 = 7 lost, 8 kept; `run.totals.d` is 1. Scrap earned stays 15.

## Acceptance criteria
1. Sector (0, 0)'s exits do not open and report `DoorLocked` with `warden` before its death; they open after it, and
   after a save and load. Other sectors' exits are never locked.
2. A death takes half the scrap once, rounded down, and keeps upgrades and the weapon.
3. The totals count won fights, enemies, deaths and scrap earned, and survive a save and load.
4. The health survives a save and load; a save made while dead, and an older save, resume at full health.
5. The victory is shown once; the slot's summary says "Warden defeated".
6. The slot after a walk of 50 rooms stays under 4 KB.
7. On the phone: the victory screen (a screenshot).

## Tests
`RunRulesTest` (criteria 1 to 5, headless), `RunSessionTest` (6).

## Risks/open questions
1. A world saved before this task with an exit already opened keeps it open.

Outline questions answered as proposed: resume at the sector's safe room; the health as saved; the totals under the
run's own keys.

## Implementation notes (2026-12-15)
**What was built**
- `RunTotals` and `RunRules` (exit locks, the death's cost, the counts, the victory's lines).
- `RunSave.Carry` adds the health, the totals and whether the Warden is defeated (for the summary).
- `RunScene`: the victory screen, the messages, saves after a weapon swap and the victory. The upgrade choice and the
  victory share one panel (`openPanel`).

**Checks run (2026-12-15)**
- `RunRulesTest`: 8 tests, criteria 1 to 5. `RunSessionTest`: the save after 50 rooms is still under 4,096 bytes.
- `gradlew -q check :games:ember-shooter:android:assembleDebug --continue` exited 0 (58 tests in the game module, 0
  failures).
- The phone (debug build, seed 7, `--walk 20`): the victory screen after the Warden (`F3-050-phone-victory.png`), with
  2 deaths, 15 scrap earned and 8 left; "Go on" closes it.

**Deviations**
- `RunRules` takes the first sector's layout, because the streamer's generator is not public.
- The victory waits for a scripted walk (a dev option) to end, as it would pause the walk.

**Not seen on the phone:** the locked exit's message and the exits opening; tests cover them.
