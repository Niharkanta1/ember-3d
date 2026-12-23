# F3-149 — Colonists, jobs and time controls

- Status: Implemented 2026-12-23
- Phase: 9
- Module / package: `kit.strategy`, `kit.common`
- Depends on: F3-136 (clock, schedules), F3-148
- Tasks: I3-1560

## Goal
People who live by themselves: they get hungry and tired, take the work that is most needed, and carry things where they
are used. The player says what should be done, not who does it, and how fast time goes.

## Scope
- **`Colonist`** (component): needs (food, rest, joy) from 0 to 1 that fall with the hours; skills by kind of work;
  mood, from the needs.
- **`JobBoard`:** jobs with a kind, place, urgency and what they need: carry, build, gather, farm, craft, cook.
  Buildings and constructions put up jobs, colonists take them. A job is reserved by one, and free again when they
  leave or die.
- **Choosing:** what a person must do (eat, sleep) before work; work by the player's priorities for each kind, then
  urgency, skill and distance.
- **`Workplace`** (component): what goes in, what comes out, how long, how many work there; a JSON recipe.
- **Carrying:** goods lie in stores and heaps, a colonist carries one kind at a time.
- **`GameSpeed`** (`kit.common`): paused, 1, 2 and 3 times, on top of `Time.setTimeScale`, with the event
  `SpeedChanged`. When the device is too slow for the speed, it goes back to one it can hold and says so.
- **Notices:** hungry, no work, store full, building without workers; for the screen, with the place to look at.

## Non-goals
Friendships and families, illness, characters with stories, weather that harms, thousands of people.

## API sketch
```java
@PublicApi public final class JobBoard extends EntitySystem {
    public JobBoard(World world, WorldClock clock, EventBus events);
    public int post(String kind, int place, float urgency);
    public void setPriority(String kind, int priority);         // 0 is never, 1 to 5
    public int open(String kind);
}
@PublicApi public final class GameSpeed {
    public GameSpeed(Time time, EventBus events);
    public void set(int speed);                                 // 0 to 3
    public int speed();
}
```

## Performance
60 colonists, 200 open jobs: 0.5 ms a step on the phone, choosing spread over steps. At speed 3 there are three steps a
frame, so the whole simulation must stay within 3 ms a step there. The engine catches up on at most 5 steps a frame
(`EngineConfig.maxCatchUpSteps`), so speed 3 needs at least 36 frames a second.

## Acceptance criteria
1. No job is done twice and none is forgotten, also when workers die, over 10 days without a player.
2. With enough food and beds nobody's need stays at 0; without a farm the notices say so before anyone starves.
3. Raising the priority of a kind of work moves people to it within an hour of the game.
4. Ten days at speed 1 and at speed 3 end with the same stocks, from the same start.
5. Paused, nothing changes, and the camera, building and priorities still work.

## Tests
`JobBoardTest` (1, 3), `ColonyTest` (2, 4), `GameSpeedTest` (5).

## Risks and questions
- Criterion 4 needs everything to run in fixed steps and take its random numbers from one seeded source.
- **Proposed default:** who starves gets weak and works slowly, and leaves after two days; nobody dies of it.

## Implementation notes (2026-12-23)
All criteria are done: 1 and 3 in `JobBoardTest`, 2 and 4 in `ColonyTest`, 5 in `GameSpeedTest`. The times on the phone
are measured with `demo-sim` (F3-152).

- **`ColonistSystem`** lets the people live; `JobBoard` only knows what is to be done, and serves one team. The clock
  belongs to the former.
- **Recipes and food** are in a file of the game (`WorkTypes`): what goes in, what comes out, the kind of work.
- **The player marks trees and rocks** (`JobBoard.mark`); fields and workshops put up their work by themselves, and
  stop when the stores have `until` of what they make.
- **Goods** for a building are paid from the stock when it is placed, as in F3-148; nobody carries them to the site.
  Goods for workplaces are carried from the store, and what is made there is carried back.
- **Whoever dies or leaves** drops what they carry as a `Heap`, and the job is free again. So nothing is lost: over ten
  days with four deaths, 250 wood became 250 planks.
- **Work comes in short pieces:** one round of a recipe, one load, 15 s of building. Between two pieces a colonist looks
  after themselves and after the priorities again. Nobody is called away in the middle.
- **`Comfort`** is a bed or a fire: a need, places, and how fast it fills. Without a bed they sleep on the ground, half
  as well, and a notice says so.
- **`GameSpeed`** goes back by one when more than a tenth of the steps of 2 s was dropped (`Time.droppedFixedSteps`).
  Pause menus keep `Time.setPaused` for themselves.
- **Walking, found here:** units cut the corners of their way too early and could lean on a house for good. Now they cut
  a corner only when they see the next one, and look for a new way when they are stuck for 2 s. Who works or sleeps is
  `Unit.aside`: others walk through, or one person at a bench would close a lane.
