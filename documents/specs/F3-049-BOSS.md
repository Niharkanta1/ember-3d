# F3-049 — The boss: the Warden

- Status: Implemented (2026-12-15; criterion 8's 60 FPS not met, moved to I3-590); approved (2026-12-15, under the developer's approval for the session: "dont stop for my approval proceed
  with default approval for this session"); outline 2026-12-15, expanded when I3-560 started
- Phase: 4
- Module / package: `games/ember-shooter`
- Depends on: F3-044 (the game module), F3-030 (`kit.ai`: brains and states), F3-029 (weapons and fire patterns),
  F3-041 (rooms: the fight and doors), F3-046 (loot), GD3-001 ("The boss: the Warden")
- Task: I3-560

## Goal
End the sector with a fight the player remembers: the Warden, a large enemy with three phases of readable patterns,
fought in the locked boss room, with a health bar and a clear victory.

## Scope
- **The Warden prefab** (`prefab.warden`): the dummy model at scale 2.2 with a crimson outline, 300 health, no
  knockback, a `Weapon` whose values the phase writes, and loot table `warden` (25–35 scrap).
- **Where:** the boss room of sector (0, 0) only (GD3-001: one boss in the slice). Other sectors' boss rooms keep
  their ordinary fight.
- **The fight** is the room's own (F3-041): entering shuts the doors, the Warden is the one thing its spawners send,
  and the room is cleared when the Warden and its chasers are dead.
- **Phases by health** (the bolts' speeds leave gaps to walk through):

  | Phase | Health | Moves | Fires |
  | --- | --- | --- | --- |
  | 1 | above 2/3 | walks at the player, 2.2 m/s | a ring of 12 at 4.5 m/s every 2 s, each turned 15° |
  | 2 | above 1/3 | walks to its stand and stays | a turning spiral, 3 arms, 6 shots a second at 5.5 m/s; calls 2 chasers every 8 s, at most 4 alive |
  | 3 | the rest | walks at the player, 3.4 m/s | a ring of 12, then 1.1 s later an aimed burst of 5 at 9 m/s, every 2.2 s |

- **Between phases:** shielded for 1 s: it stands still, does not fire, takes no damage (shots still hit it and
  spark), its outline turns white; a particle burst and a camera shake. One hit can cross both thresholds: it then
  goes straight to phase 3.
- **Contact:** touching the Warden hurts like a chaser (1 damage, at most every 0.8 s).
- **The health bar:** "The Warden" and a `HudBar` under the caption, shown while it lives.
- **Death:** its chasers die with it; a large particle burst, a shake, scrap, "The Warden is defeated", and the event
  `BossDefeated` for F3-050.
- **The player's death** resets the fight, as any room's: the Warden is gone and comes back at full health.
- **Saved:** nothing new. The cleared room is enough: a defeated Warden does not come back.

## Non-goals
- A boss per sector, or different bosses.
- Animations beyond the dummy's clips; cutscenes; boss music (F3-051).
- The victory screen and opening exits (F3-050).
- A generic `PhaseBrain` in `kit.ai`: one game needs it so far.

## User-facing behaviour
Unlock the boss door with the key and walk in: the doors shut and the Warden steps out at the far side, its bar at the
top. It walks at you firing slow rings; at two thirds it flashes white, strides to its stand and sprays a spiral while
chasers come; at one third it hunts you, mixing rings with fast aimed bursts. When it falls the doors open.

## API sketch (game code, package-private)
```java
record BossDefeated(int warden, SectorLayout layout, int room) { }
record WardenPhase(int warden, int phase) { }              // a phase began, with its shield

final class Warden {
    Warden(World world, EventBus events, PrefabLibrary prefabs, HealthSystem health, EnemyStates states, float cell);
    void register(BrainSystem brains);                     // "warden", "warden shield"
    void target(int player);
    void update();                                         // once a frame: places a new Warden, spawns called chasers
    boolean alive(); float health(); int phase(); boolean shielded(); int entity();
    static int phaseOf(int current, int max);              // 1, 2 or 3
    void dispose();
}
```

## API review
- Create the `Warden` before `Rooms`: both hear `RoomLoaded` in subscription order. The Warden turns the boss room's
  first fight spawner into its own and switches the others off before `Rooms` collects the fight.
- It publishes `Spawned` for the chasers it calls, with its own spawner, so `Rooms` counts them in the fight and
  removes them when the fight is abandoned. No kit change is needed.

## Data model
`prefabs/warden.json`, a manifest entry, and the loot table `warden`. The patterns are constants in `Warden`.

## Dependencies
`kit.ai`, `kit.combat`, `kit.common`, `kit.procgen`, `ember.ui.HudBar`. No new library, model or sound.

## Lifecycle/resource ownership
The Warden belongs to its room's fight: `Rooms` removes it when a fight is abandoned or the room unloads; the scene
removes the body after its death. `Warden.dispose` cancels its subscriptions.

## Error handling
A boss room without a fight spawner logs a warning and keeps its ordinary content.

## Performance considerations
- At most about 45 bolts in flight from the Warden; 96 are warmed instead of 64. Its shader is compiled with the other
  enemies'.
- No allocation per step, apart from the events of a phase change and of a chaser.

## Worked example
Seed 7, the Pistol (6 damage a second when every shot hits): phase 1 lasts at least 17 s, phase 2 as long, and the
fight about 50 s plus misses. A Lance hit at 201 health leaves 196: phase 2 starts with the shield.

## Acceptance criteria
1. In sector (0, 0) the boss room's fight is the Warden alone; in another sector it is the ordinary fight.
2. `phaseOf` follows the table; each change shields for 1 s without damage and publishes `WardenPhase` once.
3. Each phase fires its pattern (bolts counted headless) and moves as the table says; phase 2 calls 2 chasers every
   8 s and never has more than 4 alive.
4. Its death kills its chasers, publishes `BossDefeated` once, clears the room and opens the doors.
5. An abandoned fight leaves no Warden or chasers; entering again starts it at full health.
6. A defeated Warden does not come back after save and Continue.
7. The Warden's spawn and stand are clear of the room's colliders, in every sector layout tried.
8. On the phone: the fight runs with its bar and patterns at 60 FPS (screenshots).

## Tests
`WardenTest`, on `HeadlessRun` with the combat systems added: criteria 1 to 7.

## Risks/open questions
1. The difficulty needs playing; the numbers are constants to tune (I3-600).
2. The middle of the room holds a block, so the Warden's stand is in the clear half behind it. The block stays as the
   player's cover.
3. It steers around the room's five pieces of cover from a list in `Warden`; a change to the room module needs the
   same change there (`WardenTest` then fails to reach the player in time).

4. Seen on the phone: the Warden hides the player when it stands in front of it, and its phase 2 stand can be below
   the screen's edge while the player stays at the door. Both need a play test (I3-600); the camera could pull back
   during the fight.
5. `Spawned` handlers cannot see the new entity's components while a system runs (the world queues them). So
   `EnemyStates.alert`, called from such a handler in `RunScene` (and the demos it came from), has never done
   anything: measured, `Senses` was null for all 6 enemies of a fight. Enemies notice the player by sight only. Not
   changed here, because alerting them makes every fight harder; a decision for the developer.

Outline questions answered: the game places the Warden (a marker in the module would put one in every sector); the
phases live in the game; the shake is `CameraShake`, as proposed.

## Implementation notes (2026-12-15)
**What was built**
- `Warden` (the fight's takeover, two brain states, patterns, steering, calls), the events `WardenPhase` and
  `BossDefeated`, `prefab.warden`, the loot table `warden`.
- `EnemyStates.touch`: the chasers' contact damage with an explicit target, shared with the Warden.
- `RunScene`: the bar under the caption, the `shield` particle burst, shakes, and "The Warden is defeated".
- Dev option `boss` (`--boss <1-3>`, an intent extra on Android): starts in the boss room, one hit before that phase.
- Tests: `HeadlessRun.addCombat`, and its event bus now rethrows handler failures.

**Found while building**
- The Warden dragged along a pillar at 0.3 m/s after going round the block; it now steers round all five pieces of
  cover. `WardenTest` sends it to seven points of the room.
- It crashed on the phone when it appeared: a `Spawned` handler cannot use the new entity's components (risk 5). The
  headless tests had passed because their event bus only logged the same failure, so the bus was made strict.

**Checks run (2026-12-15)**
- `WardenTest`: 13 tests, criteria 1 to 7.
- `gradlew -q check :games:ember-shooter:android:assembleDebug --continue` exited 0 (50 tests in the game module ran
  again, 0 failures).

**Device check (the project's phone, debug build, seed 7).** Screenshots: `F3-049-phone-rings.png`,
`F3-049-phone-spiral.png`. All three phases, the bar, the chasers and the reset after a death work. **60 FPS is not
met:**

| What | FPS | Frame |
| --- | --- | --- |
| The safe room | 60 | 16.7 ms |
| The boss room without a Warden (a temporary build) | 46 | 21.7 ms |
| The fight, 8 s or more after launch | 26-40 | 25-39 ms |

The fight's samples are within 15 s of launch, so they include some warming up. The room alone is over budget before
the Warden is added. This is F3-043's risk 6, which I3-590 measures and fixes on a release build.

**Not seen on the phone:** the Warden's death; the tests cover its rules.

**Deviations**
- It aims its rings and spiral itself instead of with `Weapon.spin`, whose turn would carry over into phase 3's aimed
  bursts.
- `BossDefeated` also carries the Warden's entity, for the effect at its position.
