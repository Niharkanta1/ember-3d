# F3-167 — A dark mood on phones, as far as the phone allows

- Status: Ready; approved by the developer 2026-12-23 with the proposed defaults
- Phase: 10, later; not part of the gate G3-10
- Module / package: `ember.render`
- Depends on: F3-153, F3-156, F3-166, F3-083 (graphics levels)
- Tasks: I3-1730

## Goal
A low-poly game for the phone, seen from above above all, gets as much of the dark mood as holds 60 frames a second.
**Nothing here is promised:** each part is measured on the phone first, and only what fits is built.

## Scope
**Step 1, measure.** A throwaway module draws a toon-shaded level from above (12 lamps, 40 figures, bloom on) and
switches the parts on one by one. On the developer's phone (RMX3461), release build, at `MEDIUM`, three rounds each.

| Part | The simple version | May cost at most |
|---|---|---|
| Tone mapping | At the end of each surface shader, so no brighter target is needed; one curve, one exposure | 0.3 ms |
| Colour table | The table of F3-153 in the same place as today's grading | 0.2 ms |
| Lit fog, simple | No steps along the ray: worked out in one go for the 8 strongest lamps, a quarter of the size, no shadows in it | 1.0 ms |
| Lit fog, in steps | 8 steps at a quarter of the size, with the sun's shadow; only if the one above looks too poor | 1.5 ms |
| Brighter than white | A target of `R11F_G11F_B10F`, where the phone has it | 1.0 ms |
| More lamps | Lists for tiles of the floor instead of blocks, 32 lamps; seen from above, one layer is enough | 1.5 ms |
| Shadow of one lamp | A single map of 512 for the nearest lamp or the player's torch | 1.0 ms |
| Light from the sky | A small cube of the sky, only for soft light and metal | 0.5 ms |
| Dark corners | Baked into the corners of models by the importer; no pass on the phone | 0 ms |

**Step 2, decide.** The numbers and pictures side by side go into this spec. The developer chooses from what fits.

**Step 3, build** what was chosen, each with a graphics level from which it runs (`"from"`, F3-124), and the page
`guide/editor/environment.md` says what a phone shows. The editor's view can show the picture of the phone.

## Non-goals
The same picture as on the desktop; ambient occlusion on the screen, reflection probes, MSAA above what the phone does
today, depth of field, motion blur.

## API sketch
No new classes: `Exposure`, `LitFog`, `SpotLight.castsShadows` and `Lighting.mostLights` work on `LOW_POLY` as far as
they are built. New is only what a game may ask:
```java
@PublicApi public enum RenderFeature { TONE_MAPPING, LIT_FOG, BRIGHT_TARGET, MANY_LIGHTS, LAMP_SHADOWS, SKY_LIGHT }
renderer.has(RenderFeature.LIT_FOG);                     // on this device, at this graphics level
```

## Performance
All chosen parts together: the scene of step 1 keeps a median of 16.7 ms with at most 1% of the frames over 20 ms, for
10 minutes, as a warm phone gets slower. Parts that are off cost nothing.

## Acceptance criteria
1. Every part of the table has a number and a picture from the phone, or a note why it could not be tried.
2. What was chosen holds the budget together, not only one by one.
3. The same environment file has the same mood on desktop and phone; the developer judges two pictures side by side.
4. `demo-fps`, `demo-rpg3d` and `ember-shooter` keep their frame times and their pictures while they ask for none of it.
5. A phone without a feature gets the look of today, without an error.

## Tests
The runs of step 1; `RenderFeatureTest` (5); picture tests (4); `tools/dev-scripts/phone-budgets.sh` for 2 and 4.

## Risks and questions
- One phone says little about others. **Proposed default:** all of it runs from `HIGH` only, except tone mapping and
  the table; phones start at `MEDIUM`.
- Bright targets with blending are not on every OpenGL ES 3.0 device. The engine asks before it uses them.
- `ADR3-015` keeps slots of lamps on `LOW_POLY`. If lists for tiles win, it gets an amendment for approval.

## Implementation notes (I3-1730, begun 2026-12-25)
**Step 1 is ready to run; nothing has been measured on a phone yet.** Spike S3-14 (`demos/spike-s3-14`, throwaway) draws
the scene without the engine: 12 lamps, 40 figures, 200 boxes, a shadow of 2048, bloom, at 0.75 of the screen as
`MEDIUM` has. Each picture is drawn four times a frame off the screen and waited for, so that the display's rate does not
hide the cost. Three rounds, the second backwards. On the desktop it runs and every part shows in its picture.

```powershell
.\gradlew.bat -q --offline :demos:spike-s3-14:android:assembleRelease
```
```powershell
bash tools/dev-scripts/phone-mood.sh
```

**Left out:** dark corners, which the importer bakes and which cost no time on the phone. The lists of lamps are fixed
in the spike; making them each frame is work of the processor and comes on top.
