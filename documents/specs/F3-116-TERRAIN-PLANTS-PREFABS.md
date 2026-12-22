# F3-116 — Grass, trees and painted prefabs

- Status: Implemented 2026-12-23 (approved 2026-12-22)
- Phase: 7
- Module / package: `ember-editor`, `ember-core` (`ember.terrain`)
- Depends on: F3-115; uses `ModelInstances` and `ember.grass` (F3-080)
- Tasks: I3-1240
- Requirements: ED-165 to 167

## Goal
A forest with a clearing, painted in strokes, that the phone can draw.

## Scope
- **Grass:** kinds (model, material, height, sway, tint) painted as density, one value a metre. Blades are placed from
  the density and the cell's position when a chunk comes near, so files stay small and all devices agree. Drawn as
  instances up to a distance that depends on the tier.
- **Trees:** kinds (models by detail, trunk radius, size range, spacing) painted by density and mix, or set one by one.
  Each is stored with place, turn and size. Drawn as instances by chunk, with a shadow; trunks are solid for collision,
  physics and navmeshes.
- **Prefabs:** a brush with a mix of prefabs and weights, density, spacing, random turn and size, tilt to the slope,
  limits of slope, height and layer. Each result is an **ordinary object of the map**, grouped by stroke.
- **Erase** takes only the chosen kinds. **Fill by rule** for all three: layer, slope, height, distance to water and
  paths.
- **Keep clear:** nothing grows inside buildings' footprints, on paths or under water, unless wanted.
- **Counts:** how many grass blades, trees and objects are in view, against the phone's limits.

## Non-goals
Trees that fall or burn (place a prefab), wind for trees beyond today's sway, growth over time.

## API sketch
```java
@PublicApi public final class TerrainPlants {                       // Terrain.plants()
    public int treesNear(float x, float z, float radius, IntArray out);
    public Vector3 treePosition(int tree, Vector3 out); public String treeKind(int tree);
    public void removeTree(int tree);                               // cut down while playing; the game saves it
}
```

## API review
- **Happy path:** plants load with the terrain. **Per-frame calls:** `treesNear`, no garbage. **Cost:** by the trees in
  the radius. **Misuse:** a removed tree's number is refused with a clear message.

## Performance
Phone, low-poly tier: 6 000 blades and 150 trees in view within 2 ms of CPU and 60 frames a second with F3-080's
settings; a chunk's grass is placed within 0.5 ms. Desktop: 60 000 blades, 1 500 trees.

## Acceptance criteria
1. A stroke over a slope puts no tree where the rule forbids it, and trees keep their spacing.
2. The same terrain grows the same grass on desktop and phone.
3. Painted rocks are selected, moved and deleted one by one.
4. The player is stopped by trunks, and guards walk round them.
5. 1 000 painted trees are one undo step.

## Tests
`GrassPlacementTest` (golden), `TreeSpacingTest`, `PrefabBrushTest` (limits, mix), `KeepClearTest`, `TreeColliderTest`,
an allocation test.

## Risks and open questions
Settled by S3-13: trees are entities with an instanced `Model`, with `instancedShadows` on for them on the phone too
(150 trees cost no measurable CPU time). `ModelInstances` stays for grass.

## Implementation notes (2026-12-23)
**Built**
- **Games:** `TerrainPlantData` (the `.plants` file), `TerrainPlants` (`Terrain.plants()`), `TerrainPlantSystem` for the
  grass. Trees are entities in squares of 32 m, grass is `ModelInstances` in squares of 16 m. `LevelWord.applyTrunk`
  tells other modules of a trunk: `ember-physics` makes a cylinder, `NavLevelInput` a block of six sides.
- **Editor:** `TerrainPlanting` (tools and panel), `PlantState`, `PlantRule`, `PlantGround` (what must stay clear) and
  `Scatter` (where things go).
- **Demo:** the valley of demo-tiles has 350 trees and bushes and two kinds of grass.
- **Guide:** `guide/editor/terrain.md`.

**Deviations**
- A tree has one simpler model for far away, not several details.
- Grass needs `TerrainPlantSystem` in the scene, since only the scene knows its renderer. Trees do not.
- A kind of grass without a model gets a built-in tuft.
- A tree's number is right as long as the terrain is not edited; a game saves the numbers of the trees that are gone.
- Prefabs stop at 2 000 a stroke, trees at 100 000 a terrain.
- The tests are `TerrainPlantsTest`, `PlantingTest`, `NavTerrainInputTest` and `HillsTest` instead of one class for
  each.

**Measured**
- Phone (RMX3461), the camera going round the valley at 30 m/s, 350 trees and about 7 000 tufts: 16.7 ms a frame, 7.1 ms
  CPU for the whole demo; it was 4.4 ms before there were plants. The trees cost about 1 ms of it. Growing grass costs
  0.45 ms a frame, with single frames up to 8 ms (29 of 854 over 1 ms). A square used to be made in one go, up to
  23 ms; it is made row by row now. **The 2 ms of the spec were not measured with exactly 150 trees and 6 000 tufts.**
- Desktop: 350 trees and 27 000 tufts take 0.20 ms CPU. The editor shows 6 400 trees and 91 000 tufts at 85 frames a
  second. Filling 512 x 512 m by the rules takes 0.13 s.

**Checked:** criteria 1 and 5 by `PlantingTest`, 2 by a golden value in `TerrainPlantsTest` (not compared on the phone),
4 by `HillsTest` and `NavTerrainInputTest`. For 3, `runChecks -Ppart=terrain` finds the barrels in the map as objects
of their own; they were not moved by hand.
