# F3-136 — A clock, and people with a day

- Status: Implemented 2026-12-23 (I3-1390); approved 2026-12-23 with its defaults ("Approve, start")
- Phase: 7c
- Module / package: `kit.common` (`WorldClock`), `kit.ai` (schedules)
- Depends on: F3-030 (brains), F3-100 (walkers), F3-098 (doors and links), F3-072 and F3-124 (environments)
- Tasks: I3-1390

## Goal
The village lives: the smith works by day, sits in the inn in the evening and sleeps at night, and is in the right
place when the player comes back.

## Scope
- **`WorldClock`** (system): day, hour and minute, so many game minutes a real second. It can be set, sped up and
  stopped, stands still in a pause, says when an hour begins, and is saved.
- **Light by the hour:** environments with the hours at which they begin, changed by `Environments.show(id, seconds)`,
  which there is. Nothing new in the renderer.
- **A schedule** (`schedules/*.schedule.json`): from when, to which place (the tag of a spawn point), what to do there.
  Conditions by day or by world flag, so that a quest can change somebody's day.
- **`Brains.schedule(...)`:** a brain state that walks to the place in time, turns as the spawn point does, and plays
  the clip (sit, hammer, sleep). Conversations and danger interrupt it, and it goes on with what is due *now*.
- **Coming in at any hour:** `Schedules.settle(world)` puts everybody at once where the clock says. Who should be in
  another map is away: not drawn, not in the way.
- **Two never want one chair:** a place with the property `seats` takes so many; further people stand near it.

## Non-goals
Simulating maps that are not loaded, needs such as hunger, jobs with real work, crowds without names, weather, calendars
with months.

## Data model
```json
{ "version": 1, "id": "smith", "day": [
  { "from": "06:30", "place": "forge", "clip": "1H_Melee_Attack_Chop" },
  { "from": "18:00", "place": "inn-table", "clip": "Sit_Chair_Idle", "unless": "lantern.stolen" },
  { "from": "22:00", "place": "smith-bed", "clip": "Lie_Idle" } ] }
```
The last entry lasts until the first of the next day. `if` and `unless` name world flags.

## API sketch
```java
@PublicApi public final class WorldClock extends EntitySystem {    // kit.common
    public WorldClock(World world, EventBus events);
    public float minutesPerSecond = 1f;  public boolean running = true;
    public int day();  public float hour();                        // 0 to 24
    public void set(int day, float hour);
    public WorldClock light(Environments environments, float fromHour, String environment, float seconds);
    public void save(SaveData into);  public void load(SaveData from);
}
@PublicApi public record HourBegan(int day, int hour) {}
@PublicApi public final class Schedule { public String id = ""; }                              // kit.ai, component
@PublicApi public final class Schedules {
    public Schedules(World world, Assets assets, WorldClock clock, WorldFlags flags);
    public void settle();                                          // everybody at their place now
    public String doing(int entity);                               // the place's tag, or "" for away
}
// Brains
public static AiState schedule(Schedules schedules, String onSight);
```

## API review
- **Happy path:** a `Schedule` and a `Walker` in the prefab, `brains.state("day", Brains.schedule(schedules, null))`.
- **Units:** hours from 0 to 24 with fractions; files have "18:30". **Per-frame:** no garbage; a schedule is looked at
  once a game minute.
- **Misuse:** hours out of order, a place that is in no map, an unknown clip: refused or warned about by name. A clock
  put back or far ahead does not play all the hours between: people go to what is due now.

## Acceptance criteria
1. Twelve people go through a day of 24 minutes. Each is at the right place at most two game hours after its time.
2. `settle` at 200 random times gives the same places as letting the clock run there.
3. Somebody stopped by a conversation at 17:59 goes to the inn afterwards, not back to the forge.
4. Nobody stands in another or in a chair that is taken, over ten days.
5. Twelve people with schedules: at most 0.5 ms a step on the phone, walking included.
6. The check finds a place that no map has.

## Tests
`WorldClockTest`, `ScheduleTest` (2, 3), `VillageDayTest` in the demo's core with navmesh and physics (1, 4), editor
check part `people` (6), the phone (5).

## Questions
1. Is one game minute a real second, a day of 24 minutes, right? Default: yes; it is one number.

## Implementation notes (I3-1390, 2026-12-23)
- **`WorldClock` takes the `Time`,** as other systems do that work on no entity. It begins on day 1 at 8. Setting it
  sends no `HourBegan`.
- **`Schedules` is a system,** before the brains: it knows what is due, gives out seats, and takes people away and back.
  It looks once a game minute, and once a second when the clock stands, for a flag may have changed. `nav(backend)` has
  further people stand only where one can walk to.
- **`DayPlan`** is the file, public for the editor. Added to it: `days` (1 to 7 of a week from day 1) for the conditions
  by day, and `by`, the spawn point where somebody leaves the map and comes back. Without `by` they would vanish in the
  middle of the village.
- **Away** means that the entity and its children have no components but `Schedule` and `LevelNode`, as in an
  `EntityPool`. Brains, bodies and pictures need no rule of their own. One comes back in a step, when nobody is in the
  way.
- **Seats** are side by side, 0.9 m apart. Who stands near plays no clip. When a seat gets free, whoever has waited
  longest takes it.
- **The clip** plays on the entity's `AnimationLayer` over the whole body, so it works over a state machine too. When a
  line of a conversation plays a clip (`#anim`), somebody who sits stands from then until the conversation ends.
- **`settle`** leaves out whoever is `Busy`. A character that already walked turns to
  where it should look within a fraction of a second; one that was just loaded looks there at once.
- **Criterion 1:** twelve people in a village of two houses; the last is at their place 1.3 game hours after the time.
  Measured over ten days, nine of them at four times the speed, for which people walk no faster.
- **Criterion 2** compares the places' tags. Who has which seat can differ after a flag has changed.
- **Criterion 5, on the phone (debug build),** a whole step with physics while all twelve walk: 0.31 ms (95 %: 0.54 ms)
  with walkers alone. The schedules and brains are 0.02 ms of it. **In a crowd of `ember-nav` it is 1.1 ms, over the
  limit:** the crowd alone takes 0.8 ms, and 0.6 ms at its lowest quality. The ten days pass without a crowd, so
  villages should do without.
- **`VillageDayTest`** stands in demo-fps, which has a navmesh and physics, until `demo-rpg3d` has a village of its own.
- **The editor** checks files and people and offers the schedules' IDs, tested without a window
  (`DayPlansCheckTest`). The check part `people` in a window comes with I3-1400, which has the first people to show.
- **Checked:** 3,161 tests, 0 failed, 6 skipped; the module checks; four Android debug builds; the editor's window
  checks. The measurement on the phone came from a scene put into demo-fps for the time of the test.
