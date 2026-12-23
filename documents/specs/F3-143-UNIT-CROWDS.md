# F3-143 — Many animated models at once, and detail by distance

- Status: Implemented 2026-12-23
- Phase: 9
- Module / package: `ember.render`, `ember.animation`
- Depends on: S3-05, F3-018 (instancing), F3-036 (culling), F3-067 (animation)
- Tasks: I3-1500

## Goal
Hundreds of animated characters and buildings for the price of a few draw calls, with the components games use already.

## Scope
- **`Model.instanced` for skinned models:** those with a **`BakedAnimator`** are drawn together, one instanced draw per
  model part and detail level. Others are drawn as today.
- **`BakedAnimator`** (component): clip, time, speed, loop; written: finished. It shows one clip at a time and changes
  from one to the next at once.
- **Baking** when the model is loaded, in memory: every clip named in the asset's manifest entry, as bone matrices in a
  texture, 60 poses a second (S3-05: with 30 a quick clip is up to 37 mm off). No new file format.
- **`tint` per copy:** a team's colour, on the parts whose material says so.
- **`DetailLevels`** (component): up to three models, each with the size on screen below which the next one is taken,
  and a size below which nothing is drawn. It changes back a little later than it changes, so nothing flickers.
- **Culling** copy by copy; shadows for instanced models by *Medium* and *High*.

## Non-goals
Blending clips, animation layers, `PoseOverride`, ragdolls and bone attachments on baked models: a unit that needs one
of them has a usual `Animator`. Making the simpler models: that is the
asset's job (S3-05: simplified by a script they look blotchy; at most 1000 triangles for the middle level). Hiding what
stands behind things.

## API sketch
```java
@PublicApi public final class BakedAnimator {
    public String clip;
    public float time, speed = 1f;
    public boolean loop = true;
    public void play(String clip, boolean loop);
}
@PublicApi public final class DetailLevels {
    public String middle, far;                       // model assets; null leaves the level out
    /** Shares of the screen's height. */
    public float middleBelow = 0.2f, farBelow = 0.08f, goneBelow = 0.01f;
}
```

## Performance
- Phone: 200 units in the middle view within the budgets of S3-05; at most 12 draw calls for one model with three
  levels and its shadow. Writing the copies: 0.7 ms a frame.
- Memory: at most 4 MB for a model of 48 bones with 20 s of clips. No garbage per frame.

## Acceptance criteria
1. A baked pose is within 1 cm of the usual animator's at 20 times in each of three clips, for every vertex.
2. 200 units of two models take at most 24 draw calls, shadow included.
3. Each copy shows its own clip, time and tint; a unit out of view costs no copy.
4. The detail level follows the size on screen and does not change to and fro at the limit.
5. After an Android context loss everything looks as before.
6. The components are in the editor's inspector with help, and in its guide pages.

## Tests
`BakedClipsTest` (1), `UnitDrawTest` (2, 3), `DetailLevelsTest` (4), headless with a recording GL; the phone by hand
(5); the editor's component check (6).

## Risks and questions
- S3-05 answered yes on 2026-12-23 (`../spikes/S3-05-UNITS.md`).
- **Proposed default:** no outlines on baked units, as each doubles the draws and vertices.

## Implementation notes (2026-12-23)
![Near view of 200 and middle view of 500 units, tinted, on the desktop](F3-143-units.png)

**On the phone** (RMX3461, *Medium*, release build, with shadows and simpler models, 15 s each, in the spike's scene):

| Units, view | Median | Over 20 ms, at the display | Own work, median / 95% | Draw calls |
|---|---|---|---|---|
| 200, near | 16.7 ms | 0.22% | 5.9 / 8.1 ms | 4 |
| 200, middle | 16.7 ms | 0% | 6.3 / 8.5 ms | 3 |
| 500, middle | 16.7 ms | 0% | 7.9 / 9.5 ms | 3 |

The desktop needs 0.3 to 0.4 ms a frame for 500.

| Criterion | State |
|---|---|
| 1 Within 1 cm | Done: `BakedClipsTest`, every corner, three clips |
| 2 At most 24 draws | Done: `UnitDrawTest` |
| 3 Own clip, time and tint; nothing for those out of view | Done: `UnitDrawTest` |
| 4 Levels do not flicker | Done: `DetailLevelsTest` |
| 5 After a lost Android context | **Not checked by hand.** The picture is a managed texture, which libGDX loads again |
| 6 In the inspector | Done, with help; the page is `../guide/editor/prefabs.md` |

- **Baking** is in the manifest: `"bake": ["Idle", ...]`. Two entries of one file are baked together.
- **Shadows:** *High* only for trees and other instanced models, as measured for F3-083; **units cast them on *Medium*
  too** (`GraphicsSettings.unitShadows`). The spec said both for all, which would cost the phone its trees' budget.
- **A unit casts the shadow of the model one level simpler.** With its own, 1.8% of the pictures were late.
- **Units out of view** still cast shadows into it.
- **`tinted`** is a feature and a parameter of a shader, as `seeThrough` is; `ember.toon`, `ember.pbr` and `ember.unlit`
  have it.
- **`DetailLevels` works for instanced models only.** For others it does nothing.
- A model with a missing clip shows its rest pose, after a message.
