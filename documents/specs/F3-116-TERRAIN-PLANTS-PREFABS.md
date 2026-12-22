# F3-116 — Grass, trees and painted prefabs

- Status: Approved 2026-12-22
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
