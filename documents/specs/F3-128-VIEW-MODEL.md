# F3-128 — View models: hands and weapons before the camera

- Status: Implemented 2026-12-23. Written for Phase 7b under the developer's standing approval ("proceed with
  implementation dont wait for approval. take best default for any approvals", 2026-12-23); not reviewed by them yet
- Phase: 7b
- Module / package: `ember.render` (the near layer), `ember.camera` (`ViewModel`)
- Depends on: F3-127, F3-123 (layers, views), F3-010 (world pass)
- Tasks: I3-1310

## Goal
A weapon in the player's hands that never goes through walls, has its own field of view, is lit by the world, and
moves with looking, walking and shooting.

## Scope
- **The near layer:** `renderer.setNearLayer(layer, fieldOfView)`: models of that layer are drawn after everything else
  of the main view, over it, with their own field of view and near plane; with the same light, shadows received, fog
  left out. They cast no shadow, and other views and the depth that post effects read do not have them.
- **`ViewModel`** (component) and **`ViewModelSystem`** (after the camera rig): holds an entity at `hip` or `sight`
  (offset and turn from the eye), eased by `aimed`; **sway** behind the look, **bob** with the walked way, **kick**
  back and up per shot, **lower** (`lowered` 0 to 1) for changing and reloading; all as springs that settle.
- Children of the entity (a magazine, a hand) follow as usual. Where its muzzle is in the world comes from
  `muzzle(out)`, corrected for the different field of view, so that tracers and flashes begin where one sees them.

## Non-goals
Rigged arms with inverse kinematics, weapon animations beyond the springs (a model's own clips play as ever), sights
that render a second picture.

## API sketch
```java
// Renderer
void setNearLayer(int layer, float fieldOfView);                  // layer 1 to 31; -1 for none
// ember.camera
@PublicApi public final class ViewModel {
    public final Vector3 hip = new Vector3(0.22f, -0.2f, 0.45f);  // right, up, ahead of the eye, metres
    public final Vector3 sight = new Vector3(0f, -0.12f, 0.35f);
    public final Vector3 muzzle = new Vector3(0f, 0.05f, 0.5f);   // in the model's space
    public float aimed, lowered;                                  // 0 to 1, by the game
    public float sway = 1f, bob = 1f, kick = 0.06f, kickTurn = 4f;
    public void kick();                                           // a shot
}
@PublicApi public final class ViewModelSystem extends EntitySystem {
    public ViewModelSystem(World world, Renderer renderer, Time time);
    public void muzzle(int entity, Vector3 out);                  // in the world, as seen
}
```

## API review
- **Happy path:** `setNearLayer(1, 55)`, an entity with `Model.layer = 1` and a `ViewModel`. Defaults look right for a
  rifle of 0.7 m. **Per-frame:** the system, no garbage.
- **Misuse:** layer 0 → `IllegalArgumentException` (it is everything else); a `ViewModel` without a near layer works
  but goes through walls, and warns once.

## Performance
One more depth clear and the weapon's own calls: at most 0.3 ms on the phone.

## Acceptance criteria
1. Against a wall 0.2 m away the whole weapon is seen (pixels), and it is lit like a model in the same place.
2. The world's picture is the same without a near model, and post effects' depth never has it.
3. Springs settle to within 1 mm in a second at 30, 60 and 144 frames, and give the same way within 5%.
4. A tracer's start projects within 3 pixels of the drawn muzzle, at hip and at the sight.

## Tests
`ViewModelTest` (3, 4's mathematics); a scripted picture in `demo-fps` (1, 2, 4).

## Risks
Transparent parts of a weapon sort only among themselves. Outlines of near models are drawn as for others or left out,
decided by the first picture.

## Implementation notes (I3-1310, 2026-12-23)
- **The near layer** is drawn after the world's colours by `NearCamera`: the main camera's place and way, its own field
  of view, 0.05 to 5 m, and all depths pressed into the first tenth of the range. So it is in front of everything
  farther than a centimetre from the main camera's near plane, without clearing the depth.
- Near models have the world's lights, fog and received shadows; they cast none, are never culled, and are in no other
  view. `Model.instanced` and `Outline` do nothing for them.
- **`ViewModelSystem`** places the entity with the camera's directions of this frame, so it has to be added after the
  camera's system. Sway falls off, bob goes by the way walked, the kick is a spring worked out exactly: the same way
  at 30, 60 and 144 frames.
- `muzzle(entity, out)` gives the place in the world that is seen where the muzzle is drawn, as far away as it is held.

**Deviations**
- Criterion 2 asked that post effects' depth never has the near layer. Built and looked at, that was wrong:
  `ember.edges` drew the lines of the world behind over the weapon, and the weapon had none. Now effects see it right
  at the camera, and it gets its own outline.
- The system takes no `Time` (sketch): it has the frame's `delta`. `lowerBy` and `walking` are new on `ViewModel`.

**Checked:** `ViewModelTest` (places, sway, kick, bob, the muzzle within a pixel), and pictures of `demo-shaders` by a
script that was not kept: a column held 0.45 m before a wall is seen whole and has the wall's shadow; with the world's
field of view it looks the same as without the near layer; its foot is where `muzzle` says. **Not checked:** the time it
takes on the phone (F3-131), several near models with transparent parts.
