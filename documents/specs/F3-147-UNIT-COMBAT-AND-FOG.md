# F3-147 — Units that fight, and the fog of war

- Status: Implemented 2026-12-23
- Phase: 9
- Module / package: `kit.strategy`, `ember.render` (the darkened ground)
- Depends on: F3-029 (weapons), F3-145, F3-146
- Tasks: I3-1540

## Goal
Armies fight by themselves within what they were ordered, and each side sees only what its units see.

## Scope
**Fighting**
- **`UnitFighter`** (component): what it may attack, how far it looks, how far it follows from its place, and its mood:
  `AGGRESSIVE`, `DEFENSIVE`, `HOLD`.
- Orders `attack` and `attack-move`; choosing a target by distance, danger and how much life it has left. Targets are
  looked for by a spatial grid, some units a step, without rays.
- Weapons, health and death from `kit.combat` and `kit.common`; **`DamageTable`:** what each kind of weapon does to each
  kind of armour, in a JSON file.

**Fog of war**
- **`Sight`** (component): radius. **`FogOfWar`:** for each team a grid of 1 m cells: never seen, seen before, seen now.
  High ground and buildings block the view, if the game wants it.
- Enemies out of sight are not drawn, cannot be clicked, and are no target. Buildings seen once stay as they were last
  seen.
- **`GroundShade`** (`ember.render`): a texture laid over the world from above that darkens the lit colour, eased over
  time. It knows nothing of fog or teams, as engine packages name no genre.
- The small map shows the same grid.

## Non-goals
Stealth and detectors, high-ground bonuses, experience of units, lines of fire blocked by one's own units.

## API sketch
```java
@PublicApi public final class FogOfWar extends EntitySystem {
    public FogOfWar(World world, int team, float x, float z, int width, int depth);
    public boolean sees(float x, float z);
    public boolean explored(float x, float z);
    public void reveal(float x, float z, float radius, float seconds);
    public byte[] save();
}
@PublicApi public final class GroundShade {          // renderer.groundShade()
    public void set(float x, float z, int width, int depth, float cell);
    public ByteBuffer cells();
    public void changed();
}
```

## Performance
Phone: 200 units looking for targets 0.5 ms a step; fog for 200 units 0.5 ms a step, spread so that each cell is right
within 0.25 s; the shade at most 0.5 ms a frame. No garbage.

## Acceptance criteria
1. On `attack-move` a group stops for enemies it meets, and goes on when they are gone.
2. `DEFENSIVE` units go back to their place; `HOLD` units never leave it.
3. The damage table decides: the same two armies win or lose by the kind of weapon alone.
4. What no unit of a team sees is not drawn, clicked or attacked by it; the same rule binds the computer player.
5. A building that was destroyed unseen is shown until its place is seen again.
6. Walking units leave explored ground behind them, and it is still explored after saving and loading.

## Tests
`UnitFightTest` (1, 2, 3), `FogOfWarTest` (4, 5, 6), a picture of the shade on desktop and phone.

## Risks and questions
- **Proposed default:** hills block the view, buildings do not.
- The shade is read by every surface shader, so it costs a little everywhere; it is left out of shaders while unused.

## Implementation notes (2026-12-23)
Criteria 1 to 3 are done in `UnitFightTest`, 4 to 6 in `FogOfWarTest`. The pictures of the shade and the times on the
phone come with `demo-strategy` (F3-151); until then its shader has been compiled by no driver.

- **`UnitFighter` holds the weapon itself**: damage, range, time between strikes, speed of the shot. The `Weapon` of
  `kit.combat` finds its hits with rays and bodies, which units do not have. A strike hits whom it was meant for; an
  arrow flies for a time and hits then (`ShotFlies` tells the game to draw it).
- **`Health.invulnerableSeconds` does not count** against units, as many strike one at once.
- **Whoever is hit** by one it does not see goes for them, unless it holds its place or has another order.
- **An order to attack is done** when the target falls in the fight, and fails when it is gone otherwise or lost in the
  fog.
- **`FogSystem`** steps the `FogOfWar` of each team, as a world has one system of a kind. All look round once in 8
  steps. Hills block the view if `setGround` was called; buildings never do.
- **Ghosts:** what stands still and is destroyed unseen goes on being drawn, as models without anything else.
- **`GroundShade`** is an interface like `Decals`; it is off again when the scene's world changes.
- **Found on the way:** who walks past somebody who stands went to the wrong side, and pushed them along in front.
