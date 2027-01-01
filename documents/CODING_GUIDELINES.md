# Coding Guidelines

## General
- Java 17 language level (as Ember2D); use the project's pinned JDK and Gradle conventions.
- Keep classes focused, APIs small and packages cohesive.
- Prefer composition over inheritance. Kits are used by registering components and systems, not by subclassing.
- Avoid global mutable state and static service locators; pass `EngineContext`.
- Use explicit lifecycle/disposal contracts for resources.
- Do not introduce dependencies outside the register in `TECHNICAL_DECISIONS.md` without approval.

## API design: easy to read, cheap to run
> Status: approved (the developer, 2026-11-30). The developer's goal: every Ember3D API is
> intuitive for 3D game development and performance friendly. Every spec's API sketch is checked against this
> section (`templates/FEATURE_SPEC_TEMPLATE.md`).

### Easy to understand
- **Common 3D words.** Use the vocabulary game developers already know from other engines and libGDX: `position`,
  `rotation`, `scale`, `lookAt`, `forward`, `right`, `up`, `translate`, `rotate`, `parent`, `children`, `spawn`,
  `destroy`, `raycast`. No invented terms where a common one exists.
- **One convention everywhere,** stated once in the guide and fixed in F3-001: Y up, right-handed (as libGDX and
  glTF), metres, seconds, angles in degrees in the public API and data (as libGDX), colours as libGDX `Color`.
- **A short happy path.** The common case takes a few obvious lines with sensible defaults; advanced options are
  extra calls or a config object, never required arguments. Each spec's worked example shows the happy path first.
- **One obvious way.** Avoid several overloads that do almost the same thing. A convenience method is added only
  when it removes real boilerplate and costs nothing at run time.
- **Consistent verbs:**
  - `get`/`set`/`is`: cheap (constant time), no side effects beyond the value;
  - `find`/`query`: a search; may be slow; not for every frame unless the spec says it is cached;
  - `create`/`destroy` for entities and resources, `load`/`unload` for assets, `add`/`remove` for components;
  - `try...` returns `false` or `null` instead of throwing;
  - `on...` for listeners.
- **Discoverable entry points.** Games reach engine services from `EngineContext` (`ctx.world()`, `ctx.assets()`,
  `ctx.input()`, ...), and kit features through their registration call. No hidden static singletons.
- **Typed handles, not strings, in code.** Assets are referred to by ID in data; code gets typed handles or ID
  constants. Entity references are `EntityRef` (safe after destruction), not raw indices.
- **Errors that teach.** Misuse fails early with a message naming the entity, asset, file or field and saying what to
  do (for example "Transform of entity 42 has a parent that was destroyed; call clearParent() first"). Dev builds
  check more than release builds.
- **Every public type has Javadoc** with a one-line purpose, units, cost (if not constant), ownership, and a short
  example for the main types.

### Performance friendly
- **No allocation in per-frame calls.** Methods that produce vectors, matrices, rays or lists take an `out` parameter
  and return it (libGDX style: `transform.getWorldPosition(out)`). Setters take values (`setPosition(x, y, z)`) as
  well as vectors. No varargs, boxing, iterators, streams or capturing lambdas in per-frame paths.
- **Do not hand out internal mutable state** that would bypass dirty flags or caches. Read access copies into `out`
  or returns a documented read-only view; changes go through setters that mark what must be recomputed.
- **Data-oriented by default.** Components are plain data; systems iterate families in tight loops; derived data
  (world matrices, bounds, flow fields) is computed once per frame or on change, not on every read.
- **Batch, don't call.** Rendering, collision and audio work from components and queues the engine processes in
  bulk (instancing, spatial grids), not from immediate per-object draw or query calls.
- **Cost is visible.** A method that is not constant time says so in its name (`find`, `query`, `build`) or Javadoc.
  A slow path is never the shortest one to type.
- **Pools and reuse** for short-lived objects (projectiles, events, decals, particles); the API hides the pool where
  possible (`spawn`/`despawn`).
- **Measure, don't guess.** Hot paths get a benchmark (as the carried-over ECS benchmark) and per-frame allocation
  is checked by tests on desktop (`TEST_PLAN.md`). Budgets per tier are written in the spec.

### When the two goals conflict
Prefer the API that is both: an easy name with a no-allocation signature. If one must give, the per-frame path stays
allocation-free and the convenient form is offered for setup code only, marked as such in its Javadoc.

## libGDX usage (ADR3-001)
- libGDX core types (`Vector3`, `Quaternion`, `Matrix4`, `Ray`, `BoundingBox`, `Color`, `Camera`, `Array`, `ObjectMap`, pools, Scene2D) may appear in public APIs, and gdx-gltf's `Scene`/`SceneAsset` behind a small Ember3D API.
- Never expose physics (xJolt) or navigation library types, LWJGL3/GLFW or Android backend types, or file paths in public APIs. Games refer to assets by ID.
- Prefer the libGDX implementation over writing a new one (assets, UI, models, glTF loading, JSON, pooling). A custom replacement needs an ADR.
- Use libGDX collections and pools in per-frame code; use `java.util` elsewhere if clearer.

## Android safety (ADR3-004)
Applies to `ember-core`, all kits and demo `core` code. Desktop-only modules (`ember-desktop`, `ember-devtools`) are exempt.
- Use only Java library APIs available on the minimum Android API level (with core library desugaring). Not allowed: `java.nio.file`, `java.awt`, `javax.*`, `ProcessBuilder`, `java.lang.management`, `System.exit`.
- The build will check this once `tools/android-api-check` is ported (I3-070): it lints the shared sources as Android code (minSdk 23, desugaring) and fails on calls that do not exist there, for example `String.lines()` (API 33) or `Class.isRecord()` (API 34). Desugared methods such as `String.isBlank()`, `List.of()` and `Stream.toList()` are fine (Ember2D spike S-04).
- Do not rely on class or package names of app classes at run time: R8 renames and moves them in release builds (`getPackage()` can be null). Record `toString()` is for debugging only; it shows minified names in release.
- File access only through `Gdx.files`, and only inside `ember.assets` and `ember.save`.
- No threads except documented asset-loading threads, Android's sound worker (ADR3-012) and `ember-nav`'s nav worker, which builds navmesh tiles from its own input (F3-095).
- Reflection only through the component registry in `ember.data` (so R8 keep rules can be generated). Do not look up classes by name anywhere else.
- Any GL object not managed by `AssetManager` (frame buffers, custom meshes, shaders) must be registered for recreation after context loss.
- Shaders define no macro with empty brackets (`#define name()`): the phone's compiler refuses it, desktop drivers do not (F3-167). Write an empty function.
- Keep per-frame allocation near zero; garbage collection pauses are more visible on phones.
- Semirealistic features (quality tier SEMIREALISTIC, ADR3-004) may use desktop GL 3.3+ only if a LOW_POLY path exists or the feature is marked desktop-only in its spec.
- Never assume a keyboard or mouse: every gameplay action needs a touch binding or on-screen control.

## Naming
- Packages: lowercase.
- Classes/interfaces/enums/records: PascalCase.
- Methods/fields: camelCase.
- Constants: UPPER_SNAKE_CASE.
- Components are nouns ending in `Component` only when ambiguous (`Health`, `Velocity`, `ColliderComponent`); systems end in `System`.
- Test classes end in `Test`; architecture tests in `ArchitectureTest`. A test with a stopwatch has `@Tag("timing")`.
- No genre words (`jump`, `weapon`, `quest`, `inventory`, `vehicle`, `unit`) in `ember-core` packages.

## Structure
- Production code: `src/main/java`. Tests: `src/test/java`, mirroring production packages. Test resources: `src/test/resources`.
- Demo code belongs in `demos/`, never in engine or kit modules.
- Public API types carry `@PublicApi`. Implementation details go in `internal` sub-packages.

## Java
- Use records and immutable data where practical (definitions, config, events).
- Components are mutable plain objects with a public no-arg constructor (needed for JSON prefabs) and are registered in the component registry.
- Avoid allocation in per-frame loops; do not prematurely optimise without measurements.
- Do not swallow exceptions. Errors name the file, object and field involved.
- Document public APIs and lifecycle expectations.
- No Java object serialization.

## Tests
- Unit-test logic without a window when possible (libGDX math and collections work headless; use the headless backend where `Gdx.files` is needed).
- Integration tests for backend adapters (physics, glTF loading, ImGui, asset loading).
- Deterministic tests for timing and state logic using an injectable clock.
- Physics and character controller tests use small hand-built scenes, run headless at a fixed step and assert positions within stated tolerances.
- Animation blending and state machine tests run headless at a fixed step and assert exact states and weights.
- Rendering is checked with screenshot runs and pixel sampling on desktop, and on the API 23 emulator for Android paths.
- The Android debug build is part of CI; Android-specific behaviour (lifecycle, context loss) is checked in the demo smoke test on an emulator or device.
- Keep tests isolated and reproducible. Do not rely on manual tests alone for core contracts.

## Change discipline
- No unrelated refactoring.
- No renaming/moving files without task scope.
- No new abstractions unless required by the spec or the approved task plan.
- Update documentation for approved contract changes.
