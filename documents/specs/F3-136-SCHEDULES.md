# F3-136 — A clock, and people with a day

- Status: Draft 2026-12-23, at template depth, for the developer's review ("Write 7c specs")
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
