# ADR3-009: The first game drives the roadmap

- Status: Accepted (the developer, 2026-11-30)
- Date: 2026-11-30

## Context
The roadmap of 2026-11-29 added one or two genres per phase, nine genres in ten phases, with a demo for each. That
spreads the work thin and delays the first finished game. On 2026-11-30 the developer chose one game to build first:
- **Genre:** an original top-down roguelike shooter (own name, characters and art; a working title is still to be
  chosen).
- **Look:** cartoon shading with outlines (ADR3-010).
- **Combat:** twin-stick aiming, heavy enemy fire with readable patterns to dodge, and bullet holes and damage on
  walls and props.
- **Players:** single player. Co-op is a later candidate; online play stays a non-goal.
- **World:** procedurally generated and persistent. Each save has one world built from a seed; cleared rooms, opened
  doors, destroyed props and taken loot stay that way across runs and sessions (ADR3-006).
- **Platforms:** desktop and Android from the start: keyboard and mouse, gamepad, and two touch sticks.

## Decision
- **The first game is the main client of Phases 1–4.** Engine and kit features are built in the order this game
  needs them, and each phase demo is a step towards it (`ROADMAP.md`).
- **The other genres follow in Phase 5 onwards**, in the order of the old roadmap. They are not dropped.
- **Game code first, extraction later:** rules that only this game needs (its run structure, its upgrade tree, its
  enemy roster) live in the game's own module under `games/`. When a later game needs the same thing, it is moved
  into a kit as an extraction task (`SPEC_DRIVEN_WORKFLOW.md`), not designed up front.
- **Engine features stay genre-free.** Generic parts the game needs (toon shading, decals, instancing, planar
  collision, grid navigation, seeded generation) go into `ember-core` or the kits, with no genre words
  (`CODING_GUIDELINES.md`).
- **The game gets its own spec set** (game design spec `GD3-001`), written at the start of Phase 2, separate from the
  engine feature specs.

## Alternatives
1. **Keep the genre-per-phase roadmap:** broader engine coverage early, but no finished game for a long time, and
   features designed without a real client.
2. **Build the game first and the engine later from it:** fastest to a game, but engine and game code would tangle;
   the spec-driven split between engine, kits and game would be lost.

## Consequences
- **Roadmap rewritten** (`ROADMAP.md`, `IMPLEMENTATION_PLAN.md`): Phases 1–4 lead to a vertical slice of the first
  game; physics with Bullet, animation layers, navmeshes and the editor move later.
- **Bullet and recast4j are deferred** (ADR3-005, ADR3-008); the first game uses planar collision and grid
  navigation.
- **Phase 0 is unchanged** except that spike S3-01 may run alongside it, and the Ink dialogue port moves to the RPG
  phase.
- **A new top-level folder `games/`** holds real games; `demos/` stays for small feature demos.

## Risks
- **Bias towards one genre:** engine APIs could quietly fit only a top-down shooter. Each engine spec states which
  later genres it must still serve, and reviews check for genre words.
- **Scope of the game itself:** roguelikes grow without end. The game design spec fixes a vertical-slice scope
  (Phase 4) before content work starts.

## Open questions for the game design spec (not for this ADR)
- **Death in a persistent world:** what does a run's end reset? (For example: the player returns to a safe room;
  cleared rooms stay cleared; new sectors open; or some rooms repopulate over time.)
- **Camera:** fixed angle or rotatable, perspective or orthographic.
- **Working title** and art direction references (original).

## Impacted specifications
`ROADMAP.md`, `IMPLEMENTATION_PLAN.md`, `VISION.md`, `ARCHITECTURE.md`; ADR3-003, ADR3-005, ADR3-006, ADR3-007,
ADR3-008; future specs F3-0xx of Phases 1–4 and `GD3-001`.
