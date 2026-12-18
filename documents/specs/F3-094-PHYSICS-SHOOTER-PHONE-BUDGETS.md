# F3-094 — Phone budgets for the physics shooter

- Status: Draft at template depth 2026-12-18, written with the rest of Phase 5b's specs (F3-076 to F3-094) for one
  review by the developer
- Phase: 5b
- Module / package: the game (`games/<name>`), and fixes in whichever module a measurement points at
- Depends on: F3-052 (Phase 4's phone budgets, the profile build and overlay), F3-083 (graphics levels), F3-091 to
  F3-093; every budget written in F3-076 to F3-090
- Tasks: I3-980

## Goal
Measure the **whole game on the phone in release builds**, three times each, against the budgets the specs set; fix
what misses or, where a fix is not worth it, lower the graphics level's values with the developer's agreement; and
**write the limits by graphics level into the specs**, so later sectors and games know them.

## Scope
- **Builds:** release and profile (F3-052: as release, signed with the debug key, with the overlay). Every number below
  from release or profile, three rounds each on the developer's phone (the one used since Phase 4), at `MEDIUM`, and a
  shorter check at `LOW` and `HIGH`.
- **Scripted runs** (no hands, input from a script as in earlier phone runs):
  1. **Walk** through the sector from the start to the boss's arena along the paths, jumping the passages (streaming,
     ground, cover, water, props, no enemies);
  2. **Fights:** three area fights at the enemy limit (24), with explosions, breaking and ragdolls;
  3. **The boss** fight with its barrels and platforms;
  4. **Standing still** in the densest jungle area, behind trees (the see-through window).
- **What is measured** (the overlay's numbers and the engine's counters, logged):
  - frames: median, 95th percentile, share over 20 ms, worst;
  - the physics step: median and worst; moving bodies at once; ragdolls at once;
  - making areas: worst step of each kind (heights, mesh, collision, scatter, cover, places, grid);
  - draw calls, culled objects; memory (resident, Java heap) at the start and after the run;
  - saving and loading times.
- **The budgets** (from GD3-002 and the specs):

  | At `MEDIUM` on the phone | Budget |
  |---|---|
  | Frame | 60 fps median (≤ 16.7 ms), at most 1% over 20 ms, worst ≤ 50 ms outside loading |
  | Physics step | ≤ 3.5 ms median with 150 moving bodies and 3 ragdolls (S3-09) |
  | Making an area | every step ≤ 2 ms (S3-10) |
  | Moving bodies / ragdolls / enemies | 150 / 3 / 24 at once |
  | Draw calls | ≤ 250 (S3-07) |
  | Memory | no growth over a 10-minute run beyond 5 MB |
  | Saving / loading a save | ≤ 5 ms / ≤ 50 ms |

- **Fixes:** a miss is first traced (overlay, counters, a profile capture) and fixed in the module at fault with its
  own test, inside this task if small, or as a proposal for a task if not. Where the fix is a lower setting, the
  developer agrees before it is set.
- **Writing it down:** a table of limits by graphics level in this spec and in F3-083, and each spec whose budget was
  measured gets its number in its notes.

## Non-goals
- Other phones than the developer's (the API 29 emulator is started once to see the game starts, not measured).
- Battery and heat over long sessions (noted if seen).

## User-facing behaviour
The game runs smoothly on the phone at its default level, also in fights with blasts and ragdolls.

## API sketch
No new API. If a counter the scripts need is missing (for example ragdolls at once), it is added to the overlay's
debug line (`ember-devtools`), not to public API.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** n/a.
- **Names:** n/a.
- **Units and conventions:** milliseconds, megabytes.
- **Per-frame calls:** the counters cost no allocation (as F3-052's overlay).
- **Cost:** n/a.
- **Internal state:** n/a.
- **Misuse:** n/a.

## Data model
Logs of each round kept beside the spec as text (no personal data; captures viewed before they are kept, only the
game's own screen).

## Dependencies
`tools/dev-scripts/` for phone runs (its README).

## Lifecycle/resource ownership
n/a.

## Error handling
n/a.

## Performance considerations
This task is the measurement; its budgets are the table above.

## Worked example
A round's summary line as written into the notes:
`walk, MEDIUM, round 2: frames 15.9 / 18.2 / 0.4% / 31 ms; physics 1.9 / 3.1 ms; area steps ≤ 1.8 ms; calls ≤ 141; memory +0.6 MB`

## Acceptance criteria
1. All four runs measured three times at `MEDIUM` on the phone, and once at `LOW` and `HIGH`; the table is in the
   notes with every number.
2. Every budget above met at `MEDIUM`, or the developer has agreed to the changed value and it is written down.
3. The limits by graphics level are in F3-083 and here.
4. No regression in Ember Shooter's budgets (F3-052's run, once).

## Tests
The scripted runs (their scripts kept in the game's dev folder); any fix's own unit test.

## Risks/open questions
1. **The ground's pixels** (S3-11) are the largest unknown; F3-083 measures them first, so this task should find the
   frame already near the budget.
2. **Ragdolls and explosions together** may push the physics step over 3.5 ms in the worst frames; ragdoll limits by
   level are the lever.
