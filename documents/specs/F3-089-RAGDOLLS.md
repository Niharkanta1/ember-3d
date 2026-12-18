# F3-089 — Ragdolls

- Status: Draft at template depth 2026-12-18, written with the rest of Phase 5b's specs (F3-076 to F3-094) for one
  review by the developer
- Phase: 5b
- Module / package: `ember-physics` (`ember.physics`, `physics.internal`)
- Depends on: F3-060 (bodies, sleep), F3-063 (joints), F3-026 and F3-067 (animation, the pose hook), F3-076 (ground
  with an inside), F3-083 (graphics levels); spike S3-09
- Tasks: I3-930

## Goal
Hand a defeated enemy's animated model to physics: **a `Ragdoll` component that names parts by bone**, with sizes and
limits from data, made from the model's pose of that frame, given the last hit's push, and removed when it rests or
after 4 s. S3-09 showed our own ragdoll on Jolt's joints drives the skinned model without a jump; xJolt's `Ragdoll`
cannot be used (its settings cannot take a skeleton).

## Scope
- **Ragdoll data** (`ragdolls/<id>.ragdoll.json`), per skeleton: parts, each with a bone name, a capsule (radius,
  length along the bone, offset), a mass share, and a joint to its parent part (swing cone and twist limits in
  degrees, as Jolt's `SwingTwistConstraint`). S3-09's 12 parts (hips, spine, chest, head, upper and lower arms and legs)
  for the KayKit skeleton ship as the example.
- **`Ragdoll` component:** `data` (the id), `mass` (whole, kg), `push` (an impulse to give at start, and the point),
  `life` (default 4 s), `freezeWhenAsleep` (true).
- **Starting:** when a `Ragdoll` is added to an entity with an animated `Model`, in the next animation update the
  engine reads the pose of that frame (inside the animation hook, `ModelAnimator`, as S3-09), makes the parts' bodies
  at the bones' poses with the bones' current velocities (from the last two poses), joins them, applies `push`, and
  stops the animator. The hand-over moves no bone (S3-09: 0.0000 m).
- **Driving the model:** each frame the parts' poses are written to their bones; other bones follow their parents.
  Written **without allocation and with one matrix product per part** (S3-09: 0.44–0.67 ms for 6 on the phone, to be
  made cheaper).
- **Not meeting itself:** neighbouring parts do not collide (a group filter, internal); parts collide with ground,
  props and other ragdolls; parts are on the `DEBRIS`-like layer the player's capsule ignores (pillar 2).
- **Small fast parts:** the head and hands use `fast` (Jolt's linear cast) so a heap does not push them through the
  ground (S3-09: a head 0.63 m in); with F3-076's inside as the second guard.
- **Limits by graphics level** (F3-083): `GraphicsSettings.ragdolls` (3 on phones, 6 on desktop); a new one beyond the
  limit removes the oldest first. Each is removed (or frozen into its last pose as a plain model, `freezeWhenAsleep`)
  when all its parts are asleep or after `life`.
- **The fallback** (GD3-002 risk 1, kept for enemies without ragdoll data): a fall animation with a single thrown body.

## Non-goals
- Active ragdolls (muscles, getting up), partial ragdolls (an arm hanging), hit reactions blended with animation.
- Ragdolls for the player.

## User-facing behaviour
An enemy that dies flops to the ground, thrown by the shot or blast that killed it, tumbles down slopes and lies still;
after a few seconds it is gone or stays as a still body.

## API sketch
```java
// ember.physics
@PublicApi public final class Ragdoll {                    // component
    public String data;                                     // ragdolls/<id>.ragdoll.json
    public float mass = 70f;
    public final Vector3 push = new Vector3();              // newton-seconds, applied at start
    public final Vector3 pushAt = new Vector3();            // world point; zero: the hips
    public float life = 4f;
    public boolean freezeWhenAsleep = true;
    public boolean active();                                // set by the engine once built
}
@PublicApi public record RagdollEnded(int entity, boolean frozen) { }
public final class PhysicsConfig { /** Ragdolls at once; the oldest is removed first. */ public int maxRagdolls = 3; }
```
Happy path, an enemy's death:
```java
Ragdoll r = world.add(enemy, new Ragdoll());
r.data = "ragdoll.kaykit";
r.push.set(lastHit.direction).scl(lastHit.push);
r.pushAt.set(lastHit.point);
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** add the component with its data id and push; everything else is automatic.
- **Names:** "ragdoll", "part", "bone", "push"; data names Jolt's "swing" and "twist".
- **Units and conventions:** metres, kilograms, degrees, newton-seconds.
- **Per-frame calls:** bone writing (no allocation, fixed arrays per ragdoll, pooled).
- **Cost:** making a ragdoll is 12 bodies and 11 joints (named); stepping is Jolt's.
- **Internal state:** parts' bodies are internal; `active()` only reports.
- **Misuse:** a bone named in the data missing from the model → error at start naming the bone and model, and the
  fallback used; a `Ragdoll` on an entity without an animated model → `IllegalStateException` naming the entity.

## Data model
`ragdolls/*.ragdoll.json`; the component; `PhysicsConfig.maxRagdolls` set from the graphics level.

## Dependencies
xJolt 5.3.0.2 (`SwingTwistConstraint`, `GroupFilterTable`), through `physics.internal` only; `ember.animation` for the
pose hook.

## Lifecycle/resource ownership
Parts and joints are pooled per data id (3–6 sets) and returned when the ragdoll ends; the entity stays (its model
frozen) or is destroyed, as the game chooses on `RagdollEnded`.

## Error handling
As in the API review; a ragdoll that fails to build logs, publishes `RagdollEnded(frozen=false)` and the game falls
back to its death animation.

## Performance considerations
- **Phone:** 3 ragdolls with 150 props: the physics step at most 3.5 ms median (S3-09: 2.75–3.07) and bone writing at
  most 0.2 ms a frame (S3-09: 0.28–0.34, to be cut).
- **Desktop:** 6 ragdolls, bone writing under 0.05 ms.
- Memory flat over 1,000 ragdolls made and removed (S3-09).
- No allocation per frame.

## Worked example
```json
{ "skeleton": "kaykit", "parts": [
  { "bone": "hips", "radius": 0.14, "length": 0.22, "mass": 0.16 },
  { "bone": "spine", "parent": "hips", "radius": 0.13, "length": 0.2, "mass": 0.12,
    "swing": [25, 25], "twist": [-15, 15] },
  { "bone": "head", "parent": "chest", "radius": 0.12, "length": 0.18, "mass": 0.08, "fast": true,
    "swing": [40, 40], "twist": [-50, 50] } ] }
```

## Acceptance criteria
1. The hand-over moves no bone by more than 1 mm; the skin follows without stretching (a picture each on desktop and
   phone).
2. Joints never open by more than 0.1 m; no part ends more than 0.1 m inside the ground in a heap of props (S3-09:
   0.63 m before).
3. The limit holds: a fourth ragdoll on the phone removes the oldest; each ends asleep or after 4 s.
4. Phone budgets above, three rounds; memory flat over 1,000 ragdolls.
5. A model missing a bone falls back with the error.
6. No xJolt type in the public API.

## Tests
`RagdollBuildTest` (pose hand-over, parts by bone), `RagdollLimitsTest`, `RagdollGroundTest` (heap, head),
`RagdollDataTest` (parsing, errors), bone-writing allocation test; pictures and phone numbers in `demo-ground`.

## Risks/open questions
1. **Writing bones** must get cheaper than S3-09's; if one product per part is not enough on the phone, bones of the
   arms and legs are written every second frame.
2. **Each skeleton needs ragdoll data**; the game's three enemies may use two skeletons.
