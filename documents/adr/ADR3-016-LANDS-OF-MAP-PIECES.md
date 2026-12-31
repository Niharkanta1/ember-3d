# ADR3-016: Large lands are grids of ordinary maps

- Status: Accepted with F3-183 (developer, 2026-12-28, "if S3-15 says yes"); the finding is not reviewed yet
- Date: 2027-01-01
- Amends: `VISION.md` (large lands). Evidence: `spikes/S3-15-LARGE-LANDS.md`

## Context
A terrain ends at 1,024 cells a side, and a phone holds 256 x 256 m of it. Games with a car or a horse need 1 to 2 km.

## Decision
- A land is a grid of maps of the same size, 128 m by default, each with its own terrain and things. `LandStreamer`
  loads those near the player in steps of a few milliseconds and drops far ones.
- One baked file has the whole land coarsely: heights and colours every 16 m, and the heights beside each piece's edge.
- Files are read on the thread that reads assets. All else is on the main thread, in steps.
- Navmesh tiles are built while playing, on the nav worker, from the loaded pieces.
- The world's origin stays where it is.

## Why
- Everything that works in a map works in a piece: prefabs, tiles, waters, trees, the editor.
- On the phone 0.3 to 0.6% of the pictures are late at 25 m/s, with 205 MB.
- Up to 8 km from the origin nothing trembles.

## Not taken
- **One huge terrain with levels of detail:** a second kind of terrain, and things need pieces anyway.
- **A thread that makes pieces:** meshes, bodies and entities belong to the main thread; the steps are short enough.
- **Baked navmesh tiles:** one more file for each piece that can be out of date; the worker keeps up (F3-098).

## Consequences
- Up to 64 x 64 pieces; navmeshes end at 4,096 tiles, 2 x 2 km with tiles of 32 m.
- What a player changed in a piece is the game's to keep, by the piece's name.
- Edges of neighbours must have the same heights; the editor keeps them so (F3-184).
