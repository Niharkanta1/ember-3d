# F3-003 — Data layer port

- Status: Implemented (I3-030, 2026-12-03); approved by the developer on 2026-12-03 with the proposed defaults
- Phase: 0
- Module / package: `ember-core` (`ember.data`)
- Depends on: F3-001 (3D `Transform`); carried-over `ember.assets`, `ember.event`, `ember.ecs`; Ember2D F-010 (the
  design being ported)
- Tasks: I3-030

## Goal
Bring Ember2D's data layer to Ember3D: components registered once, JSON prefabs with versions and migrations, hot
reload, R8 keep rules, now with 3D field kinds and a component schema that the Blender add-on (Phase 3) can read.

## Scope
Ported from Ember2D's `dev.ember2d.data` (commit `228ea58`), renamed to `dev.ember3d.data`:
- **`ComponentRegistry`**: component types by JSON name, created by their factory; their public fields of supported
  kinds found once per class. Pre-registers the engine components that exist: `Transform` only (Phase 1 adds its
  own, for example the model component).
- **`ComponentSetup`**: a game's registrations in one place, run at boot (F3-004) and by the build.
- **`PrefabLibrary`**: JSON prefabs by asset ID; parse, migrate, validate and cache on first use; spawn with
  overrides; `reset` for pools; hot reload (keeps the old version if the new file is broken).
- **`FieldInfo`**, **`PrefabException`** (lists every problem with file, component and field), **`EntitySpawned`**.
- **`KeepRules`**: R8 keep rules for every registered component (build time).

Changed for 3D:
- **New field kinds:** `Vector3` (`[x, y, z]` or `{"x", "y", "z"}`) and `Quaternion` (Euler degrees, F3-001's
  convention: `[yaw, pitch, roll]` or `{"yaw", "pitch", "roll"}`). Final fields of both are set in place, as
  `Vector2` and `Color` are.
- **Spawning takes a 3D position:** `spawn(world, prefab, x, y, z)`. The prefab's rotation and scale apply, and the
  new entity does not interpolate from the origin (`skipInterpolation`). An override of any `Transform` field also
  skips interpolation.
- **New `ComponentSchema`**: every registered component and settable field as JSON (kind, default, enum values),
  generated at build time for the Blender add-on and usable by the dev tools.

Left out (as the approved plan says):
- `MapSpawner` and `TiledTypes` (Tiled objects to entities; the Tiled loader itself stays in `ember.assets`).
- The 2D field kind `MaterialParams` (Ember2D sprite materials) and the 2D engine components (`Sprite`, `Text`,
  `Collider`, `Actor`, `Solid`, `Animator`, `AnimationStateMachine`, `ParticleSource`).

Also: the test fixture `prefabs/hero.json` gets a 3D `scale`.

## Non-goals
- Spawning from glTF level nodes (`ember.scene3d`, Phase 1 and 3). It will use `PrefabLibrary` and overrides.
- Parenting at spawn (`spawn` under a parent). The caller uses `world.transforms().setParent` after spawning;
  `ember.scene3d` decides whether a helper is needed.
- Wiring into `EngineContext` (`context.prefabs()`) and running the keep-rule task in the Android build: I3-040 and
  I3-050.
- The Blender add-on itself (Phase 3).

## User-facing behaviour
- **A prefab file:**
  ```json
  { "version": 1, "components": {
      "Transform": { "rotation": [90, 0, 0], "scale": [2, 2, 2] },
      "Health": { "max": 3 } } }
  ```
- **Spawning** creates the entity, a `Transform` at the given position (prefab rotation and scale apply; a prefab
  without a `Transform` gets a default one), every prefab component with its values, then the overrides, then
  publishes `EntitySpawned` immediately.
- **Overrides** are keyed `Component.field` or a bare field name that only one of the prefab's components has; values
  are Java objects (`Integer`, `Float`, `Boolean`, `String`, enums by name, `Color`, `Vector2`, `Vector3`,
  `Quaternion`, `Rectangle`, `float[]`, `EntityRef`). Invalid overrides throw `PrefabException` and leave no entity.
- **Rotation data is Euler degrees** in JSON and in the schema; in code it is a `Quaternion`.
- **Errors** list every problem at once, each naming the file, component and field, with the expected format (for
  example `prefabs/slime.json: Transform.rotation: expected a rotation ([yaw, pitch, roll] in degrees or {yaw,
  pitch, roll}) for Quaternion, got a list of 2`).
- **Versions:** each file has `"version"`; older files are migrated step by step with the game's migrations; newer
  ones are rejected. **Hot reload:** a changed prefab is used by later spawns; a broken one keeps its old version and
  logs the problems.

## API sketch
```java
package dev.ember3d.data;

@PublicApi public final class ComponentRegistry {
    public ComponentRegistry();                                            // with Transform
    public <T> ComponentRegistry register(Class<T> type, Supplier<T> factory);              // simple class name
    public <T> ComponentRegistry register(String name, Class<T> type, Supplier<T> factory);
    public boolean contains(String name);
    public Set<String> names();                                            // registration order
    public List<Class<?>> types();
    public List<FieldInfo> fields(String component);                       // settable fields and defaults
}

@PublicApi @FunctionalInterface public interface ComponentSetup { void register(ComponentRegistry registry); }

@PublicApi public record FieldInfo(String name, Class<?> type, Object defaultValue) { }
@PublicApi public record EntitySpawned(int entity, String prefab) { }
@PublicApi public final class PrefabException extends RuntimeException { public List<String> problems(); }

@PublicApi public final class PrefabLibrary {
    public PrefabLibrary(ComponentRegistry registry, Assets assets, EventBus events);
    public ComponentRegistry registry();
    public void setVersion(int version);
    public void addMigration(int fromVersion, UnaryOperator<JsonValue> migration);
    public boolean contains(String prefab);
    public int spawn(World world, String prefab, float x, float y, float z);
    public int spawn(World world, String prefab, float x, float y, float z, Map<String, Object> overrides);
    public void reset(String prefab, List<?> components);                  // pools (kit.common, I3-080)
}

/** Build-time generators (never called by games at run time). */
@PublicApi public final class KeepRules {
    public static String rules(ComponentRegistry registry, String source);
    public static void main(String[] args);                                // <ComponentSetup class> <output file>
}
@PublicApi public final class ComponentSchema {
    public static String json(ComponentRegistry registry);
    public static void main(String[] args);                                // <ComponentSetup class> <output file>
}
```

Schema output (stable key order, registration order):
```json
{ "version": 1, "components": {
    "Transform": {
      "position": { "kind": "vector3", "default": [0, 0, 0] },
      "rotation": { "kind": "rotation", "default": [0, 0, 0] },
      "scale":    { "kind": "vector3", "default": [1, 1, 1] } },
    "Enemy": {
      "speed": { "kind": "float", "default": 2.5 },
      "mode":  { "kind": "enum", "values": ["CALM", "ANGRY"], "default": "CALM" } } } }
```
Kinds: `int`, `long`, `float`, `double`, `boolean`, `string`, `enum`, `color` (`"#RRGGBBAA"`), `vector2`,
`vector3`, `rotation`, `rectangle`, `floats`. `EntityRef` fields are left out: only code sets them.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** `int slime = prefabs.spawn(world, "prefab.slime", x, 0f, z);`. Overrides and migrations are
  optional.
- **Names:** carried over from Ember2D (`register`, `spawn`, `reset`, `contains`), as used in its guide; `spawn`
  matches the API rules' verbs.
- **Units and conventions:** metres and Euler degrees (yaw, pitch, roll) in data, F3-001's axes.
- **Per-frame calls:** none of this is meant for every frame. `spawn` creates component objects and is for spawning
  moments; per-frame spawners (projectiles) use pools with `reset` (I3-080). `prefab` lookups after the first are a
  hash map read.
- **Cost:** first use of a prefab parses and validates its JSON; later spawns apply cached values. Registration
  reads a class's fields once.
- **Internal state:** parsed prefabs and registry types are package-private; `fields()` returns copies.
- **Misuse and messages:** unknown component (lists the registered ones), unknown field (lists the fields, or says
  which type cannot be set from data), wrong value format (says the expected format), ambiguous bare override (lists
  `Component.field` choices), missing migration, newer file version.

## Data model
- `ComponentRegistry.Type`: name, class, factory, settable fields (`FieldSetter` by name), unsupported fields (for
  messages).
- `FieldSetter.Kind`: `INT, LONG, FLOAT, DOUBLE, BOOLEAN, STRING, ENUM, COLOR, VECTOR2, VECTOR3, QUATERNION,
  RECTANGLE, FLOATS, ENTITY_REF`.
- Prefab JSON: `{ "version": int, "components": { name: { field: value } } }`; nothing else allowed at the top.
- `Transform` fields seen by data: `position`, `rotation`, `scale` (F3-001's previous state and links are not public,
  so data never sees them).

## Dependencies
`ember.core` (`Log`, `PublicApi`), `ember.ecs` (`World`, `Transform`, `EntityRef`), `ember.assets` (`Assets`),
`ember.event` (`EventBus`); libGDX `JsonValue`, `JsonReader`, `JsonWriter`, `ClassReflection`, math types. No new
library. `ember.data` is the only engine package that uses reflection (architecture rule 10), as in Ember2D.

## Lifecycle/resource ownership
- One `ComponentRegistry` and one `PrefabLibrary` per game (F3-004 creates them). Prefabs must be loaded with their
  asset group before use; the library caches parsed prefabs and refreshes them when `Assets.generation()` changes.
- `KeepRules.main` and `ComponentSchema.main` run in the build (a Gradle `JavaExec` task, wired in I3-050 and Phase
  3). They write one file with `java.io`, like Ember2D's; they are never called from game code, which keeps file
  access in `ember.assets` and `ember.save` (the architecture test checks `Gdx.files` access).

## Error handling
- Invalid data: `PrefabException` with every problem (file, component, field, reason).
- Unknown prefab ID: `IllegalArgumentException` ("not in the asset manifest").
- A factory that returns the wrong class or null: `IllegalStateException` naming the component.
- Registering a name or class twice: `IllegalArgumentException` naming the existing registration.

## Performance considerations
No per-frame work. Spawning cost is unchanged from Ember2D plus the 3D field kinds. No budget; the I3-080 pool tests
check `reset` does not allocate beyond copying `float[]` fields.

## Worked example
```java
// Game setup (run at boot by F3-004 and by the build for keep rules and the schema)
public final class ShooterComponents implements ComponentSetup {
    @Override public void register(ComponentRegistry r) {
        r.register(Health.class, Health::new)
         .register(Enemy.class, Enemy::new);
    }
}

// prefabs/grunt.json
// { "version": 2, "components": {
//     "Transform": { "rotation": [180, 0, 0] },
//     "Enemy": { "speed": 3.5, "mode": "ANGRY" },
//     "Health": { "max": 4 } } }

prefabs.setVersion(2);
prefabs.addMigration(1, json -> { /* rename "Enemy.walkSpeed" to "speed" */ return json; });

int grunt = prefabs.spawn(world, "prefab.grunt", 12f, 0f, -4f);
int boss = prefabs.spawn(world, "prefab.grunt", 0f, 0f, 0f,
        Map.of("Health.max", 40, "Transform.scale", new Vector3(3, 3, 3)));
```

## Acceptance criteria
1. The registry, setup, prefab library, migrations, overrides, reset, hot reload, keep rules and their messages
   behave as Ember2D's (its data tests ported, minus Tiled, sprite, text and material cases).
2. `Vector3` and `Quaternion` fields load from both JSON forms, in place for final fields, and from Java override
   values; bad shapes give the messages above.
3. Spawning puts the `Transform` at `(x, y, z)` with the prefab's rotation and scale, and nothing interpolates from
   the origin; an override of a `Transform` field also skips interpolation.
4. `ComponentSchema.json` lists every registered component and settable field with kind, default and enum values;
   rotations as Euler degrees that round-trip within 0.01°; `EntityRef` fields left out.
5. `KeepRules` names `dev.ember3d` classes.
6. All other tests pass; architecture rules pass; `gradlew build` passes.

## Tests
- **`PrefabLibraryTest`** (ported): registry listing, every field kind from JSON, separate instances per spawn and
  caching, overrides (component.field and bare), bad overrides leave no entity, invalid files list every problem,
  versions and migrations, keep rules and their `main`, float tolerance, hot reload.
- **`Prefab3dTest`** (new): `Vector3` and `Quaternion` kinds (array, object, in place, override values, errors);
  spawn position with prefab rotation and scale; no interpolation after spawn and after a `Transform` override;
  `reset` with 3D fields.
- **`ComponentSchemaTest`** (new): JSON for the test components and `Transform`; enum values; Euler round trip; the
  `main` writes the file.
- **`TestComponents`** (ported, with `Vector3` and `Quaternion` fields added to the field-kind "kitchen").

## Implementation notes (2026-12-03)
- **Ember2D's map-of-strings kind is kept.** Ember2D sets final `ObjectMap<String, String>` fields from a JSON object
  of strings (its F-039). The kind list above did not name it, but it is not 2D and its tests are among Ember2D's data
  tests (acceptance criterion 1), so it was ported; the schema calls it `stringMap` (keys sorted, since `ObjectMap`
  has no order).
- **Fixed a carried-over bug:** `reset` threw for a component with an enum field, because the enum setter accepted
  only a name and `reset` copies the constant. The setter now also accepts a constant of the field's type, which also
  lets overrides pass enum constants. Ember2D has the same code; the fix there is left to its own session (TRANSFER,
  "Keeping fixes in step").
- **Rotation overrides given as a `Quaternion` are normalised**, and the zero quaternion is rejected
  ("a rotation must not be the zero quaternion").
- **Error messages for lists now give the size** ("got a list of 2"), as this spec's example shows; Ember2D said only
  "got a list".
- **Removed with the Tiled spawner:** the package-private `setterFor`, used only by Ember2D's `MapSpawner`.
- **`KeepRules` still writes `-keepnames class * extends dev.ember3d.app.Scene`.** The class arrives in I3-040; the
  rule is harmless until then.
- **The schema rounds Euler angles to 1/10000 of a degree** so float noise does not change the generated file, and
  writes whole numbers without a decimal point.

## Risks/open questions
1. **Euler angles in data.** Readable and what the Blender add-on shows, but two Euler triples can mean the same
   rotation, so a schema default may not print the numbers that were written. Tests compare rotations, not numbers.
   **Proposed: Euler degrees** (as the approved plan says).
2. **Spawn signature.** Only the float form `spawn(world, prefab, x, y, z)`, following the API rule of one obvious
   way. A `Vector3` overload can be added later if games want it.
3. **Build-time `main` methods inside `ember.data`** (keep rules, schema), as Ember2D had. Alternative: move them into
   `tools/` (I3-070), but the Android build needs the keep rules before the tools are ported. **Proposed: keep them
   here.**
