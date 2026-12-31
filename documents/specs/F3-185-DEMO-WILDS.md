# F3-185 — `demo-wilds`: one kilometre without a loading picture

- Status: Implemented 2027-01-01, not reviewed (approved 2026-12-28 with the proposed answers)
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

## Implementation notes (2027-01-01)
**Built**
- `demos/demo-wilds/make_wilds.py` makes the land: 64 pieces with hills, a lake, woods, a road of about 2.3 km, two
  villages, the ruin on its hill, 3,753 trees, the environment and the prefabs. Its first lines say in which order the
  script, the editor's format and `bakeLand` are run. The pieces open in the editor as any others.
- `Wilds` has the game without picture and input, so tests, scripts and people play the same: what comes and goes with
  the pieces, getting in and out, beacons, chests, saving. `WildsScene` has the picture, `Run` the three scripts.
- Six chests; the ruin's five skeletons hunt over tiles that are built while one walks.
- `tools/dev-scripts/phone-wilds.sh`; the editor check part `wilds`.

**Measured** (limits in brackets)
| | `drive` | `walk` | `far` |
|---|---|---|---|
| Phone: pictures over 20 ms (2%) | 0.03% | 0.26% | 0.01% |
| Phone: longest picture | 33.4 ms | 50.1 ms | 33.5 ms |
| Phone: memory at the end (300 MB) | 274 MB | 226 MB | 243 MB |
| Phone: longest loading in a frame (4 ms) | 8.6 ms | 8.5 ms | 20.7 ms |
| Phone: longest navmesh step in a frame | 9.0 ms | 15.9 ms | 17.3 ms |
| Desktop: pictures over 20 ms (0.5%) | 0% | 0% | 1 of 21,717 |
| Desktop: longest picture | 11.2 ms | 16.1 ms | 30.0 ms |
| Desktop: longest loading in a frame (2 ms) | 5.8 ms | 6.4 ms | 9.3 ms |
| Pieces at once, at most (phone 9 to 16) | 14 | 14 | 14 |

The phone (RMX3461) with a release build at *Medium*: two minutes of each script by its display's times, the middle one
of three rounds; the longest steps are the worst of the rounds that told them apart (one of `drive`, two of the
others). The desktop (RTX 4070, *High*): one round each.

- **Missed:** no single frame may load for more than 4 ms on the phone and 2 ms on the desktop; about 1 frame in 100 on
  the phone does, and a few of tens of thousands on the desktop. A step that has begun is not broken off, and the
  settings allow 3 ms. No picture is late by it, so it was left as it is.
- **Pieces:** at most 14 with the usual view of 160 m, on the desktop too, where 25 to 49 were expected. 240 m in the
  settings loads more; that was not measured.
- **Size:** the land's files are 1.9 MB (40), all assets 6.6 MB, the release APK 21 MB.

| Criterion | Result |
|---|---|
| 1. The scripts end, within the limits or named | Yes; the loading of single frames is missed, see above |
| 2. No loading picture, nobody falls | No place without ground in any run, on foot or at 25 m/s, and nobody fell; also after loading a save (`WildsRunTest`) |
| 3. Beacons and chests are kept | Over more than a kilometre and a restart (`WildsRunTest`) |
| 4. The developer plays it once | **Open** |

**Deviations**
- The land is made by a script alone. Nothing was made by hand in the editor.
- The figure and the fights are those of `demo-rpg3d` made simpler, not the figure of `demo-platformer3d`.
- When somebody does come where no ground is loaded, the game loads it at once and stands still for a moment. The
  scripts count that; it did not happen.

**What a second game would need,** and has to write itself today:
1. `RoadDriver`, a driver along a road without a race. `kit.vehicle` has only race drivers.
2. Things that belong to no piece but must go when their ground goes, as the parked car: `Wilds.car`.
3. A goal further off than the loaded navmesh: the script walks from point to point.
4. `FightSystem` and `Fighter` are in two demos now.

**Checked:** `gradlew -q check assembleDebug --continue` of 2027-01-01: exit 0, 3,829 tests, 0 failed, 6 skipped.
Pictures `F3-185-village.jpg` and `F3-185-car.jpg`; the editor check part `wilds` passes.
