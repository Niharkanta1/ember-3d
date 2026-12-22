# Terrain
A landscape of hills, valleys and hollows that a map stands on.

![A valley about to be stamped beside a mountain and a crater](img/terrain.png)

## Make one
1. Open the map it is for. Press **New terrain** in *Open*.
2. Give it a name and a size. 256 x 256 m with a height every metre is good for phones too. *Lowest* and *highest
   height* are the limits for digging and heaping. *Hills of* gives it some hills to begin with.
3. **Create.** It opens for sculpting, and the map has it.

**Tab** goes from the map to its terrain and back, when the terrain is selected in the map. While you sculpt, the map's
objects are shown, and its fog is not.

## Sculpt
Drag with the left mouse button. The ring shows the brush; the inner ring is where it works in full.

| Tool | Key | What it does |
|---|---|---|
| Raise | R | heaps ground up; with **Ctrl** it digs |
| Smooth | S | evens bumps out. **Shift** does this with every brush |
| Level | L | brings the ground to the height of the first click, or to a height that you set: for places to build on |
| Roughen | U | adds bumps |
| Erase | E | back to the height the terrain began with |
| Ramp | P | drag from one place to another: an even way between them |
| Stamp | M | puts down a mountain, hill, ridge, crater, valley or plateau with one click |
| Rain | W | rain on the brush's place, or everywhere: slopes get gullies, valleys fill |
| Hole | O | opens the ground for a cellar or a cave; **Ctrl** closes it |

- **F** changes the size of the brush, **Shift + F** its strength: move the mouse sideways, then click.
- **Escape** takes a stroke back while you make it. **Ctrl + Z** takes back whole strokes.
- **Keep objects on the ground** is on from the start: the map's objects near the ground rise and sink with it, in the
  same step. This needs the map's tab to be open. Tile maps stay where they are, so level the ground before you build.

**Stamps** show as a net what the ground will be. **Q** turns them. Another *seed* gives another mountain. *Add* puts
the shape on top of the ground, *the higher* and *the lower* take whichever of both is higher or lower. For shapes of
your own choose *Picture* and **Add a picture...**: a greyscale PNG or RAW, where white is high.

**A mountain with a way up:** stamp it, let it rain for some rounds, smooth it a little, then drag a ramp from the foot
to a shoulder, and another one from there.

**See** in the panel draws lines of equal height, and colours red what is too steep for your characters. It also says
how high and steep the ground under the mouse is.

**Size and height files** changes the size later: what fits stays. It also reads and writes all heights as a 16-bit PNG
or RAW, for other landscape programs. Black is the lowest height of the terrain, white the highest.

## Put a terrain into another map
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
`hills.terrain` holds the heights, what is painted where, the holes, the size and the spacing. The editor saves both
together. A program writes it with `TerrainData.write()`; `demos/demo-tiles/make_hills.py` shows the format in Python.
`hills.terrain.json` says how it looks:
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
| "... was changed on disk since you opened it" when saving | another program wrote the heights; saving once more writes yours |
| "this is no .terrain file", or a version or "damaged" message | `data` names another file, the engine is older than the file, or a copy went wrong |
