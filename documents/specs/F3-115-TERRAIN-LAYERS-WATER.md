# F3-115 — Terrain layers, paths and water

- Status: Implemented 2026-12-23 (approved 2026-12-22)
- Phase: 7
- Module / package: `ember-editor`, `ember-core` (`ember.terrain`)
- Depends on: F3-114
- Tasks: I3-1230
- Requirements: ED-164, 168, 170

## Goal
Grass on the meadow, rock on the slope, sand at the lake: by rules first, by brush after.

## Scope
- **Layers panel:** up to 4, each with name, colour, texture, size in metres, a step sound's name; order and thumbnails.
- **Paint brush:** chooses a layer; size, strength, edge and noise at the edge; the weights of a point always add up to
  one.
- **Rules:** *Fill by rule* gives each layer a range of height, slope and noise and paints all or a selection. Painting
  by hand afterwards stays, unless the rule is run again.
- **Paths:** a line of points on the ground with a width; the ground is levelled across, eased at the sides, and a layer
  painted. The line is kept in the terrain's file and can be moved; what the path changed is worked out anew from the
  ground without it.
- **Water:** *Lake* fills from a click up to a height, bounded by the ground that rises out of it; *Shape* takes a drawn
  outline. Height, colours, waves and foam by today's `ember.water` material. Water marks navmesh areas, and is known to
  physics (`waterAt`) and to `Terrain.waterAt`.

## Non-goals
Rivers that flow downhill, waterfalls (a particle effect), waves that move the ground.

## API sketch
```java
public final class Terrain {                                    // added to F3-113's
    public float waterAt(float x, float z);                     // the height of the water, NaN if dry
    public String layerName(int layer);
}
```

## API review
Both are constant time or bounded by the number of waters (at most 16 a terrain) and allocate nothing.

## Data
```json
"layers": [ { "name": "grass", "color": "#6f9a4c", "texture": "texture.grass", "metres": 4 } ],
"paths": [ { "layer": 3, "width": 3, "points": [[10, 12], [24, 30]] } ],
"waters": [ { "height": 2.5, "material": "material.lake", "from": [40, 60] } ]
```

## Performance
A paint stroke of 20 m within 33 ms. A lake of 200 m found within 200 ms.

## Acceptance criteria
1. A rule paints rock above 35 degrees and sand within 1 m of the water; a hand-painted patch survives saving.
2. A path moved leaves no trace where it was.
3. A lake touches the shore without gaps; raising it floods the next hollow and shows it.
4. A walker avoids or wades the water by the filter's costs.

## Tests
`WeightPaintTest`, `LayerRuleTest`, `PathCarveTest` (undo and move), `LakeFillTest`, `TerrainWaterNavTest`.

## Risks and open questions
Paths that work on the ground "without them" need a second copy of the heights near them. *Proposed:* kept in the
editor's file, not in the game's.

## Implementation notes (2026-12-23)
**Built**
- **Games:** `Terrain.waterAt`, `waterOf`, `waters`, `cellWater` (for navmeshes); `TerrainLake` finds a lake along the
  edges of the ground's triangles and makes its surface of flat strips without gaps. Other modules hear of it through
  `LevelWord.applyWater`: `ember-physics` makes a `Water` that fills its box only where the lake is. `NavLevelInput`
  gives the ground under water its word, and cuts it out where it is too deep to wade.
- **Editor:** tools Paint, Path and Water; `LayerPaint`, `LayerRules`, `TerrainPath`, and the panels `TerrainLayers` and
  `TerrainLines`. `TerrainState.under()` is the ground without paths: all brushes work on it, and the paths are laid
  over it again.
- **Guide:** `guide/editor/terrain.md`.

**Deviations**
- The ground under the paths is kept in `"editor"` of the `.terrain.json`, only where the paths changed it: under 12 kB
  for a path of 100 m. A file of its own would have had to be moved, copied and restored with the other two.
- A path names its layer (`"layer": "earth"`), as `steep` does, so that layers can be put in another order. It also has
  `ease`, the width of its sides.
- Places of paths and waters are metres from the terrain's middle, so they stay when the size changes.
- A water has `deep` (0.9 m), as `Water` of physics: a navmesh has no ground where it is deeper, since characters do not
  go in there.
- A rule has the distance to water instead of the height over it. A selection is what the brush covers, *by the rules*.
- Tests: `TerrainPaintTest` holds those of weights, rules and paths; `LakeFillTest`; `NavTerrainInputTest`;
  `WaterTest`.

**Measured** (desktop, 512 x 512 m): the rules paint all of it in 51 ms. Lakes of 200 m are found within the 200 ms
that `LakeFillTest` allows. A paint stroke costs what a sculpting stroke does; it was not measured by itself.

**Checked:** criteria 1 to 3 by the tests and by `runChecks -Ppart=terrain`, which makes a lake, raises it, draws a
path, moves a point, fills by the rules, paints, saves and plays. Criterion 4 by `NavTerrainInputTest`. Not on the
phone.
