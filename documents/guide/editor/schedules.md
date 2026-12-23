# People with a day

The smith works in the morning, sits in the inn in the evening and sleeps at night. A JSON file says when he is where;
the game takes him there. There is no panel for schedules: you write the file in a text editor, put the places into maps
here, and the editor looks for mistakes.

**To try it:** the eight people of `demo-rpg3d` have theirs in `schedules/`. Play the map `hollow` with **F5** and press
`T` to let an hour pass. The days of the miller, the child and the guard change with the end of the main quest.

## 1. Write a schedule
Make `schedules/smith.schedule.json` in the game's assets and put it into the manifest as type `json`:

```json
{ "version": 1, "id": "smith", "day": [
  { "from": "06:30", "place": "forge", "clip": "Hammer" },
  { "from": "09:00", "place": "church", "days": [7] },
  { "from": "18:00", "place": "inn-table", "clip": "Sit", "unless": "lantern.stolen", "by": "inn-door" },
  { "from": "22:00", "place": "smith-bed", "clip": "Lie" } ] }
```

| Key | What it says |
|---|---|
| `from` | When it begins, from `00:00` to `23:59`, in order. The last entry lasts until the first of the next day |
| `place` | The tag of a spawn point |
| `clip` | An animation that loops while he is there. Optional |
| `if`, `unless` | The name of a world flag that must be true, or must not be. So a quest can change somebody's day |
| `days` | Only on these days of a week: 1 to 7. Day 1 of the game is a 1, day 8 as well |
| `by` | For a place in another map: the spawn point he leaves by, and comes back by. Without it he vanishes where he stands. With `by` and no `place` he is indoors: gone through that door until the next entry |

When two entries are due, the later one in the file counts.

## 2. Put the places into maps
Add a spawn point for each and give it the place's name as its tag. People stand on it and look as it does.

- **For more than one,** choose the spawn point and add `seats`, say `3`, under **Properties for the
  game**: they sit side by side, 0.9 m apart. Or make several spawn points with the same tag.
  Whoever finds them all taken stands near, without the clip, and takes a seat
  when one gets free.
- **Put it where one can walk to.** If a chair or bed is in the way, people stop up to 1 m before the spot and play the
  clip there. So leave the solid shape off a chair that somebody shall sit on.
- **Doors** need room: with the usual navmesh settings a gap of 1.6 m is closed, 2.4 m is open.

## 3. Give somebody the schedule
In the prefab, or on the object, add `Schedule` and choose its `id` from the list. It also needs `Brain` with the state
that your game calls it by (`day` below), `Walker` and `Intent`, and an `Animator` for clips.

Somebody who is seen in two maps stands in both with the same schedule. In each map they are only there when their place
is.

## Warnings
The **Map** panel lists them under *warning(s)*. Mistakes in files are shown whatever map is open.

| The warning says | Do this |
|---|---|
| no map has a spawn point "..." | Correct `place` or `by`, or put a spawn point with this tag into a map |
| from must be an hour such as 06:30 | Write hours and minutes |
| ... is earlier than the entry before | Put the entries in order |
| the schedule "..." is in another file too | Give each file its own `id` |
| there is no schedule "..." without mistakes | Choose another `id`, or mend the file: its mistakes are listed too |
| the model "..." has no clip "..." | Correct `clip`; the names are offered at `Animator.clip` |
| ... but no Brain, Walker or Intent | Add the component |

A file with a mistake in it stops the game, with all of its mistakes named; a place that no map has does not: the person
is then away.

## In your game
```java
AiKit.register(registry);                                              // with the other components

WorldClock clock = new WorldClock(world(), context.time(), context.events());
world().addSystem(clock);
clock.light(context.renderer().environment(), 6f, "env.day", 20f)      // over 20 seconds
        .light(context.renderer().environment(), 19f, "env.night", 30f);
Schedules schedules = new Schedules(world(), context.assets(), clock, flags).nav(backend);
world().addSystem(schedules);
world().addSystem(new BrainSystem(world()).state("day", Brains.schedule(schedules, null)));
// ... then the walkers, characters and physics
clock.load(data);                                                      // or clock.set(1, 8f)
schedules.settle();                                                    // everybody is where they belong
```

- **How fast time goes:** `clock.minutesPerSecond` is 1, so a day is 24 minutes. `clock.running = false` stops it.
- **Waiting or sleeping:** `clock.set(day, hour)`, then `schedules.settle()`. Without `settle` they walk there.
- **Saving:** only the clock and the flags. Where people are follows from them.
- **`HourBegan`** is sent at each full hour while the clock runs, for example to close a shop.
- **Interrupting:** a conversation holds people, and so does another state of the brain. Give `Brains.schedule` the name
  of a state to change to when they see an enemy. Afterwards they go on with what is due then.
- **Who is away** still exists, but has nothing except its `Schedule`: ask `world.has(...)` before you use its other
  components. `schedules.doing(entity)` is the tag of the place, or `""`.
- **With few people, leave `CrowdAgent` off.** Twelve people walking took 0.3 ms a step on the test phone without it and
  1.1 ms with it.
