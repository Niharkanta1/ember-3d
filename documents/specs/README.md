# Feature specs

| ID | Feature | Phase | Module / package | Status |
|---|---|---|---|---|
| F3-001 | 3D Transform and hierarchy (`F3-001-TRANSFORM.md`) | 0 | `ember-core` (`ember.ecs`) | Implemented (I3-010, 2026-11-30) |
| F3-002 | Pointer rays (`F3-002-POINTER-RAYS.md`) | 0 | `ember-core` (`ember.input`) | Implemented (I3-020, 2026-11-30) |
| F3-003 | Data layer port (`F3-003-DATA.md`) | 0 | `ember-core` (`ember.data`) | Implemented (I3-030, 2026-12-03) |
| F3-004 | Composition root port (`F3-004-APP.md`) | 0 | `ember-core` (`ember.app`, minimal `ember.render`) | Implemented (I3-040, 2026-12-03) |
| F3-005 | Launchers (`F3-005-LAUNCHERS.md`) | 0 | `ember-desktop`, `ember-android` | Implemented (I3-050, 2026-12-03) |
| F3-006 | Dev tools (`F3-006-DEVTOOLS.md`) | 0 | `ember-devtools` | Implemented (I3-060, 2026-12-03) |
| F3-007 | Build tools (`F3-007-TOOLS.md`) | 0 | `tools/*` | Partly implemented: API check and asset tool (I3-070, 2026-12-03); `new-game` in I3-095 |
| F3-008 | `kit-gameplay` and `kit.common` (`F3-008-KIT-COMMON.md`) | 0 | `kits/kit-gameplay` (`kit.common`) | Implemented (I3-080, 2026-12-03) |
| F3-009 | Empty 3D scene (`F3-009-EMPTY-SCENE.md`) | 0 | `demos/demo-empty`, `gradle/ember-android-app.gradle` | Implemented (I3-090, 2026-12-03) |

## Game design specs
| ID | Game | Phase | Module | Status |
|---|---|---|---|---|
| GD3-001 | The first game: an original top-down roguelike shooter (ADR3-009) | 2–4 | `games/<name>` | Not written (start of Phase 2) |

Specs are written just in time, when their task starts (`../SPEC_DRIVEN_WORKFLOW.md`), from `../templates/FEATURE_SPEC_TEMPLATE.md`.
