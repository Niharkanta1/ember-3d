# F3-142 — `demo-racing`: two tracks

- Status: Written 2026-12-23 for Phase 8 under the developer's standing approval ("proceed with the implementation
  without the approval. choose recommended defaults", 2026-12-23); not reviewed by them yet
- Phase: 8
- Module / package: `demos/demo-racing`
- Depends on: F3-138 to F3-141, F3-117 (level scenes)
- Tasks: I3-1450

## Goal
The exit gate's demo: races against five drivers on two tracks, on desktop and phone, with keys, pad or fingers.

## Scope
- **Two tracks,** maps in the editor's formats, made by `make_tracks.py`: **Harbour Ring**, flat, wide bends and one
  tight one; **Pine Pass**, hills, a jump and narrow bends, in the evening. The script builds road, kerbs, land and
  barriers from the points in the maps, so that a track changed in the editor can be built again.
- **Cars** made by the same script: one shape in six colours; three set-ups to choose from (even, fast, grippy).
- **A race:** menu for track, car, laps and skill; countdown; lap, place, time, speed and a small map; result list; best
  time a track kept.
- **Touch:** stick for steering, buttons for gas, brake, hand brake, view and back on the track; gas by itself as a
  setting.
- **Sound:** engine by revs, tyres, bumps, countdown; made by script as `demo-arena`'s are.
- **Runs** `--run harbour|pass|crowd` with frame times: a driver drives the player's car; `phone-racing.sh`.

## Non-goals
Championships, unlocking, damage, weather, several players.

## Budgets
60 frames a second on the phone at *Medium*: median 16.7 ms and at most 1% over 20 ms by display times with six cars, at
the start (`crowd`) and over a lap of each track. Loading a track: at most 5 s on the phone.

## Acceptance criteria
1. A script drives three laps on both tracks to the result list, on desktop and phone.
2. Both tracks open in the editor without problems, and F5 plays each.
3. The best time is kept after a restart.
4. A script that steers through the touch controls gets round.
5. The budgets, or the misses written down.

## Tests
`RacePlayTest` (1 without a window, 3, 4), the editor check part `racing` (2), the runs (5).
