# F3-152 — `demo-sim`: a small colony

- Status: Implemented 2026-12-23
- Phase: 9
- Module / package: `demos/demo-sim`
- Depends on: F3-143, F3-144, F3-148, F3-149
- Tasks: I3-1590

## Goal
The second half of the exit gate: a colony that lives by itself and grows by what the player decides.

## Scope
- **One map,** Birch Valley: forest, stone, a lake and room to build; every tree is a resource that grows again.
- **Eight colonists** at the start, up to 60 when there are beds, food and joy enough.
- **Buildings:** house, store, field, woodcutter, quarry, kitchen, workshop, well, inn, lantern. Goods: wood, stone,
  grain, meals, tools.
- **Seasons** of six days: fields give nothing in winter, so stores decide. The light follows the hour (F3-136).
- **Screen:** speed, date, goods, notices, priorities of work, and for a colonist needs and what they are doing.
- **A goal** for those who want one: 40 people and a full store at the end of the second winter; then it goes on.
- **Saving** at any time and by itself each morning, three slots.
- **Touch** as in `demo-strategy`. **Runs** `--run village|speed` with frame times; `phone-sim.sh`.

## Non-goals
Enemies, trade with others, disasters, several valleys.

## Budgets
On the phone at *Medium*, 60 colonists and 60 buildings: median 16.7 ms and at most 1% over 20 ms by display times at
speed 1 (`village`) and at speed 3 (`speed`). Saving stops no frame for more than 20 ms. A save is at most 300 KB.

## Acceptance criteria
1. A script plays two years to the goal, on the desktop without a window and at speed 3 on the phone for one season.
2. Without any orders the colony of the start lives through the first summer.
3. Saved and loaded in the middle of work, the next ten days end as they do without saving.
4. The map opens in the editor without problems, and F5 plays it.
5. The budgets, or the misses written down.

## Tests
`ColonyPlayTest` (1, 2, 3), the editor check part `sim` (4), the runs (5).

## Risks and questions
- Balance over two winters needs long series; they run without a window.
- **Proposed default:** a colony builder of this size, not a city of thousands.

## Implementation notes (2026-12-23)
**Not reviewed by the developer yet**; nobody has played it by hand. The German text, the end of the second winter on
the screen, and pinching and dragging by real fingers were not looked at.

**Results by criterion**
1. `ColonyPlayTest`: a script plays two years without a window. 33 people live there after the first year, 58 and 900
   meals at the end of the second; the goal is 40 and 150. On the phone `season` built at speed 3 until the first
   summer: 14 people, 20 beds, 173 meals.
2. `ColonyPlayTest`: without orders all eight live through the first summer.
3. **Met only in part.** Right after loading, people, buildings and goods are the same, and a save loaded twice gives
   the very same end. Against the colony that was never saved, the end after ten days is close, not equal: 29 people
   instead of 28. Who does what is not saved, so work is shared out anew and a guest may come a day sooner. The test
   allows 2 people and 1 building of each kind. An exact end would need all ways, jobs and timers in the save.
4. The editor check part `sim` opens the map, puts a field down by hand, plays it with F5 and undoes the change.
5. Phone (RMX3461), *Medium*, release build, pictures on the display, 60 people and 60 buildings, saved meanwhile:

| Run | Median | Over 20 ms | Longest |
|---|---|---|---|
| `village`, speed 1 | 16.7 ms | 0 of 1800 | 17.0 ms |
| `speed`, speed 3 | 16.7 ms | 0 of 1800 | 17.7 ms |
| `season`, 14 people, speed 3 | 16.7 ms | 0 of 1800 | 16.9 ms |

A save has 34 KB. The game's own work has little room left: a median of 14.5 ms of 16.7.

**By touch on the phone** (taps sent by `adb`): new valley, choosing and placing a field, the panels, saving, and
loading that save from the menu.

**Changes in the engine and the kit**
- **`SaveStore.saveLater`** (new): gathering, encoding and writing in three frames. In one frame it took 23 and 42 ms,
  more than the budget allows. A thread would be simpler still, but the guidelines allow only documented ones.
- **`GameSpeed`** went back by one after a single long frame, such as loading. Now two spans of 2 s in a row have to be
  too slow.
- **`GroupMoveSystem`:** two units that met in a lane 1 m wide stood there for days, for each new way started their
  patience again. Units on ways of their own now slip through each other after 2.5 s without progress.
- **`Workplace.closed`**, `JobBoard.save` and `load`, `ColonistSystem.hands`, `save` and `load`, `Colonist.comfort`.

**Decisions**
- "A full store" of the goal is 150 meals. Guests come every second morning, two or three, if there are beds, two meals
  for each and a good mood.
- Runs save into a hidden fourth slot, so that they never write over a game.
- The hills at the rim are at most 6 m high; the camera ended up behind higher ones.
- One more run, `look`, shows each panel, the night, autumn and winter for pictures.
