# ADR3-007: Module structure; kits split by feature, not by genre

- Status: Accepted (the developer, 2026-11-30; first proposed 2026-11-29)
- Date: 2026-11-30

## Context
Ember2D's module rules kept the engine free of genre code and optional native libraries. The first draft of this ADR
grouped gameplay code by genre (`kit-platformer3d`, `kit-shooter`, `kit-rpg`, ...). The developer pointed out that
genres share features: a platformer may want an inventory, an RPG may want platformer moves. Genre kits would
bundle unrelated features and force games to take all of them.

Android release builds run R8, which removes classes a game does not use. So, for plain Java code, one module with
many packages costs a phone nothing. Separate modules matter for native libraries and optional engine modules.

## Decision
- **`ember-core`** holds the engine packages (`ARCHITECTURE.md`), with no genre words.
- **Optional engine modules with natives or large libraries:** `ember-bullet` (Phase 5) and `ember-nav` (Phase 6).
- **`kit-gameplay`,** one module of feature packages `dev.ember3d.kit.<feature>`, for example `common`, `character`,
  `combat`, `ai`, `stats`, `inventory`, `interaction`, `procgen`, later `quests`, `dialogue`, `vehicle`,
  `selection`. A package is added when a phase needs it.
  - Each feature depends on `ember-core` and `kit.common` only.
  - A feature that joins two others (for example `equipment`: inventory and stats) is its own package, and its
    allowed dependencies are listed in `ARCHITECTURE.md`. No cycles.
  - Features talk through events and small component interfaces in `kit.common`, not by calling each other.
- **Bridge modules** join kit features to an optional engine module, for example `kit-bullet` (characters and
  vehicles on Bullet) and `kit-nav` (AI on navmeshes).
- **Genres are templates,** not modules: `tools/new-game` offers genre templates that pick features (for example
  "top-down shooter": character, combat, ai, procgen).
- **Games** live in `games/<name>` (core, desktop, android) and may use any engine module and kit. Demos live in
  `demos/<name>`. Kits and engine modules never depend on games or demos.
- **Enforced by ArchUnit and the root build's module check,** carried over from Ember2D. ArchUnit checks the
  package rules inside `kit-gameplay`.

## Alternatives
1. **Genre kits** (the first draft): easy to name, but forces bundles and duplicates features across genres.
2. **One Gradle module per feature:** the strongest separation, but a dozen modules, slower builds and more
   configuration for no gain on Android.
3. **Everything in `ember-core`:** no kit boundary; genre-flavoured code would leak into the engine.

## Consequences
- **Every new package or module** updates the rules in the same change.
- **Desktop builds** carry the whole `kit-gameplay` jar; it is plain Java and small.
- **A feature's third-party library** (for example blade-ink for `kit.dialogue`, gdx-ai for `kit.ai` if used) becomes
  a dependency of `kit-gameplay`; R8 removes it from Android builds that do not use the feature. A library with
  natives always gets its own module.

## Impacted specifications
`ARCHITECTURE.md`, `PROJECT_STRUCTURE.md`, the root build's module check, I3-080, I3-070 (`new-game` templates).
