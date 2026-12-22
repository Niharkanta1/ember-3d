# F3-115 — Terrain layers, paths and water

- Status: Approved 2026-12-22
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
