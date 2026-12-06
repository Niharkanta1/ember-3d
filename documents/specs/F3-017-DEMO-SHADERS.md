# F3-017 — demo-shaders: every shader, effect and post effect

- Status: Implemented (I3-170, 2026-12-04)
- Phase: 1
- Module / package: `demos/demo-shaders` (`dev.ember3d.demo.shaders`)
- Depends on: F3-010, F3-011, F3-013, F3-014, F3-015, F3-016
- Tasks: I3-170

## Goal
Finish `demo-shaders` as one half of the Phase 1 exit gate (`ROADMAP.md`): it shows each built-in shading model,
effect and post effect, and one custom shader written in the demo, on desktop and Android, and its frame times are
measured on desktop, the API 23 emulator and the developer's phone.

## Scope
The demo grew task by task (F3-010 to F3-016); this task closes it:
- **Coverage, checked by a test:** the island scene already uses every built-in material shader (`ember.toon` as the
  game's default, `ember.pbr`, `ember.unlit`, `ember.emissive`, `ember.water`, `ember.dissolve`, `ember.scroll`,
  `ember.rim`, `ember.hologram`), outlines, `Model.flash`, and every built-in post effect (`ember.glow`,
  `ember.pixelate`, `ember.grade`, `ember.vignette`, `ember.fade`, `ember.edges`). It has two shaders of its own: the
  pond's material shader `shader.water` and the post effect `shader.scanlines`. A test fails when a built-in is added
  to the engine and not to the demo.
- **A caption** at the bottom of the screen naming the post preset and its effects, so a person watching (or holding
  a phone) knows what they see, and how to move on: "Preset 2/5: pixelate, vignette — tap or space for the next".
  After a key toggles an effect, the caption lists the effects that are on ("Keys: pixelate, scanlines").
- **Caption text** built from the effects each preset turns on (`PostShowcase.LABELS`), so it cannot drift from
  the presets.
- **Measurements:** frame time per preset on desktop, the API 23 emulator (`ember-api23`) and the phone, written into
  the implementation notes.
- **Run instructions** in this spec (desktop, emulator, phone).

## Non-goals
- New engine features or shaders. Anything the measurements show to be slow is a risk noted here, fixed in its own
  task.
- A menu or per-object labels in the 3D view (picking and debug drawing come in F3-020).
- Camera snapping for pixel art (F3-019).

## User-facing behaviour
- The demo starts on the island with the default post preset; presets change every 6 seconds until a key or a tap.
- The caption sits at the bottom centre, in the UI's default pixel skin, on a dark panel, and does not catch taps
  (a tap anywhere still moves to the next preset).
- Keys as before: 1-7 toggle single effects, 8 outlines, space or a tap the next preset.

## API sketch
No engine API. Inside the demo:

```java
final class PostShowcase {
    /** Each effect's name in the caption, in SHADERS order. */
    static final String[] LABELS = {"glow", "pixelate", "grade", "vignette", "fade", "CRT scanlines", "edges"};
    /** The caption for a preset (0 or more) or for keyed effects (-1). */
    static String caption(int preset, boolean[] enabled);
    /** The caption for the current state; rebuilt only when the preset or a toggle changes. */
    String caption();
    /** True once after the caption changed (the scene then sets the label's text). */
    boolean captionChanged();
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** unchanged; the demo is an example of the engine's public API only (its architecture test checks it).
- **Names:** demo-internal, package-private.
- **Units and conventions:** none new.
- **Per-frame calls:** `update` builds no string unless the caption changed (a toggle or a preset change).
- **Cost:** constant.
- **Internal state:** none handed out.
- **Misuse:** a preset or label array of the wrong length fails the demo test.

## Data model
None new; `input.json` unchanged.

## Dependencies
`ember.app`, `ember.render`, `ember.ui` (the scene's `ui()`, Scene2D `Label`); libGDX. Nothing new.

## Lifecycle/resource ownership
The label belongs to the scene's UI, disposed with the scene (F-012). The default skin's font is the UI's.

## Error handling
None new.

## Performance considerations
- The caption is one label; its text is set only on change.
- Budget (low-poly tier, `TEST_PLAN.md`): 60 fps on the phone in every preset is the target; F3-016 recorded 52-56 fps
  with glow over the water. The emulator's numbers depend on the host GPU and are recorded, not enforced (as F3-009).

## Worked example
```
gradlew :demos:demo-shaders:desktop:run
gradlew :demos:demo-shaders:android:installDebug
```
On the emulator: start `ember-api23` with `-gpu host -feature GLESDynamicVersion` (F3-009), then install as above.

## Acceptance criteria
1. A test checks that every built-in material shader is used by a material of the demo (or is the default shader),
   every built-in post effect is in `PostShowcase`, and the demo has its own material shader and post shader.
2. The caption names the preset and its effects and changes with presets and keys; taps still reach the input.
3. Every preset runs on desktop and the phone without errors; frame times per preset are recorded.
4. The demo starts on the API 23 emulator and shows the scene; its frame time is recorded (or the reason it cannot).

## Tests
- `ShadersDemoTest`: coverage (criterion 1), one label per effect, captions for a preset and for keyed effects.
- Run checks (not automated): criteria 2-4.

## Risks/open questions
- The API 23 emulator may not run the water's scene depth path or may be slow; recorded, not fixed here.
- Glow over the water stays under 60 fps on the phone (F3-016).

## Implementation notes
- **Done (2026-12-04):** `PostShowcase` builds the caption from `LABELS` and the effects that are on, only when a
  preset or key changes; `ModelScene` shows it in the UI's default pixel skin on a `panel` at the bottom centre,
  not touchable. Before this task the CRT scanlines left the automatic presets and their flicker became the
  `flicker` parameter, default 0 (F3-014), so there are five presets.
- **Tests:** `ShadersDemoTest` gained `theDemoShowsEveryBuiltInShaderAndPostEffectAndOneOfEachOfItsOwn` (reads the
  scene's materials from the manifest and compares with `MaterialLibrary.BUILT_IN` and `BUILT_IN_POST`) and
  `theCaptionNamesThePresetsEffectsOrTheKeyedOnes`. `gradlew build`: 672 tests, all passing (`demo-shaders` 12).
- **Measured (2026-12-04), dev build with the debug overlay, camera orbiting:**

  | Preset | Desktop (RTX 4070, 1280×720) | API 23 emulator (`ember-api23`, host GPU, 1920×1080) | Phone (Adreno 620, 2340×1080) |
  |---|---|---|---|
  | 1 glow, grade, vignette | 180 fps, 5.6 ms | 57 fps, 17.7 ms | 56 fps, 17.8 ms |
  | 2 pixelate, vignette | 180 fps, 5.6 ms | 57 fps, 17.7 ms | 58 fps, 17.3 ms |
  | 3 no post effects | 180 fps, 5.6 ms | 57 fps, 17.6 ms | 57 fps, 17.6 ms |
  | 4 glow, grade, vignette, fade | 180 fps, 5.6 ms | 56 fps, 17.8 ms | 58 fps, 17.1 ms |
  | 5 glow, grade, edges | 180 fps, 5.6 ms | 56 fps, 17.9 ms | 52 fps, 19.1 ms |

  Desktop sits at its frame cap in every preset. Each number is one capture in the middle of the preset's 6 seconds.
  Screenshots: `F3-017-desktop.png` (preset 2), `F3-017-emulator.png` (preset 1), `F3-017-phone.png` (preset 5).
  The emulator's numbers follow the host GPU and are recorded, not enforced (F3-009). On the phone single frames
  reach 28-40 ms (overlay "max") while presets switch and targets are created.
- **Emulator start:** `ember-api23` has to stay attached to the shell that starts it, and its saved
  `default_boot` snapshot left adb offline; a cold boot (`-no-snapshot`) works:
  `emulator -avd ember-api23 -gpu host -feature GLESDynamicVersion -no-snapshot`. It reports OpenGL ES 3.1 and copies
  scene depth (no depth fetch).
- **Deviations:** the caption text is built from the effects instead of a list of preset names (one source).
- **Risks:** the phone stays under 60 fps with glow over the water (52-58 fps; F3-016) and with edges (52 fps); the
  scene keeps everything in view at once, more than a game frame usually holds. Not fixed in this task.
