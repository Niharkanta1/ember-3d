# Transfer from Ember2D

What Ember3D took from Ember2D on 2026-11-29 (ADR3-002), what was changed on the way, and what stays behind.

Ember2D's state at the copy: commit `228ea58` of `D:\Coding\AI\ember-2d` (main).

## Copied (task I3-000)
| From Ember2D | To Ember3D | Notes |
|---|---|---|
| `ember.core` (+ `internal`) | `ember-core/.../dev/ember3d/core` | log, time, timers, tweens, state machine, game loop |
| `ember.event` | `.../event` | event bus |
| `ember.ecs` | `.../ecs` | world, systems, families, entity refs; `Transform` is still 2D (see below) |
| `ember.assets` | `.../assets` | manifest, groups, loading, hot reload; all asset types including `shader` and `material` |
| `ember.audio` | `.../audio` | sounds, music, categories |
| `ember.debug` | `.../debug` | debug overlay (text lines and 2D lines) |
| `ember.i18n` | `.../i18n` | string tables |
| `ember.input` | `.../input` | actions, axes, contexts, gamepads, touch controls, rebinding; `ScreenToWorld` is still 2D |
| `ember.save` | `.../save` | slots, settings, world flags, migrations |
| `ember.ui` | `.../ui` | Scene2D UI, skins, menus, rebinding, touch layout editor |
| tests of those packages, `HeadlessGdx`, `ArchitectureTest` | `ember-core/src/test` | 294 tests, all passing |
| `archfixture` test classes, `EmberArchitectureRules` (test fixtures) | same places | the architecture rules and their own tests |
| the ECS benchmark | `ember-core/src/benchmark` | `gradlew :ember-core:benchmarkEcs` |
| Gradle wrapper, `gradle.properties`, root build conventions, module check, `.gitignore` | repository root | the module check lists only `ember-core` for now |
| process documents and templates | `documents/` | `SPEC_DRIVEN_WORKFLOW.md`, `CODING_GUIDELINES.md` and the templates, adapted |

Package names were changed from `dev.ember2d` to `dev.ember3d`; nothing else was renamed.

## Changed on the way
1. **Save folder:** saves go to `~/.ember3d/<game>` on desktop, so Ember3D games never touch Ember2D games' saves.
2. **Messages:** two messages say Ember3D: the log sink failure, and the map loader's "orthogonal maps only".
3. **Three UI tests** (`UiTest`, `TouchLayoutEditorTest`, `RebindMenuTest`) used a recording batch from Ember2D's
   render test kit. They now get it from `HeadlessGdx.recorder`, with the same behaviour.
4. **Two test methods** went through the app's `EngineContext`, which was not ported yet. They came back with I3-040
   (2026-12-03):
   - `StringsTest.theLanguageIsASavedSetting`;
   - `WorldFlagsTest.theContextHasOneSetOfFlags`.
5. **The version catalog** keeps only what the copied code uses: libGDX core, FreeType, headless, gdx-controllers,
   JUnit, AssertJ, ArchUnit.

## Still 2D in the copied code (first tasks)
- **`ecs.Transform`:** was `Vector2` position and scale and one rotation angle; 3D since I3-010 (F3-001,
  2026-11-30).
- **`input.internal.ScreenToWorld`:** was window pixel to a 2D world point; replaced by `PointerRays` and
  `Input.pointerRay`/`pointerOnPlane` in I3-020 (F3-002, 2026-11-30).
- **`assets.internal.MapLoaders`:** Tiled map loading. Kept, because Tiled may still serve 2.5D layouts
  (ADR3-006, alternative 2). It can be removed if that is not wanted.
- **Comments** in the copied code cite Ember2D's specs, tasks and ADRs (`F-0xx`, `I-xxx`, `ADR-0xx`). They refer to
  Ember2D's documents until each package is touched by an Ember3D task.

## Not copied
| Ember2D part | Why | Ember3D plan |
|---|---|---|
| `ember.render`, `ember.camera`, `ember.particles`, `ember.light`, `ember.tilemap`, `ember.collision`, `ember.animation` | 2D rendering, cameras, lighting, tiles, collision and sprite animation | rewritten for 3D (Phases 1–4); the designs carry over: render passes, post-processing, materials. The animation state machine (`AsmDefinition`, `AsmLibrary`, `AsmSystem`, F-007) was ported in I3-790 (F3-069, 2026-12-17): its file checks, reload and triggers; `priority` gave way to the order of the file, conditions got `\|\|` and brackets, states got blends |
| `ember.data` | depends on the 2D packages (sprite, collider, Tiled spawner) | ported in I3-030 (F3-003, 2026-12-03) without the Tiled spawner and type generator |
| `ember.app` | wires the 2D renderer and lighting | ported in I3-040 (F3-004, 2026-12-03) over a minimal 3D `Renderer`, without climate, lighting and post-processing |
| `ember-desktop`, `ember-android` | depend on `ember.app` | ported in I3-050 (2026-12-03); GL 3.3 / ES 3.0 settings added (F3-005) |
| `ember-devtools` | depends on `ember.app` and 2D panels | ported in I3-060 (2026-12-03) without the animation, lighting, post, climate and game panels; 3D inspector widgets added (F3-006) |
| `ember-box2d` | 2D physics | replaced by planar collision (`ember.collision`, Phase 2) and `ember-physics` (Phase 5) (ADR3-005, proposed revision) |
| `kit-common` | hit and hurt boxes depend on 2D collision | ported into `kit-gameplay` (`kit.common`) in I3-080, the boxes in Phase 2 |
| `kit-platformer`, `kit-platformer-box2d` | 2D movement | the feel logic (coyote time, buffering, variable jumps) is the model for the abilities in `kit.character` (Phase 5) |
| `kit-topdown`, `kit-bullets`, `kit-novel` | 2D genres | ideas only: twin-stick movement, weapons and bullet patterns for `kit.combat` (Phase 2), AI, Ink staging |
| `tools/*` | depend on the demos' layout | `android-api-check` and `asset-tools` ported in I3-070 (2026-12-03; glTF and HDR recognised, `ClipsTool` left out); `new-game` ported in I3-095 (2026-12-03; `blank` only, launchers from `demo-empty`, games in `games/`) |
| demos | 2D games | new 3D demos per phase |

## Keeping fixes in step
A bug found in carried-over code exists in both engines. Fix it in both, and note it in the commit message of each.
