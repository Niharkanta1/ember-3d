# F3-043 — demo-world: the Phase 3 exit demo

- Status: Outline (2026-12-14); expanded to template depth when I3-470 starts
- Phase: 3
- Module / package: `demos/demo-world` (`core`, `desktop`, `android`)
- Depends on: F3-035 to F3-042; spike S3-08 (budgets); F3-033 (`demo-arena`'s player, enemies and weapons)
- Task: I3-470

## Goal
Show the Phase 3 exit gate on desktop and Android: a world generated from a seed, explored across several sessions,
with cleared rooms and destroyed props kept, within S3-08's budgets.

## Proposed scope
- **Rooms** authored in Blender with the add-on (F3-037), KayKit art, on a 12 m grid.
- **Play:** `demo-arena`'s player and enemies; rooms fight and clear (F3-041); the minimap (F3-042); quit and resume
  from the save (F3-040); a new world from a new seed.
- **Budgets** (S3-08, approved): generation under 2 ms a sector on the phone; no frame over budget while streaming;
  a save after 50 rooms under 4 KB; render calls under 250 in a room on the phone.
- **Fill cost** (F3-036's finding: the phone is limited by pixels filled at the game camera): measure and, if needed,
  a render scale below 1 on phones or a smaller shadow map.
- Screenshots and measurements on desktop, the API 23 emulator and the phone.

## Owns / uses
- **Owns:** the demo's rooms, rules and scenes.
- **Uses:** every Phase 3 feature; `demo-arena`'s gameplay code (copied or shared, decided when expanded).

## Open questions
1. Copy `demo-arena`'s gameplay into the demo, or extract it into kits first (an extraction task)?
2. How many room modules: enough for variety (about 10–15), or the S3-08 set redone in Blender?
