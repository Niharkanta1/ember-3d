# F3-045 — Stats and modifiers

- Status: Implemented (2026-12-15); expanded 2026-12-15 when I3-520 started; approved under the developer's approval for the session,
  2026-12-15: "dont stop for my approval proceed with default approval for this session")
- Phase: 4
- Module / package: `kit-gameplay` (`kit.stats`, new; ARCHITECTURE.md lists it for Phase 4, depending on `kit.common`)
- Depends on: F3-008 (`kit.common`), GD3-001 (the slice's 8 upgrades); used by F3-048 (upgrades), F3-050 (the run's
  save), Phase 7 equipment
- Task: I3-520

## Goal
Let a game change an entity's numbers (move speed, fire rate, damage, health, dodge cooldown) through modifiers that
stack, expire and are saved, instead of editing component fields by hand. Upgrades, buffs and (Phase 7) equipment then
all work the same way.

## Scope
- **`Stats` component:**
  - named attributes (`"move.speed"`, `"weapon.rate"`, …), each with a base value and the modifiers on it;
  - the current value is computed when something changes, not every frame.
- **Modifiers** (`Modifier` record: attribute, kind, value, source, seconds):
  - `ADD` adds `value`;
  - `MULTIPLY` adds `value` as a fraction to a summed percentage (0.2 and 0.2 make +40%);
  - `OVERRIDE` replaces the result (the latest one wins).

  The value is `(base + Σ add) × (1 + Σ multiply)`, or the latest override. Each modifier has a source ID, so an
  upgrade or a buff can be counted or removed by source; adding the same source again stacks. `seconds` > 0 makes the
  modifier timed: it is counted on scaled game time and removed when it runs out.
- **Bindings** (`StatBinding`, registered in code on the `StatsSystem`):
  - an attribute is read from and written to a component field by a small object the game (or a kit) registers, for
    example `"weapon.rate"` → `Weapon.rate`;
  - kits keep reading their own fields and need no change, and no reflection is used;
  - the base is read from the field the first time the system sees the entity, or again after `rebase`.
- **`StatsSystem`** (UPDATE phase):
  - counts timed modifiers down;
  - recomputes the attributes of entities whose stats changed;
  - writes them through the bindings;
  - publishes `StatChanged(entity, attribute, oldValue, newValue)` for each value that changed.
- **Persistence:** `Stats.save(SaveData)` and `load(SaveData)` store the modifiers (with their time left), not the
  bases: those come from the prefab and the bindings.
- **Registration:** `StatsKit.register(registry)` registers `Stats`, so a prefab can add it as `"Stats": {}`.

## Non-goals
- Formulas between attributes (strength giving damage).
- Stat UI: the game's HUD shows what it wants.
- Binding by field path from data: that would need an engine reflection API (open question 1 of the outline, decided
  for code bindings).

## User-facing behaviour
Nothing visible on its own. In Ember Shooter, the player's prefab has `Stats`; the run scene binds the player's
attributes, so an upgrade bought in I3-550 changes fire rate or speed at once and is still there after Continue.

## API sketch
```java
package dev.ember3d.kit.stats;

@PublicApi public enum ModifierKind { ADD, MULTIPLY, OVERRIDE }

/** A change to one attribute; seconds 0 = permanent. */
@PublicApi public record Modifier(String attribute, ModifierKind kind, float value, String source, float seconds) {
    public static Modifier add(String attribute, float value, String source);
    public static Modifier multiply(String attribute, float fraction, String source);
    public static Modifier override(String attribute, float value, String source);
    public Modifier timed(float seconds);
}

/** Reads and writes one attribute's field on an entity; read returns NaN when the entity lacks the component. */
@PublicApi public interface StatBinding {
    float read(World world, int entity);
    void write(World world, int entity, float value);
}

@PublicApi public final class Stats {          // a component
    public void add(Modifier modifier);
    public int remove(String source);            // removes every modifier of the source; returns how many
    public int count(String source);             // modifiers of the source (stacks)
    public float value(String attribute);        // NaN until known (bound or based)
    public float base(String attribute);
    public void setBase(String attribute, float base);
    public boolean has(String attribute);
    public void rebase(String attribute);        // re-read the base from the binding on the next update
    public int modifierCount();
    public Modifier modifier(int index);
    public float secondsLeft(int index);
    public void clearModifiers();
    public void save(SaveData into);             // "modifiers": a list
    public void load(SaveData from);
}

@PublicApi public final class StatsSystem extends EntitySystem {
    public StatsSystem(World world, EventBus events);
    public StatsSystem bind(String attribute, StatBinding binding);
}

@PublicApi public record StatChanged(int entity, String attribute, float oldValue, float newValue) { }

@PublicApi public final class StatsKit { public static void register(ComponentRegistry registry); }
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** add `Stats` to the prefab, bind attributes once on the system, then `stats.add(Modifier...)`.
- **Names:** attributes are dotted lower-case strings chosen by the game; modifier kinds as in most games.
- **Units and conventions:** an attribute has its field's unit; `MULTIPLY` is a fraction (0.2 = +20%).
- **Per-frame calls:** the system does nothing for an entity whose stats are unchanged and without timed modifiers;
  no allocation per frame (libGDX `Array` and `ObjectMap` reused).
- **Cost:** a recompute walks the entity's modifiers (a few dozen at most).
- **Internal state:** `modifier(i)` returns immutable records.
- **Misuse:** a modifier with a blank attribute or source, or a negative or non-finite duration, throws
  `IllegalArgumentException`; an attribute with no binding is still computed (readable by `value`) but writes nowhere.

## Data model
- **Component:** `Stats` has no data fields; prefabs add it as `"Stats": {}`.
- **Save:** under the key the game chooses, a child with a `"modifiers"` list. Each entry holds
  `{a: attribute, k: kind, v: value, s: source, t: secondsLeft}` and is about 50 bytes of JSON.

## Dependencies
`ember.ecs`, `ember.event`, `ember.save`, `ember.data`, `kit.common` (not used yet); no new library.

## Lifecycle/resource ownership
Component state only. Bindings belong to the system and live as long as the scene.

## Error handling
Invalid modifiers throw at `add`. A save entry with an unknown kind or a missing attribute is skipped and logged.

## Performance considerations
Dirty-flag recompute. Timed modifiers make an entity tick each frame until they run out.

## Worked example
```java
StatsSystem stats = new StatsSystem(world, events)
        .bind("weapon.rate", new StatBinding() {
            public float read(World w, int e) { Weapon x = w.get(e, Weapon.class); return x == null ? Float.NaN : x.rate; }
            public void write(World w, int e, float v) { w.get(e, Weapon.class).rate = v; }
        });
world.addSystem(stats);
world.get(player, Stats.class).add(Modifier.multiply("weapon.rate", 0.2f, "upgrade.quick-hands"));
// next update: Weapon.rate 6 -> 7.2, StatChanged(player, "weapon.rate", 6, 7.2)
```

## Acceptance criteria
1. Add, multiply and override combine as specified; stacking by source; `remove(source)` restores the value.
2. Timed modifiers expire on game time; pausing (delta 0) stops them.
3. Bound fields change on the next update; the base is taken from the field; `rebase` re-reads it.
4. `StatChanged` is published once per changed value.
5. Save and load restore modifiers and their time left; the values match after load.
6. No allocation in the system's update once warmed (allocation test as other kit systems).
7. Ember Shooter's player has `Stats`, the run scene binds its attributes, and the stats are saved in the slot
   (`run.stats`) and restored on Continue.

## Tests
- `StatsTest` (kit): the formulas, stacking, removal, override order, save and load, misuse.
- `StatsSystemTest` (kit): bindings, base from the field, rebase, timed expiry and pause, events, no allocation.
- Ember Shooter: `ShooterStatsTest` covers the player's bindings (speed, rate, damage, max health with healing). A
  `RunSessionTest` case checks that a modifier survives save and resume.

## Risks/open questions
1. **Bindings in code** rather than data (outline question 1): chosen so that kits need no change and no reflection
   is used.
2. **Health growing with `health.max`:** the game's binding heals the difference (outline: "a rule the game can turn
   off"); it is the game's binding, not the kit's.
3. **Weapon swap** (outline question 2): the game sets the new weapon's fields, then calls `rebase` on the weapon
   attributes.

## Implementation notes (2026-12-15)
**What was built**
- **`kit.stats`:** `ModifierKind`, `Modifier`, `StatBinding`, `Stats`, `StatsSystem`, `StatChanged`, `StatsKit`. The
  API is as sketched, plus `StatsSystem.binding(attribute)` and `Modifier.isTimed()`.
- **`StatsSystem` at runtime:**
  - it reads a bound attribute's base on first sight and keeps trying while the entity lacks the component;
  - an unbound attribute without a set base has no value and costs nothing.
- **Ember Shooter:**
  - `ShooterStats` binds the ten attributes the slice's upgrades need: move speed, dodge cooldown, max health, and
    the weapon's rate, damage, speed, range, pierce, count and arc;
  - int fields round, with floors (damage and count at least 1, rate at least 0.1);
  - more max health heals the new hearts, and less max health caps current health;
  - the player prefab has `"Stats": {}`, and `ShooterComponents` registers the kit;
  - `RunScene` binds the attributes before the other systems run;
  - `RunSave` writes the player's modifiers under `run.stats`, and Continue loads them.

**Checks run (2026-12-15)**
- `gradlew :kits:kit-gameplay:test --tests dev.ember3d.kit.stats.* --tests ...ArchitectureTest`: `StatsTest` 9
  tests and `ArchitectureTest` 8, 0 failures. The allocation case measured 0 bytes over 1,000 updates of 50
  entities.
- `gradlew :games:ember-shooter:core:test`: 24 tests, 0 failures. This includes `ShooterStatsTest` (3) and the
  `RunSessionTest` case in which an upgrade survives save and resume (fire rate 7.2 after Continue).
- `gradlew -q check --continue` exited 0. The tests of changed modules ran again (206 tests, 0 failures); the
  others were up to date from the previous full run.

**Deviations:** bindings are code, not data paths (risk 1, as decided in the expansion).

**Risks:** none new.

