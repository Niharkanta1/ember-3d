# F3-045 — Stats and modifiers

- Status: Outline (2026-12-15); expanded to template depth when I3-520 starts
- Phase: 4
- Module / package: `kit-gameplay` (`kit.stats`, new; ARCHITECTURE.md lists it for Phase 4, depending on `kit.common`)
- Depends on: F3-026 (`kit.character`: `CharacterMotor`), F3-027/F3-028 (`kit.common`: `Health`), F3-029
  (`kit.combat`: `Weapon`), GD3-001 (the slice's 8 upgrades)
- Task: I3-520

## Goal
Let a game change an entity's numbers — move speed, fire rate, damage, health, dodge cooldown — through modifiers that
stack, expire and are saved, instead of editing component fields by hand, so upgrades, buffs and equipment (Phase 7)
all work the same way.

## Proposed scope
- **`Stats` component:** named attributes (`"move.speed"`, `"weapon.rate"`, `"health.max"`, …), each with a base
  value and a list of modifiers; the current value is computed when a modifier changes, not every frame.
- **Modifiers:** add, multiply (summed percentages, then applied: +20% and +20% = +40%), and override; each with a
  source ID (so an upgrade or buff can be removed by source), an optional duration (timed buffs) and a stack count.
- **Bindings:** an attribute is applied to a component field (`CharacterMotor.speed`, `Weapon.rate`,
  `Weapon.damage`, `Weapon.pierce`, `Weapon.count`, `Health.max`, `CharacterMotor.dodgeCooldown`, …), declared in the
  prefab, so the kits keep reading their own fields and need no change. The base value is taken from the field when
  the binding is made.
- **Events:** `StatChanged(entity, attribute, old, new)`; health growing with `health.max` heals the difference
  (a rule the game can turn off).
- **Persistence:** `Stats.save(SaveData)` / `load` — modifiers with their source, stacks and time left; bases come
  from the prefab.
- **Prefab data** (`"Stats": { "bind": { "move.speed": "CharacterMotor.speed", … } }`) and the component schema, so
  the Blender add-on can show it.

## Owns / uses
- **Owns:** attributes, modifiers, their computation and their part of the save.
- **Uses:** the field setter used by prefabs (`ember.data`) to write bound fields; `kit.common` events.
- **Used by:** F3-048 (upgrades are modifiers; a new weapon re-reads the weapon bindings), F3-050 (the run saves
  stats), Phase 7 equipment.

## Non-goals
- Formulas between attributes (strength gives damage); derived stats can be a later addition.
- Integer-only rounding rules beyond "an int field rounds to nearest".
- UI for stats (the game's HUD shows what it wants).

## Open questions
1. Bindings by field path (`"CharacterMotor.speed"`, through the same reflection-free setters the prefabs use), or
   kits exposing their stats through an interface? Proposed: field paths, no kit changes.
2. When the held weapon changes (F3-048), the `Weapon` fields are reset from the new weapon's values: do bindings
   re-read their base automatically on a component replace, or does the game call `rebase`? Proposed: `rebase`.
3. Timed modifiers count game time (paused when the game is paused): proposed yes.
