# F3-151 — `demo-strategy`: a skirmish

- Status: Ready; approved by the developer 2026-12-23 with the proposed defaults
- Phase: 9
- Module / package: `demos/demo-strategy`
- Depends on: F3-143 to F3-148, F3-150, F3-117 (level scenes)
- Tasks: I3-1580

## Goal
The first half of the exit gate: a whole match against the computer, on desktop and phone.

## Scope
- **Two maps** in the editor's formats: **Twin Fords**, small, a river with two crossings; **High Pass**, larger, with
  hills. Made by script from a few numbers, then open to changes in the editor.
- **One people** in two colours: worker, swordsman, archer, rider and ram; main house, house, barracks, range, stable,
  tower, wall and gate. Two resources, wood and gold.
- **A match:** menu for map, strength and colour; gather, build, fight; won when the other has no main house and cannot
  build one. Result with a few numbers of both sides.
- **Screen:** resources, the selected units and their orders, what a building makes, small map with a click to go there,
  groups, notices of attacks.
- **Touch:** everything by fingers, with buttons for orders and groups.
- **Saving** a running match, one slot.
- **Runs** `--run crowd|match|build` with frame times; `phone-strategy.sh`.

## Non-goals
A campaign, several peoples, playing against people, rankings.

## Budgets
On the phone at *Medium*: median 16.7 ms and at most 1% over 20 ms by display times, with 200 units on the map
(`crowd`) and in a match (`match`). Loading a map at most 5 s. Desktop: 500 units at 60 frames a second.

## Acceptance criteria
1. A script plays a match to the result, on desktop and phone: it wins against skill 0.
2. Both maps open in the editor without problems, and F5 plays each.
3. A match saved and loaded goes on with the same units, orders, stocks and fog.
4. A script that uses only touches builds a barracks, makes five swordsmen and attacks with them.
5. The budgets, or the misses written down.

## Tests
`MatchPlayTest` (1 without a window, 3, 4), the editor check part `strategy` (2), the runs (5).

## Risks and questions
**Models.** The dummy and pieces made by script, in the look of `demo-rpg3d`, need no download. A free pack (CC0) would
look better; its name and size would be told, and nothing loaded without a yes. **Proposed default:** no download.
