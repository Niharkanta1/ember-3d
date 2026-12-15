# F3-053 — The vertical slice

- Status: Implemented (2026-12-15; nobody has played a whole run by hand yet); approved (2026-12-15, under the developer's approval for the session: "dont stop
  for my approval proceed with default approval for this session"); outline 2026-12-15, expanded when I3-600 started
- Phase: 4
- Module / package: `games/ember-shooter`; one field in `kit-gameplay` (`kit.character`)
- Depends on: F3-044 to F3-052, GD3-001 (the slice's scope)
- Task: I3-600

## Goal
Complete GD3-001's slice and prove it: one sector plays from a new world to the Warden's defeat, then goes on, on
desktop, the API 23 emulator and the phone, within budget. This is Phase 4's exit gate, with guide chapter 04.

## Scope
- **Enemy variants:** Brute, Gunner and Spinner, made from the three archetypes.
- **Enemies by depth:** the game picks each fight spawner's enemy when its room loads, from a table keyed by the room's
  depth and the room's own seed.
- **The room before the boss** gets a second wave.
- **The camera** pulls back while the Warden fights (F3-049 risk 4).
- **A scripted fight** for measuring: the dev options `boss` and `walk` together start the chosen phase, and the player
  runs in a circle without shooting.
- **Checks:** a scripted playthrough of the whole sector in the headless tests; the scrap a sector gives against the
  price of upgrades; runs on the three devices.

## Non-goals
- New systems, and content beyond GD3-001's slice.
- Alerting enemies when they spawn (F3-049 risk 5), which makes every fight harder: the developer's decision.
- Judging the feel and the length of a run. That needs a person playing (see the risks).

## User-facing behaviour
Rooms one and two doors from the safe room have chasers, shooters and spreaders. From depth 3 the variants join, each
with an outline colour of its own. In the room next to the boss room a second enemy follows each one that falls.

## API sketch
```java
final class EnemyMix {                        // game code; world/enemies.json
    static EnemyMix parse(JsonValue json, String source);
    String pick(int depth, RandomXS128 random);         // a prefab id
    Subscription listen(World world, EventBus events);   // on RoomLoaded
}
public final class CharacterMotor {           // kit.character
    public float knockbackScale = 1f;                   // the share of Damaged knockback taken
}
```

## API review
`knockbackScale` sits beside `takesKnockback`, which stays for all or nothing. It scales only `Damaged` events, not
calls to `knockback`. The default changes nothing for existing prefabs.

## Data model
- `world/enemies.json`: `{"depths": [{"from": 1, "enemies": {"prefab.chaser": 6, ...}}, ...]}`, weights. A room uses the
  last row whose `from` is not above its depth.
- `prefab.brute`, `prefab.gunner`, `prefab.spinner`; the loot table `variant` (3 scrap).
- Saves are unchanged: a room's enemies follow from its seed.

## Dependencies
No new library or asset source.

## Lifecycle/resource ownership
`EnemyMix` holds one subscription, cancelled when the scene ends.

## Error handling
A table without rows, a row without a positive weight, or rows out of order fail at start with the file's name.

## Performance considerations
The variants share the dummy model. Their shaders are warmed with the other enemies'. The camera's pull back shows more
of the room, so the fight is measured again on the phone.

## Worked example
Seed 7, a room at depth 3 with two spawners: the first rolls a Brute, the second a chaser. Leaving and coming back, or
dying and trying again, gives the same two.

## Acceptance criteria
1. Depth 1 and 2 rooms spawn only archetypes; variants appear from depth 3, and all three appear over many seeds.
2. A room's enemies are the same after it loads again.
3. The room next to the boss room has a second wave, and can be cleared.
4. Variants differ as GD3-001 says: health, speed, knockback, contact damage, fire pattern, 3 scrap.
5. A scripted run clears every room of sector (0, 0), takes the key, defeats the Warden through its three phases, and
   finds the way out open; the save says so.
6. A sector's enemies drop enough scrap for at least two upgrades before the Warden.
7. The Warden's fight stays at 60 FPS on the phone with the camera pulled back.
8. The game starts and plays on desktop, the API 23 emulator and the phone.

## Tests
`EnemyMixTest` (1 to 4, 6), `SliceTest` (5), `CharacterSystemTest` (the scale). 7 and 8 on devices.

## Risks/open questions
See the notes.

Outline questions answered: 1, as proposed, scripted checks here and full runs by the developer. 2, 15 to 25 minutes
stays the aim; it is not measured.

## Implementation notes (2026-12-15)
**What was built**
- `EnemyMix` with `world/enemies.json`, `EnemyMixTest`; the prefabs `brute`, `gunner` and `spinner`; the brain state
  `charge`; the loot table `variant`; `CharacterMotor.knockbackScale`.
- The second wave next to the boss room: a successor comes when its predecessor has fallen, 3 s after it at the
  earliest.
- The camera moves to 20 m and 60 degrees while the Warden fights, from 18 m and 57 degrees.
- `SliceTest`: the whole first sector of three seeds, with enemies that see, move and shoot.

**Measured on the phone** (profile build, 75% resolution, seed 7, the scripted fight, 3 windows of 5 s each)

| Camera in the fight | Average | Worst |
|---|---|---|
| 18 m (as before) | 16.66–16.69 ms | 24–31 ms |
| **20 m (chosen)** | 16.65–16.74 ms | 24–28 ms |
| 20.5 m | 16.67–16.89 ms | 25–27 ms |
| 23 m | 16.77–18.03 ms | 25–35 ms |

- **A walk of 14 rooms:** 16.64–16.69 ms on average. The worst frame was over 33 ms in 3 windows (34.0, 35.9 and
  36.9 ms), so F3-052's criterion 3 is still just missed.

**The economy:** over 60 seeds the enemies before the Warden drop 26 to 69 scrap, 43 on average, before crates and
lockers. The first two upgrades cost 25 together.

**Checks run (2026-12-15)**
- `gradlew -q check :games:ember-shooter:android:assembleDebug :games:ember-shooter:android:assembleRelease --continue`
  exited 0 (0 failures in the test reports).
- **Scripted walks of 14 rooms**, with the Warden's defeat on the way, on all three devices:
  - the API 23 emulator (debug build), to the victory screen (`F3-053-emulator-victory.png`), with the digest
    `7b7f612546a9f635` that the golden test pins;
  - the phone, seeds 7 and 21;
  - desktop, at 180 FPS, closed after 10 rooms.
- **The variants** next to each other on desktop, with a temporary table (`F3-053-desktop-variants.png`).

**Deviations**
- **The Gunner fires 5 aimed shots a burst,** not 3: the Shooter already fires 3 (since `demo-arena`), so it would have
  been the same enemy.
- **The Gunner and the Spinner** keep the health of the Shooter and the Spreader, as GD3-001 gives no other value.

**Risks**
1. **Nobody has played a whole run by hand.** The walk moves through walls and kills by itself, so difficulty, pace, the
   15 to 25 minutes, the feel on touch and the sound mix are all unjudged. The numbers are in JSON for tuning.
2. **The camera's pull back is small,** because more does not fit the phone's budget. The Warden can still stand in
   front of the player.
3. **Enemies still notice the player by sight only** (F3-049 risk 5); whether they should know at once is the
   developer's decision.
4. **A gamepad** has not been tried with the game.
