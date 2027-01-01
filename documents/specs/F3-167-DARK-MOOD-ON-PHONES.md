# F3-167 — A dark mood on phones, as far as the phone allows

- Status: Implemented 2026-12-25 (I3-1730), not reviewed; approved by the developer 2026-12-23 with the proposed defaults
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
`Exposure`, `LitFog`, `SpotLight.castsShadows`, `SkyLight` and `Lighting.mostLights` work on `LOW_POLY` as far as a game
asks for them. Each part has its own switch:
```java
@PublicApi public enum RenderFeature { TONE_MAPPING, COLOR_TABLE, BRIGHT_TARGET, LIT_FOG, MANY_LIGHTS, LAMP_SHADOWS,
        SKY_LIGHT, DARK_CORNERS }
config.features.add(RenderFeature.LIT_FOG);              // the game asks; none by default
renderer.graphics().features.remove(RenderFeature.LIT_FOG);   // a level or a player's menu turns it off
renderer.has(RenderFeature.LIT_FOG);                     // asked for, on at this level, and the device can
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
**Step 1, measured.** Spike S3-14 (`demos/spike-s3-14`, throwaway) draws the
scene without the engine: 12 lamps, 40 figures, 200 boxes, a shadow of 2048, bloom, at 0.75 of the screen as `MEDIUM`
has. Four pictures a frame are drawn off the screen and waited for, so that the display's rate does not hide the cost.
Each part is held against the plain picture just before and after it; three rounds, the second backwards.

RMX3461 (Adreno 642L), release build, 1809 x 810, 2026-12-25, `tools/dev-scripts/phone-mood.sh`. The plain picture takes
6.74 ms; the battery went from 24 to 27 degrees.

| Part | Costs (three rounds) | Limit | |
|---|---|---|---|
| Tone mapping | 0.41 ms (0.37 to 0.95) | 0.3 | 0.11 over |
| Colour table | 0.31 ms (0.30 to 0.32) | 0.2 | 0.11 over |
| Lit fog, simple | 0.45 ms (0.43 to 0.47) | 1.0 | fits |
| Lit fog, in steps | 1.52 ms (1.46 to 1.52) | 1.5 | 0.02 over |
| Brighter than white | 0.09 ms (0.08 to 0.09) | 1.0 | fits |
| More lamps | 1.35 ms (1.33 to 1.37) | 1.5 | fits |
| Shadow of one lamp | 0.86 ms (0.85 to 0.88) | 1.0 | fits |
| Light from the sky | 0.75 ms (0.72 to 0.77) | 0.5 | 0.25 over |
| Dark corners | Not tried: the importer bakes them, no time on the phone | 0 | |
| All together, without the fog in steps | 3.76 ms (3.76 to 3.79) | — | 10.5 ms a picture |

![On the phone](F3-167-phone.jpg)

From the left, row by row: as today, tone mapping; simple fog, fog in steps; 32 lamps, shadow of one lamp; light from
the sky, all together.

**What the numbers leave out**
- The work of the processor. The level is one mesh here. In a first run with 640 meshes the processor was the limit
  (24 ms a picture), which hid the cost of most parts, and one more shadow map cost 5 ms. Only what stands near the lamp
  may go into its map.
- Making the lists of lamps each frame.
- Ten minutes on a warm phone (criterion 2), which can only be held against what is built.

**Proposed after step 1:** brighter than white, tone mapping, the colour table, the simple fog and the shadow of one lamp;
by the single numbers 2.1 ms. Tone mapping and table are 0.1 ms over their limits, but the bright target stays 0.9 ms
under its own. Left for later: more lamps (dearest, and `ADR3-015` would need an amendment), light from the sky and the
fog in steps.

**Step 2, chosen by the developer on 2026-12-25:** everything, and each part can be turned off by itself.

**Step 3, built 2026-12-25. Not reviewed by the developer yet.**
- A part is drawn when the game asks for it (`EngineConfig.features`), the graphics level leaves it on
  (`GraphicsSettings.features`) and the device can. *Low* keeps tone mapping, colour table and dark corners. *Medium*
  has all, with the simple fog. *High* has the fog in 8 steps. `SEMIREALISTIC` has all without asking, as before.
- Editor: menu **Phone**, with a tick for each part and the level that phones start at. It changes the view only.
- Importer: tick **dark corners**, or `./gradlew bakeCorners -Pgame=…`.

**Found on the phone, not on the desktop**
1. **Since I3-1660 no material was drawn on the reference phone,** only the error pattern: its compiler refuses a macro with empty
   brackets (`#define ember_detailFade()`). All three such macros are functions now, and `BuiltInShadersTest` looks for
   more. Phase 10 had been run on the desktop only.
2. The floor shaded itself in the lamp's light, as the phone keeps depths less exactly. On `LOW_POLY` a lamp's map
   begins at 30 cm and allows for more.
3. All parts together took 23 ms, though each alone was fine: the lamp's shadow was looked up inside the loop over the
   lamps. It is looked up once before it now, and the loop reads no textures: a block's list is one number with a bit
   for each lamp, the lamps are uniforms.

**All together on the phone** (criterion 2). RMX3461, release build, *Medium*, 1809 x 810, `demos/spike-s3-14` with the
engine: 24 lamps and a spot light with a shadow, 30 figures, 47 other models, lit fog, a night sky. By
`tools/dev-scripts/phone-mood-engine.sh`, display times.

| Run | Median | Pictures over 20 ms |
|---|---|---|
| No part on | 16.7 ms | 0 of 180 |
| Each of the eight parts alone, the fog in both kinds, 4 s each | 16.7 ms | 0 of 240 each |
| **All parts, the camera moving, minute 1** | 16.7 ms | 3 of 3,592 (0.08%) |
| **Minutes 2 to 9** | 16.7 ms | 0 of 28,808 |
| All parts with the fog in 8 steps, 3 s | 16.7 ms | 17 of 163 (10%) |

- **The budget is held with all parts.** The battery went from 29 to 34 degrees. In the last seconds of the tenth minute
  someone pressed the phone's Home key; a run before it was ended the same way after five minutes, with 4 late pictures.
- There is little to spare in this scene: runs of 3 s right after the start had up to 3% late pictures.
- The fog in 8 steps does not fit beside all the others on this phone. It is for *High*; phones start at *Medium*.
- Each part's cost by itself was not measured again in the engine: waiting for the graphics card slows the phone's clocks
  down, and the numbers jumped by a third.

**The mood on desktop and phone** (criterion 3, for the developer to judge). Left `SEMIREALISTIC`, right `LOW_POLY` with
all parts at *High*, both drawn on the PC from the same environment file:

![Desktop and phone](F3-167-mood.jpg)

**Other criteria**
- 4: the nine pictures of `runPictures` are the same to the byte as before, on both tiers. `demo-fps`, `fight`, on the
  phone: median 16.7 ms, 0 of 1,800 pictures over 20 ms, own work 14.3 ms, as before Phase 10; with the finished
  shaders 0 of 2,088, own work 14.2 ms. Also with them, by display times: `demo-rpg3d` `walk` 4 of 1,796 late (0.22%), `fight` 8 of 1,792 (0.45%; 0.84% on 2026-12-23);
  `ember-shooter` walk 1 of 3,965, the Warden's room 0 of 3,944; median 16.7 ms in all, drawn as before. Met.
- 5: `RenderFeatureTest`: a device that cannot goes without, no error. No such phone was at hand.

**Deviations**
- Lists for blocks of the view instead of tiles of the floor (`ADR3-015`, amended): one way for all cameras.
- The fog is laid over the finished picture, so it covers glass too. `FogVolume` does nothing on `LOW_POLY`.
- Dark corners are kept at the vertices, so they are only as fine as the model.
- All parts run from *Medium*, not from *High* as proposed under "Risks", as the budget holds there.

**Tests:** `RenderFeatureTest` (6), `ScreenFogTest` (2), `CornerBakerTest` (4), a test more in `LightBlocksTest`, `runMoodChecks` on both tiers (it
compares pictures: each part alone changes it, and leaves nothing behind when it is off), editor check `phone`.
