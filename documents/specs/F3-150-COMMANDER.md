# F3-150 — A computer player

- Status: Implemented 2026-12-23
- Phase: 9
- Module / package: `kit.strategy`
- Depends on: F3-145 to F3-148
- Tasks: I3-1570

## Goal
An opponent who gathers, builds, defends and attacks by the same rules as the player, at three strengths.

## Scope
- **`Commander`:** plays for one team, only through `Orders`, `Building` and `Production`, and sees only what its
  `FogOfWar` shows.
- **A plan in JSON:** what to build in which order, how many workers, what the army is made of, when to attack.
- **Levels of thought,** each at its own pace: economy (once a second), army (twice a second), scouting.
- **Army:** gathers, attacks when it thinks itself stronger than what it has seen, goes back when it is losing, and
  defends its buildings first. Sends a scout, and remembers what was seen and when.
- **Strength:** how quickly it acts, how many orders it gives in a minute, how good its plan is. The hardest gets no
  gifts of resources and no sight through the fog.
- **A drawing for looking into it:** what it wants, what it knows, what it waits for.

## Non-goals
Learning, several fronts at once, alliances, talking to the player.

## API sketch
```java
@PublicApi public final class Commander extends EntitySystem {
    public Commander(World world, int team, CommanderPlan plan, Orders orders, Building building, FogOfWar fog);
    public float skill = 0.5f;                       // 0 to 1
    public String wants();                           // for the drawing and the tests
}
```

## Performance
0.3 ms a step on the phone; no step over 1 ms.

## Acceptance criteria
1. Alone on a map it follows its plan, and has its first army within 5 minutes of the game, from 10 seeds of 10.
2. Against another of the same strength a match ends within 25 minutes of the game in 9 of 10.
3. Skill 1 beats skill 0 in at least 18 of 20 matches, played without a window.
4. It gives no order that its fog does not justify: a hidden building is never attacked before it was seen.
5. Out of money, workers or its main building it does something sensible or gives up; it never stands still.

## Tests
`CommanderTest` (1, 4, 5); `MatchSeriesTest` (2, 3) without a window, a short series with each build and the long one by
hand, as fights in short series have misled us before (F3-131).

## Risks and questions
How much fun it is to play against is judged by playing.

## Implementation notes (2026-12-23)

| Criterion | State |
|---|---|
| 1 Alone it follows its plan | Done: `CommanderTest`, 10 of 10 seeds, at least 6 fighters after 5 minutes |
| 2 Equal matches end | Done: `MatchSeriesTest`, 19 of 20 within 25 minutes; with 30 other seeds 28 |
| 3 The better one wins | Done: skill 1 against 0, 20 of 20; with 30 other seeds 29 |
| 4 It knows only what its fog shows | Done: with a hidden building it gives the very same orders as without, until it sees it |
| 5 It goes on after losses, or gives up | Done: `CommanderTest` |

The long series run with the environment variable `EMBER_LONG_SERIES=1`; each build plays 4 matches of each kind. The
seeds 1 to 20 were used while tuning, the 30 others were not.

**Time:** on the desktop 1 µs a step on average, 0.09 ms at 99.9%; the longest was 0.3 ms, and 1.1 ms once while Java
was still compiling. The phone is measured in `demo-strategy` (F3-151).

- **`CommanderSystem`** lets each commander think on its own step, so two never think in the same one.
- **`CommanderGaveUp`** says that a team has nothing left to win with. Who has won is for the game to say.
- **The longer it waits, the fewer fighters it attacks with,** and it goes all in when it lost its main building or grew
  no more for 150 seconds. Without this, two equals that had used up their wood stood still.
- **Found by the matches:** workers who waited for a place at a used up spot stood in the way of those who carried, and
  a base could jam for good. `GatherSystem` now lets others walk through them, and the commander sends them elsewhere.
- **Skill** is the time between two thoughts, the orders a minute, the number of workers, how many it attacks with and
  when it turns back. The team that began at the lower corner won 7 of the 20 equal matches, and 12 of the 30 others.
