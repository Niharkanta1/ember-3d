# F3-117 — `demo-editor`, navmeshes in the editor, and the budgets

- Status: Approved 2026-12-22
- Phase: 7
- Module / package: `demos/demo-editor`, `ember-editor`
- Depends on: all other specs of the phase
- Tasks: I3-1250
- Requirements: ED-180 to 182, EQ-01 to 08; the phase's exit gate

## Goal
Prove the editor by what is made in it: one level of each kind, played on desktop and phone, with the numbers.

## Scope
**The demo** (`core`, `desktop`, `android`), one title and three levels, all made in the editor from the Synty pack:

| Level | Made with | To do in it |
|---|---|---|
| The House | tiles, prefabs with children, lights, doors | two storeys and a cellar; guards on patrol; find the switch |
| The Crypt | dungeon builder: one map kept from a seed, and *Another* that generates while playing | from the start past a key to the boss's room |
| The Valley | terrain 256 × 256 m, layers, lake, path, forest, grass | walk to the hut on the hill; day and evening environments |

- The player walks with physics (`kit-physics`), guards on navmeshes (`kit-nav`), with effects and trails of F3-120 and
  F3-121, one graph shader, a monitor that shows another room (F3-123), and fog and bloom of the environment files.
- **Without the pack** (a fresh clone): pieces of simple boxes, made by a script and in git, stand in, so builds and
  tests run everywhere. The maps are the same.

**Navmeshes in the editor**
- *Navigation* panel: settings, *Build* on a thread, overlay, *Bake* into the map's `.navmesh` and `nav/bake.json`.
- A map whose navmesh is out of date has a mark. Links are placed by both ends, with their kind (F3-099's words).
- *Test a way:* click two points and see it.

**Rooms and places:** the room and place panels of F3-059 and F3-090 work in the program, checked with Ember Shooter and
Tumble Valley.

**Budgets**
- A scripted editor run measures EQ-01 to EQ-04 and writes a table.
- A phone script (`dev/phone-budgets.sh`) plays the three levels, with section 6's limits.

## Non-goals
A whole game; art beyond the pack.

## Performance
The limits of `EDITOR_REQUIREMENTS.md` section 6. On the phone each level holds 60 frames a second: median at most
16.8 ms, at most 1% of frames over 20 ms.

## Acceptance criteria
1. The three levels are played through on desktop and the phone.
2. No level file was changed by hand (each opens and saves without a difference).
3. The Crypt's *Another* gives 20 dungeons that can each be finished, by a scripted walker.
4. EQ-01 to EQ-08 measured and written down; misses are named and decided by the developer.
5. A clone without the pack builds and passes all tests.
6. Every other game and demo builds, passes its tests and opens in the editor.

## Tests
`HouseWaysTest`, `CryptSeedsTest`, `ValleyWaysTest`, `DemoAllocationTest`, `NavigationPanelTest`, `NoPackTest`, and both
scripted runs.

## Risks and open questions
1. The Synty licence keeps sources in the team. Built games may usually contain the models, but the developer should
   read the licence before sharing an APK of this demo.
2. The developer builds one small level by hand with guide chapter 07 beside them: the true test of ease (success 2).
