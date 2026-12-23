# F3-129 — Hitscan weapons, ammunition and recoil

- Status: Implemented 2026-12-23. Written for Phase 7b under the developer's standing approval ("proceed with
  implementation dont wait for approval. take best default for any approvals", 2026-12-23); not reviewed by them yet
- Phase: 7b
- Module / package: `kit.combat`
- Depends on: F3-029, F3-084 (weapons, shots on physics), F3-127 (kick), F3-121 (beams for tracers)
- Tasks: I3-1320

## Goal
Shots that hit at once: rifles, pistols and shotguns beside the projectiles there are, with ammunition, reloading,
spread that grows, recoil and hits that count more on the head.

## Scope
- **`Weapon.hitscan`:** the shot is cast in the step it is fired, through `ShotQueries` as projectiles are: `pierce`,
  team, push, decal, particles and sounds work the same; `projectile` may be empty.
- **Damage over distance:** `falloffStart`, `falloffEnd`, `falloffDamage` (the share left).
- **Hit parts:** `HitParts` on a target: height bands with a factor and a name (head from 1.45 m: ×2).
- **Event `HitscanHit`:** shooter, target, part, points from and to, normal, damage, for tracers, marks and sounds; a
  miss is one with `World.NONE` as target.
- **`Ammo`** (component): magazine, reserve, `reloadSeconds`, one by one or whole; blocks firing when empty; events
  `Reloading`, `Reloaded`, `MagazineEmpty`. Without the component a weapon never runs dry, as today.
- **`Recoil`** (component): degrees up and aside per shot, a pattern or random within limits, spread that grows by shot
  and falls again, less when aiming; `RecoilSystem` hands the kick to a listener, since a kit does not know the camera's
  owner.

## Non-goals
Bullets that ricochet or go through walls by material; armour; weapon wheels; changing weapons (the game's, as in
Ember Shooter).

## API sketch
```java
public final class Weapon { ... public boolean hitscan; public float falloffStart, falloffEnd, falloffDamage = 1f; }
@PublicApi public final class HitParts {
    public final Array<Part> parts;
    public record Part(String name, float from, float to, float factor) {}
}
@PublicApi public record HitscanHit(int shooter, int target, String part, float fromX, ..., float normalZ,
    int damage) {}
@PublicApi public final class Ammo {
    public int magazine = 30, loaded = 30, reserve = 90; public float reloadSeconds = 1.8f; public boolean singly;
    public boolean reload;                                        // asked; cleared by the system
    public float reloadLeft;                                      // written
}
@PublicApi public final class Recoil {
    public float up = 0.6f, aside = 0.25f, spreadPerShot = 0.3f, maxSpread = 4f, recovery = 8f, aimedShare = 0.5f;
    public boolean aimed; public float spread;                    // written
}
```

## API review
- **Happy path:** `weapon.hitscan = true`, then `weapons.fireAt(player, gun, point)` as for projectiles.
- **Names:** "hitscan" is the genre's word. **Per-frame:** no garbage except the queued events, as projectiles have.
- **Misuse:** `hitscan` with `gravity` or `speed` that matter: ignored and said once.

## Acceptance criteria
1. A hitscan shot damages in the step it is fired; a target behind a wall is not hit; `pierce` 1 hits two in a line.
2. Damage at the start, between and beyond the falloff is as written; the head's factor applies.
3. 30 shots empty a magazine; reloading takes its time, is stopped by changing `reload` back, and never makes rounds.
4. Weapons without `hitscan`, `Ammo` and `Recoil` do exactly what they did (existing tests unchanged).
5. 600 shots a second cost at most 0.2 ms a frame on desktop.

## Tests
`HitscanTest` (1, 2) on planar collision and on physics, `AmmoTest` (3), `RecoilTest`, the existing suites (4).

## Risks
From the eye or from the gun: the shot is cast from the eye to find the point, then from the gun to it, as the physics
shooter does; near a corner the gun may hit what the eye does not see. `demo-fps` shows a mark there.

## Implementation notes (I3-1320, 2026-12-23)
- `Weapon.hitscan` shots are cast by the `ProjectileSystem` in the step of the shot, through the same `ShotQueries`:
  a ray, or a ball with `radius`. Owner, team, `pierce`, push, mark, effects and sounds follow the projectiles' rules.
- `HitscanHit` comes for each target hurt and for the end at a wall or in the air: a shot always has one to draw to.
- `spread` of a hitscan weapon is a cone, as likely everywhere in it; projectiles turn around the vertical as before.
- `Ammo` and `Recoil` are looked after by `WeaponSystem`, for projectiles too. A `singly` reload is stopped by a shot,
  a whole one is not. `auto` reloads when fired empty.

**Deviations:** `HitParts` has four lists (`names`, `from`, `to`, `factors`) in place of a list of records, which
component data cannot have. There is no `RecoilSystem` and no listener: each shot sends the event `Recoiled`, which a
game hands to its camera's `kick`. No recoil pattern, only random within limits. `gravity` and `speed` of a hitscan
weapon are ignored without a word in the log: their defaults cannot be told from values that are meant.

**Checked:** `HitscanTest`, `AmmoTest`, `HitscanOnPhysicsTest`, `CombatKitTest`; the existing tests are unchanged.
**Measured:** 600 shots a second among 60 targets on planar collision: 0.027 ms a step on desktop (limit 0.2).
