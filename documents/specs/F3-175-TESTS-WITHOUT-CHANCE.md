# F3-175 — Tests that do not fail by chance

- Status: Implemented 2026-12-29, not reviewed by the developer yet (spec approved 2026-12-28)
- Phase: 11, part A
- Module / package: test code of all modules, `gradle/`; `demos/demo-tps`
- Depends on: —
- Tasks: I3-1800

## Goal
A red test means a fault. Today it may mean bad luck: on 2026-12-28 two runs failed without one.

| Test | Why it fails | How often |
|---|---|---|
| `DockTest`, the scripted game of `demo-tps` | three games, one must be won; 30 of 48 were won in a trial | about 1 run in 20 |
| `CoverEdgeTest`, 0.05 ms to look for cover | a stopwatch while other builds run: 0.053 ms | now and then under load |
| About 20 more tests with a limit in milliseconds | the same | rarely |

## Scope
1. **Stopwatch tests get a tag, `@Tag("timing")`.** `gradlew test` leaves them out; `gradlew timingTest` runs them
   alone, one module after the other. `gradlew check` runs both, the timing tests last.
2. **One helper, `Timing.best(batches, work)`** in `ember-core`'s test fixtures, for what is measured by hand in each
   test today: warm up, best of n batches, print the number.
3. **`DockTest`** asks for something a lucky or unlucky game does not decide: each game ends, won or lost, nobody gets
   stuck, and the points are saved in order as far as the game came. That the level can be won is shown by a script
   with a player who takes a quarter of the damage: one game, which must be won.
4. **The other scripted games** (`demo-fps`, `demo-fps-hd`, `demo-strategy`, `demo-racing`, `demo-rpg3d`) are played
   20 times each once; those lost more than once get the same treatment.

## Non-goals
Games that repeat exactly: fights depend on worker threads (navmesh, physics) and on order. New limits: every number
stays as it is. Changes to how strong soldiers are.

## User-facing behaviour
None in games. A developer runs `gradlew test` as before, and `gradlew timingTest` on a quiet computer.

## API sketch
Test code only:
```java
@Tag("timing") @Test void aLookForCoverIsCheap() {
    double ms = Timing.best(5, 50, () -> edges.find(from, look));   // 5 batches of 50, after one to warm up
    assertThat(ms).isLessThan(0.05);
}
```

## API review
- **Happy path:** one line. **Units:** milliseconds for one call. **Misuse:** no batches → `IllegalArgumentException`.
  Nothing public, nothing per frame.

## Data model, dependencies, lifecycle, errors
None new.

## Performance considerations
The whole of `check` may take 30 s longer than now, since timing tests no longer run beside others.

## Acceptance criteria
1. `gradlew check` passes 10 times in a row on the developer's computer, 3 of them while a build of another folder
   runs.
2. No test with a limit in milliseconds is without the tag (a search in the notes shows it).
3. The number of tests that run in `check` is not smaller than before.

## Tests
`TimingTest` for the helper; the ten runs.

## Risks and open questions
1. **A tag hides tests** if nobody runs them. *Proposed:* `check`, which every task ends with, always runs them.

## Implementation notes (2026-12-28 and 29)
- **Criterion 1:** ten runs of `gradlew cleanTest cleanTimingTest check --continue --no-build-cache` in a row passed on
  2026-12-29, the first three beside a build in another worktree: 3,653 tests each, 0 failed, 6 skipped (without
  `buildSrc` and the Android unit tests, which were up to date). 190 to 206 s alone, 236 to 261 s beside the build.
- **Criterion 3:** no test was taken away.
- **46 tests have the tag** `timing`. Those without it that look at a clock print a time, load in steps, or guard
  against hanging.
- **`timingTest`** exists in every Java module and waits for all other tests, builds and lint of the same run; one
  module goes after the other. What a module sets for its tests belongs in `tasks.withType(Test)`, not in `test` alone:
  the test of `ember-editor` failed for that at first.
- **`CoverEdgeTest`:** a look for cover takes 0.002 ms when measured in batches; the 0.05 ms were single cold calls.
- **The first ten runs of `check` found five more tests that failed by chance** (3 of the 10 runs passed), **the
  second ten a sixth, the third ten a seventh, the fourth an eighth,
  the fifth two more.** Mended:

| Test | Why it failed | Now |
|---|---|---|
| `NavStreamerTest` (6 of 10 runs) | a frame gave the navmesh worker 1 ms, a real one gives 16 | the test waits for the worker; a tagged one gives it the time that the game takes to come there |
| `GroundTeamsTest` | gave up on the navmesh after 3,000 short waits | 30,000; the same for six other limits that only guard against hanging |
| `MeshObstacleSystemTest` | a stopwatch in an ordinary test | a tagged test of its own, best of three |
| `AudioAllocationTest` | measured once; the JVM adds some hundred bytes now and then | fewest bytes of four batches; the same in eight more tests that measured once |
| `SalvagerKitTest` | one scatter shot moves a crate 0.3 to 6 m, as its pellets hit | average of ten shots with a fixed seed: 1.5 m, the rail gun 4.0 m |
| `HouseTest` (`demo-tiles`) | one measure of 785 ms (limit 500) beside another build | a tagged test of its own, best of three: 109 ms |
| `LifecycleTest`, `ember-physics` | the memory of the process, measured once; Java's compiler still grew | up to three measures, as its neighbours had already; the same in `CapsuleTest` |
| `QuestRunTest` (`demo-rpg3d`) | the script plays without a pause, so with all cores busy the navmesh worker, of low priority, came to nothing | `step()` waits while tiles are due, and `Workers.first()`; 18 of 18 under load |
| `SaveAnywhereTest` (`demo-rpg3d`) | a game saved in the middle of the crypt starts with the health left, but the skeletons are back: it is lost now and then | the player is healed all the time, since the test is about saves; 24 of 24 under load |
| `CryptSeedsTest` (2 of 6 runs) | **a mistake in `demo-editor`**, see below | mended in `LevelPlay` |

- **`demo-editor`:** `LevelPlay.makePeace` lets guards and the scripted player pass each other by the `mask` of their
  capsules, but the physics reads that only when it makes a body, and the call of `Physics.refresh` was missing. So the
  guards blocked the player for good when they met in a narrow place. Under load 5 of 8 rounds failed before, 0 of 8
  after. People who play it never noticed: only the script makes peace.

### Deviations
1. **`DockTest` is mended in another way.** The spec's player with a quarter of the damage was tried and does not win
   more: with 4 times the health 15 of 20 games, and one who cannot be hurt wins 25 of 30 and never ends the others. The
   script does not know how to get round the shield bearer and stands before it. So the test does what
   `DepotFight` does: up to 8 tries (it was 3), of which one is won. Even fights were won 20 of 30 times,
   so a false alarm comes about once in 6,000 runs. Each try also has to end, and to keep its points in order.
2. **`Timing.best` is used by new tests and by four that measured once** (`PostListBlendTest`, `BoxSelectTest`,
   `DungeonGeneratorTest`, `SectorGeneratorTest`). The others keep their own loops, which take the best or the median,
   or leave room for a slow day.
3. **Two more helpers beside `Timing`:** `Garbage.fewest` for the allocation tests in the table, and `Workers.first()`,
   which every test that plays with a navmesh calls. The time limits of the worker therefore hold for a worker that gets
   a core, not for a busy computer.
4. **The other scripted games** (`demo-fps`, `demo-fps-hd`, `demo-strategy`, `demo-racing`, `demo-rpg3d`, and also
   `demo-platformer25d`, `ember-shooter`, `tumble-valley`) were run 20 times each on a quiet computer: nothing failed.
   Only beside another build did the two of `demo-rpg3d` in the table fail.
