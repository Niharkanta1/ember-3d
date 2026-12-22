# Terrain
A landscape of hills, paths and hollows that a map stands on. This page is about having one in a map and in a game.

## Put a terrain into a map
1. Open the map, press **Shift + A** and choose the terrain, such as `terrain.hills`. It comes to the map's middle.
   A map has one terrain at most.
2. Move it with **G**, or by *position* in the Object panel. It cannot be turned or scaled.
3. Objects stand on it like on anything else: **Ctrl** while moving snaps them to it.
4. Play the map. It is solid, shots hit it, and enemies find their way over it.

The Tiles demo has an example: the map `map.hills`, a valley with a cottage. The cottage has a cellar, which goes down
through a hole in the ground.

The rest of this page is for those who write the files or the game.

## 1. The files
A terrain is two files. The manifest names both:
```json
{ "id": "heights.hills", "path": "terrain/hills.terrain", "type": "binary", "group": "global" },
{ "id": "terrain.hills", "path": "terrain/hills.terrain.json", "type": "json", "group": "global" }
```
`hills.terrain` holds the heights, what is painted where, the holes, the size and the spacing. A program writes it with
`TerrainData.write()`; `demos/demo-tiles/make_hills.py` shows the format in Python. `hills.terrain.json` says how it
looks:
```json
{ "version": 1, "data": "heights.hills", "look": "toon",
  "layers": [
    { "name": "grass", "texture": "texture.ground-grass", "metres": 6, "step": "grass" },
    { "name": "rock", "texture": "texture.ground-rock", "metres": 8, "step": "stone" } ],
  "steep": { "layer": "rock", "from": 38, "to": 46 } }
```
| Key | Meaning |
|---|---|
| `look` | `toon` (only the sun lights it) or `pbr` (every light does) |
| `layers` | one to four; each has a `texture`, a `color` or both, and `metres`, the size of the texture on the ground |
| `step` | a word for footsteps, read with `terrain.layerStep` |
| `nav` | the kind of navmesh area for this layer, as in [navigation](../06-navigation.md) |
| `steep` | slopes take this layer by themselves: none of it at `from` degrees, all of it at `to` |

In a map (version 5):
```json
"terrain": { "map": "terrain.hills", "position": [0, 0, 0] }
```

## 2. In a game
`LevelLoader.load` makes everything. With `ember-physics` the ground is solid without a word more; with `ember-nav`,
`NavLevelInput` takes it into the navmesh. Ask it things through the level:
```java
Terrain terrain = level.terrain();                  // null when the map has none
float y = terrain.heightAt(x, z);                   // NaN outside and over a hole
float slope = terrain.slopeAt(x, z);                // degrees
String step = terrain.layerStep(terrain.layerAt(x, z));
boolean hit = terrain.raycast(from, direction, 50f, point);
```
All are exact to the drawn triangles, and none makes garbage.

**Characters without physics:** give them a `TerrainWalker` (`maxSlope` in degrees, `offset` above the ground) and add
`new TerrainWalkSystem(world, terrain)` to the scene. **Enemies on a grid:** `terrain.fillGrid(grid, agent)` closes what
is too steep or a hole.

## 3. What it costs
| | Draw calls | CPU a frame | Loading |
|---|---|---|---|
| Phone (realme RMX3461), 256 x 256 m | 20 | 4.4 ms, the whole demo | 0.33 s |
| Desktop (RTX 4070), 512 x 512 m | 45 | 0.13 ms | 0.06 s |

## When something is wrong
| What you see | Why |
|---|---|
| Things fall through | the game has no `ember-physics`, or the place is a hole |
| A wall of rock at the end of a hole | a hole opens every triangle that touches it; leave one cell of room round a house |
| The ground shimmers far away | OpenGL ES 2 has no smaller pictures for its textures; use a larger `metres` |
| "this is no .terrain file", or a version or "damaged" message | `data` names another file, the engine is older than the file, or a copy went wrong |
