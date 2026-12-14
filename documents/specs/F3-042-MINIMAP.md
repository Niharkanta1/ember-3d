# F3-042 — Minimap and room reveal

- Status: Outline (2026-12-14); expanded to template depth when I3-460 starts
- Phase: 3
- Module / package: `kit-gameplay` (`kit.procgen`); `ember-core` (`ember.ui`) only for a generic widget if needed
- Depends on: F3-038 (layouts), F3-040 (seen rooms), F3-041 (cleared and locked state)
- Task: I3-460

## Goal
Show the player where they have been: rooms appear on a map as they are seen, with cleared, locked and special rooms
marked, readable on a phone.

## Proposed scope
- **Map data** from layouts (rooms as footprints, connections as doors), not from geometry: cheap and the same on
  every device.
- **Reveal:** a room is seen when the player enters it (or sees through an open door, to be decided); seen rooms are
  saved (F3-040).
- **Widget:** a corner minimap around the player and a full map on a button or gesture; icons for the player, boss,
  treasure, safe room, locked doors; zoom and pan by touch on the full map.
- **Drawing:** a Scene2D widget with shapes from the UI skin, scaled by `ui().dp`.

## Owns / uses
- **Owns:** the map widget and the reveal rule.
- **Uses:** layouts, room state (seen, cleared), locks.

## Non-goals
- Fog of war over the 3D world, map markers placed by the player.

## Open questions
1. Reveal on entering only, or also rooms seen through open doors?
2. Do unrevealed rooms next to seen ones show as outlines (a hint of where to go)?
