# Technical Decisions

## Decisions
| ID | Decision | Status | Record |
|---|---|---|---|
| D3-001 | libGDX with gdx-gltf as the base | Accepted (developer, 2026-11-29) | `adr/ADR3-001-LIBGDX-GLTF.md` |
| D3-002 | Ember3D starts as a copy of Ember2D's reusable code | Accepted (developer, 2026-11-29) | `adr/ADR3-002-FORK.md` |
| D3-003 | The runtime first, the visual editor in a later phase | Accepted (developer, 2026-11-29); amendment 1 (Blender add-on and in-game editing first) accepted 2026-11-30 | `adr/ADR3-003-RUNTIME-FIRST.md` |
| D3-004 | Desktop and Android; LOW_POLY and SEMIREALISTIC tiers | Accepted (developer: platforms 2026-11-29, tiers 2026-11-30; minSdk 29 with physics 2026-12-16) | `adr/ADR3-004-PLATFORMS-TIERS.md` |
| D3-005 | Planar collision first; physics through Jolt (xJolt) in `ember-physics` from Phase 5 | Accepted (developer, 2026-11-30; amended 2026-12-16) | `adr/ADR3-005-BULLET.md` |
| D3-006 | Levels and room modules from Blender; seeded, persistent worlds | Accepted (developer, 2026-11-30) | `adr/ADR3-006-CONTENT.md` |
| D3-007 | Module structure; kits split by feature, not by genre | Accepted (developer, 2026-11-30) | `adr/ADR3-007-MODULES.md` |
| D3-008 | Grid navigation and flow fields first; navmeshes through recast4j from Phase 6 | Accepted (developer, 2026-11-30) | `adr/ADR3-008-NAVIGATION.md` |
| D3-009 | The first game (an original top-down roguelike shooter) drives the roadmap | Accepted (developer, 2026-11-30) | `adr/ADR3-009-FIRST-GAME.md` |
| D3-010 | Cartoon shading and inverted-hull outlines | Accepted (developer, 2026-11-30); amended by ADR3-011 (accepted 2026-12-04) | `adr/ADR3-010-TOON-RENDERING.md` |
| D3-011 | A shader and material system for any game shader (shader assets, chunks, materials, frame graph, post effects, effects library) | Accepted (developer, 2026-12-04) | `adr/ADR3-011-SHADER-SYSTEM.md` |
| D3-012 | Android sound effects and music are driven from one worker thread | Accepted (2026-12-15, session approval) | `adr/ADR3-012-ANDROID-SOUND-THREAD.md` |
| D3-013 | The map and prefab editor comes before Phase 5, inside the game's dev build; maps are JSON files | Accepted (developer, 2026-12-15) | `adr/ADR3-013-EDITOR-FIRST-PART.md` |
| D3-014 | The editor is a program of the engine that loads games and demos; tiles and terrain are files of their own | Accepted (developer, 2026-12-22) | `adr/ADR3-014-EDITOR.md` |
| D3-015 | Clustered forward lighting on the semirealistic tier | Accepted (developer, 2026-12-23, after S3-06) | `adr/ADR3-015-CLUSTERED-FORWARD.md` |
| D3-016 | Large lands are grids of ordinary maps, loaded round the player, with one baked far view | Accepted with F3-183 (developer, 2026-12-28); its numbers of 2027-01-01 not reviewed yet | `adr/ADR3-016-LANDS-OF-MAP-PIECES.md` |

## Dependency register
Only these may appear in `gradle/libs.versions.toml`. Anything else needs an ADR and the developer's approval.

| Dependency | Used by | Purpose | Status |
|---|---|---|---|
| libGDX 1.14.x (core, LWJGL3 and Android backends, FreeType, headless for tests) | all | platform | in use (all, backends since I3-050) |
| gdx-controllers 2.2.x | `ember-core`, launchers | gamepads | in use |
| JUnit 6, AssertJ, ArchUnit | tests | tests and architecture rules | in use |
| imgui-java 1.92.7.1 (with the LWJGL 3.4.1 pin it needs) | `ember-devtools`, `ember-editor`; the pin also in `ember-desktop` | dev tools | in use (I3-060) |
| blade-ink 1.2.1 (`com.bladecoder.ink`, Apache 2.0) | `kit-gameplay` (`kit.dialogue`) | Ink dialogue | carried over in the plan; comes with I3-1350 (F3-132). It cannot compile stories: `inklecate` does that on the writer's computer, outside the build |
| gdx-ai | `kit-gameplay` (`kit.ai`) | state machines, steering | carried over in the plan, if a feature needs it |
| Android Gradle plugin, desugaring | launchers | Android | in use (I3-050). Desktop programs are made with the JDK's own `jpackage` (F3-173), which takes the place of Construo |
| gdx-gltf 2.3.0, from JitPack (`com.github.mgsx-dev.gdx-gltf:gltf`) through an exclusive repository filter in `settings.gradle` | `ember-core` (`ember.render`); `demos/spike-s3-01` | glTF, PBR, shadows, skeletal animation; its GLSL is vendored as chunks (ADR3-011) | accepted (S3-01 finding, developer 2026-12-04); in the build since S3-01, in `ember-core` since I3-100 (2026-12-04) |
| **xJolt 5.3.0.2** with jParser 1.0.0 (`com.github.xpenatan`, Apache 2.0) | `ember-physics` (I3-700); `demos/spike-s3-02` | physics (Jolt 5.3) | accepted (developer, 2026-12-16; ADR3-005 amended, S3-02); in use (I3-700); Android minSdk 29 |
| **recast4j 1.5.12** (`org.recast4j`, zlib licence): `recast`, `detour`, `detour-crowd` | `ember-nav` (I3-1000, crowds I3-1020); `demos/spike-s3-04` with `detour-tile-cache` too | navigation meshes | download approved (developer, 2026-12-21; ADR3-008, S3-04); in use (I3-1000); Android minSdk 24; parts of `detour-crowd` changed and kept in `ember-nav` with their notice (I3-1070) |

Nothing new is downloaded until its ADR is accepted and the developer approves the download.

The Blender add-on (ADR3-003, amendment 1) runs inside the developer's own Blender with Blender's Python; it adds no
library to the build.

## Change policy
A decision change requires an ADR (`templates/ADR_TEMPLATE.md`) with context, alternatives, consequences and the
developer's approval before implementation.
