# F3-152 — `demo-sim`: a small colony

- Status: Ready; approved by the developer 2026-12-23 with the proposed defaults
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
