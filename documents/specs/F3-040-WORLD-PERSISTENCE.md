# F3-040 — World persistence

- Status: Outline (2026-12-14); expanded to template depth when I3-440 starts
- Phase: 3
- Module / package: `kit-gameplay` (`kit.procgen`); `ember-core` (`ember.save`) only if world flags need more
- Depends on: ADR3-006 (persistence, versioning), F3-038 (room keys, `VERSION`), F3-039 (room load events), Ember2D's
  saves and world flags (`ember.save`), spike S3-08 (layout B, budgets)
- Task: I3-440

## Goal
A world explored across several sessions comes back as it was left: the same layout from the saved seed and
generator version, and in each room only what changed (cleared, doors opened, props destroyed, loot taken).

## Proposed scope
- **Save header:** world seed, generator version, the sectors generated so far.
- **Room state** (S3-08 layout B): one world flag per changed room, `"s<sx>_<sz>r<n>"` = `"<doors>,<props>,<loot>"`
  as bit sets in base 36, plus cleared and seen bits; under 4 KB for 50 rooms (measured 1.3 KB).
- **Stable identities:** props and loot are numbered by their node order in the room module (named `prop-N` or by
  role), so a module edit that reorders nodes is a content change the guide warns about; doors by connection index.
- **`RoomStates`:** read and write a room's state; apply it when F3-039 loads a room (destroyed props removed, opened
  doors open, loot gone); record changes from game events.
- **Migrations:** a save from an older generator version either keeps its version's rules (if the game still ships
  them) or is migrated by a registered `SaveMigration`; never silently reshaped.
- **Golden tests:** save a world, load it, compare layouts and states.

## Owns / uses
- **Owns:** the room state format and its world flags; the save header fields.
- **Uses:** room keys and `VERSION` (F3-038); room load events (F3-039); `WorldFlags`, `SaveStore`, migrations.
- **Used by:** F3-041 (cleared rooms stay cleared), F3-042 (seen rooms on the map).

## Non-goals
- Saving decals, enemy positions or anything inside a fight (ADR3-006).

## Open questions
1. Does a game update keep old generator versions in code, or always migrate? (Keeping them is safest for players;
   migrating keeps the code small.)
2. Are enemies of an uncleared room respawned fully on load (GD3-001: no repopulation of cleared rooms)?
