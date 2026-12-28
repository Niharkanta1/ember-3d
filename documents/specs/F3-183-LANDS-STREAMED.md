# F3-183 — Lands: large terrain loaded piece by piece

- Status: Approved by the developer 2026-12-28 with the proposed answers; its numbers are guesses until S3-15 has run
- Phase: 11, part C
- Module / package: `ember-core` (new `ember.land`, `ember.scene3d`), bridges in `ember-physics` and `kits/kit-nav`
- Depends on: S3-15, F3-113 (terrain), F3-104 (maps), F3-098 (`NavStreamer`)
- Tasks: I3-1880

## Goal
A hand-made land of up to 2 × 2 km that is loaded round the player. A single terrain ends at 1,024 cells a side, and a
phone holds 256 × 256 m of it.

**This changes the vision:** `VISION.md` lists "large open worlds with streaming terrain" as not a goal for now.
Approving part C means changing that line.

## Scope
1. **A land is a grid of ordinary maps.** Each piece is a map with its own terrain and objects, all the same size (128
   m proposed); the heights at a shared edge are the same in both. Everything that works in a map works in a piece.
2. **`LandStreamer`:** loads pieces near a point in steps within a time budget, drops far ones, nearest first and
   those ahead before those behind.
3. **The far view:** one coarse mesh of the whole land, baked by the tools, drawn where no piece is loaded. Fog hides
   the change.
4. **Asking across pieces:** `Land.heightAt` and `raycast`; `Terrain.heightIn` works over all loaded ones.
5. **Solid ground and ways:** each piece brings its height field; navmesh tiles are baked for each piece and given to
   `NavStreamer`.
6. **What was changed stays:** a piece that goes tells the game, and the game writes what it wants under the piece's
   name in `WorldFlags`: taken things, opened chests.
7. **`LevelLoader`** allows a terrain in a map that is moved (not turned or scaled); today it refuses.

## Non-goals
Lands made by a generator, caves, pieces of different sizes, one house over two pieces, moving the world's origin
(only if S3-15 shows trembling), online worlds.

## User-facing behaviour
One walks or drives across the land with no loading picture. Mountains stand on the horizon from the start.

## API sketch
```java
Land land = Land.read(context.assets(), "land.wilds");
LandStreamer streamer = new LandStreamer(world, events, land, levelLoader, LandSettings.defaults());
streamer.prime(x, z);                       // while a loading picture is shown
streamer.update(x, z);                      // each frame
float y = land.heightAt(x, z);              // exact where loaded, else from the far view
events.on(PieceLoaded.class, e -> restore(e.level(), e.name()));
events.on(PieceUnloading.class, e -> keep(e.level(), e.name()));
```

## API review
- **Happy path:** three lines. **Names:** *land* for the whole, *piece* for a part; `prime` and `update` as in
  `WorldStreamer`. **Units:** metres, ms.
- **Per-frame calls:** `update` and the queries. `update` allocates only while loading; queries never.
- **Cost:** `prime` loads everything near at once (Javadoc). **Internal state:** pieces are handed out as `Level`s
  that only the streamer unloads.
- **Misuse:** `isExact(x, z)` tells whether a height is exact; edges that do not meet are named with both pieces when
  a land is checked by the tools.

## Data model
`land/<name>.land.json`: version, piece size, grid, the map of each place (empty: sea or nothing), the far view's
file. `land/<name>.far`: heights every 16 m and a colour for each. Maps and terrains keep their formats.

## Dependencies
None new.

## Lifecycle/resource ownership
The streamer owns the loaded levels and the far mesh, and drops them in `dispose()`. Files are read on the asset
loading thread that exists; everything else happens on the main thread, in steps.

## Error handling
A piece that cannot be read stays a far view and is named once. Someone who stands where nothing is loaded yet is
held: the game asks `isReady(x, z)`, as with `NavStreamer.ready`.

## Performance considerations
To be set by S3-15; aimed at, driving at 25 m/s:

| | Phone | Desktop |
|---|---|---|
| Streaming in a frame | 4 ms at most | 2 ms |
| Frames over 20 ms | 2% | 0.5% |
| Pieces loaded | 9 to 16 | 25 to 49 |
| Memory | 300 MB | 800 MB |

## Worked example
As the sketch; `demo-wilds` is the full one.

## Acceptance criteria
1. No gap or step at any edge between pieces, or between near and far, in pictures from a moving camera.
2. A ray, a wheel and a drawn triangle agree within 1 cm on both sides of an edge.
3. A walker finds a way through three pieces, and goes on when a piece ahead is loaded.
4. A chest opened, left 1 km behind and visited again is still open.
5. An hour of driving in fast motion does not grow the memory. The limits above.

## Tests
`LandFileTest`, `LandStreamerTest` (order, budget, dropping, half loaded ones), `LandEdgeTest` (heights, rays,
bodies), `LandNavTest`, an allocation test, the phone runs.

## Risks and open questions
1. **S3-15 may say no.** Then part C ends, or stays for the desktop.
2. **Question: is 2 × 2 km enough?** *Proposed:* yes; navmeshes end at about 2 km as well (4,096 tiles of 32 m).
