# F3-151 — `demo-strategy`: a skirmish

- Status: Implemented 2026-12-23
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

## Implementation notes (2026-12-23)
**Not reviewed by the developer yet**; nobody has played it by hand. The menus after a match, the German text, and
walls and gates put down by hand were not looked at in pictures.

**Results by criterion**
1. `MatchPlayTest`: the better player wins on both maps without a window, on Twin Fords after 501 s of the match and on
   High Pass after 573 s. On the phone a scripted player won after 478 s.
2. The editor check part `strategy` opens both maps, puts gold down by hand, plays both with F5 and undoes the change.
3. `MatchPlayTest` saves a match on the way, loads it and goes on. Loading by the menu was not tried.
4. `phone-strategy.sh build`: a script taps the screen, with no other input. The site stands, five swordsmen are ready
   after 92 s, and the other side is hit after 116 s. This is a run on the phone; `MatchPlayTest` has only the march.
5. Phone, *Medium*, display times. `crowd`, 210 units: median 16.7 ms, 0.78 % over 20 ms, longest 33.6 ms. `match`: no
   picture of 1800 over 20 ms, but with only 43 and 11 units while it was measured. Desktop with 499 units: median
   5.6 ms, 99 % below 6.7 ms, longest 11.8 ms.

A map is ready after 0.7 to 0.8 s on the phone and 0.65 s on the desktop.

**Deviations**
- **The release build is measured,** as in S3-05. In the debug build 3.7 to 25 % of the pictures were late.
- **Units go to a coarser model sooner** (`DetailLevels`: `middleBelow` 0.3, `farBelow` 0.14). Triangles decide on
  the phone.

**Mistakes in the engine and the kit that the demo brought to light, now mended**
- A long way round was given up: a group measured it against the straight line it had walked by before its field was
  ready, and stopped on the way (`GroupMoveSystem`; `aLongWayRoundIsNotGivenUp`, `fiveSwordsmenMarchToTheOtherSide...`).
- `SelectionRings` could not be constructed.
- A `GroundShade` set in `Scene.enter` was cleared at the first frame.
- A finished building lacked its last health point.

**Added:** `tinted` 2 in `ember.toon` (the vertex colour's alpha is the share of the tint), `Buildings.placeSite` and
`clear`, `Stock.set`, `ProductionSystem.restore`, `Production.place(Vector2)`, `EMBER_BUILD=release` for
`phone-fps.sh`.

**Tests:** the whole suite, 3307 tests, 0 failed, 6 skipped; module and release checks and seven Android builds pass.
