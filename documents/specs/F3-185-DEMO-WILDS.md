# F3-185 — `demo-wilds`: one kilometre without a loading picture

- Status: Ready; approved by the developer 2026-12-28 with the proposed answers
- Phase: 11, part C, and the phase's gate
- Module / package: new `demos/demo-wilds` (core, desktop, android)
- Depends on: F3-183, F3-184; gains from F3-178 and F3-179
- Tasks: I3-1900

## Goal
A land of 1 × 1 km (8 × 8 pieces of 128 m) made in the editor, crossed on foot and by car, on the desktop and the
phone. It proves F3-183's limits and gives the guide its example.

## Scope
1. **The land:** hills, a lake, a wood, a road round it, two small villages, a ruin on a hill that is seen from
   everywhere.
2. **Something to do:** five beacons to light, in any order; a list on the HUD, an arrow at the picture's edge. Lit
   ones are seen from afar and stay lit.
3. **On foot and by car:** the figure and follow camera of `demo-platformer3d`, a car of `kit.vehicle`; getting in and
   out at any place.
4. **People and enemies:** villagers with a round to walk; a few enemies at the ruin who hunt over navmesh tiles that
   are loaded as one goes.
5. **Saving** anywhere: place, car, beacons, opened chests.
6. **Scripts:** `--run drive` (round the road twice), `--run walk` (all beacons), `--run far` (back and forth over the
   same edges), with a phone script as `demo-navmesh` has.

## Non-goals
Quests with conversations, day and night (the parts exist; they would cost what is to be measured), traffic, playing
together.

## User-facing behaviour
As the scope says. Settings: how far one sees, graphics level.

## API sketch
None: the demo uses the engine and the kits. What it has to write that a second game would need is named in its notes.

## Data model
`land.wilds`, 64 maps with their terrains, prefabs from low-poly shapes made by script. **Nothing from the Synty
pack:** the repository is public.

## Dependencies
None new. Cars need `ember-physics`, so Android 10 and later.

## Lifecycle/resource ownership, error handling
As in the other demos.

## Performance considerations
F3-183's limits, middle one of three phone rounds of each script, two minutes each. The files of the land stay under
40 MB in the APK.

## Worked example
The guide chapter builds a land of 4 × 4 pieces, step by step.

## Acceptance criteria
1. The three scripts end by themselves on the desktop and the phone, within the limits or with what is missed named.
2. No loading picture after the first. No one falls through the ground at 25 m/s, also right after loading a save.
3. Lit beacons and opened chests are kept over a kilometre and over a restart.
4. The developer plays it once through (about 10 minutes).

## Tests
`WildsRunTest` (walks without a window: beacons, saving, edges), `WildsLandTest` (the tools' check finds nothing), an
editor check part `wilds`.

## Risks and open questions
1. **64 maps by hand are much work.** They are made by a script and the editor's tools, and mended by hand where it
   shows.
2. **Repository size:** 64 terrains of 128 m are about 5 MB.
