# F3-052 — Phone budgets

- Status: Implemented (2026-12-15); approved (2026-12-15, under the developer's approval for the session: "dont stop
  for my approval proceed with default approval for this session"); outline 2026-12-15, expanded during I3-590
- Phase: 4
- Module / package: `ember-android` (audio), `ember-core` (`ember.audio`, `ember.render`, `ember.data`),
  `games/ember-shooter`; ADR3-012
- Depends on: F3-043 (risk 6: the frame drops measured in `demo-world`), F3-039 (streaming), F3-040 (saves), F3-014
  (post effects), the slice's content (F3-048 to F3-051)
- Task: I3-590

## Goal
Make the slice hold 60 FPS on the developer's phone while walking, crossing sectors, saving and fighting, measured on a
build as fast as the one players get.

## Scope
- **A profile build type** for the game: as release (R8, not debuggable), but signed with the debug key and with the
  dev options and the overlay.
- **Sound off the frame** on Android: effects and music are driven from one worker thread (ADR3-012).
- **A render scale** in the engine, and a Resolution setting in the game. Phones start at 75%.
- **R8 rules** for glTF loading, which release builds need to start.
- **The overlay's extra line** gains the last 5 s: average and worst frame, and the worst save.

## Non-goals
- Lower-end phones than the developer's.
- Spreading room builds over frames, generating sectors on a thread and writing saves on a thread. The outline proposed
  them; the measurements did not ask for them (see the notes).
- A resolution that adapts by itself.

## User-facing behaviour
Settings, Graphics gains "Resolution: 75%", which steps through 100, 75 and 50. It applies at once and is kept. The HUD
and menus stay at full resolution.

## API sketch
```java
public interface Renderer {
    float renderScale();                 // 1 at start
    void setRenderScale(float scale);    // 0.25 to 1, else IllegalArgumentException
}
```
Package-private in `ember-android`: `WorkerAudio extends DefaultAndroidAudio`, `WorkerSound implements Sound`,
`WorkerMusic implements Music`. `EmberAndroidLauncher.createAudio` returns the first.

## API review
One engine setting. It is a property of the renderer, not a post effect, because it costs no shader pass: the world is
drawn into the existing scene target and copied to the window with linear filtering. `ember.pixelate` sets its own size
and wins while it is on. Audio's API is unchanged.

## Data model
`settings.json` gains `game.resolution` (50, 75 or 100). The default is 75 on Android and 100 elsewhere; other values
take the default.

## Dependencies
No new library.

## Lifecycle/resource ownership
The audio worker is a daemon thread made with the audio object. On dispose it finishes its queue, for at most 1 s, and
then the sounds are freed. The scene target is the post chain's and is recreated after a context loss as before.

## Error handling
An unknown sound ID does nothing. A call after the worker has stopped is dropped.

## Performance considerations
This task is the budget. Below 100% the world always goes through the scene target, which costs one copy a frame.

## Worked example
In the Warden's fight on the phone: at 100% the average frame is 22.6 ms; Settings, Graphics, Resolution to 75%
and it is 16.7 ms.

## Acceptance criteria
1. The profile build starts on the phone and takes the dev options.
2. The Warden's three phases average 60 FPS on the phone.
3. A walk through the world averages 60 FPS, with no frame over 33 ms after loading.
4. Sounds and music keep their order of calls, limits, loops and fades.
5. The resolution applies at once, survives a restart, and leaves the UI sharp.
6. The release build starts and loads its models.

## Tests
`WorkerSoundTest`, `WorkerMusicTest` (4); `GdxAudioTest` (the volume is set only on change); `PostEffectsTest` (the
scale's range and sizes); `SettingsMenuTest` (5); `PrefabLibraryTest` (the R8 rules). 1, 2, 3 and 6 on devices.

## Risks/open questions
See the notes.

Outline questions answered: 1, yes, the profile build type. 2, neither: generation takes about 1 ms. 3, 60 FPS with no
frame over 33 ms.

## Implementation notes (2026-12-15)
**Measured on the phone** (Android 13, 2408×1080, profile build, seed 7; "worst" is the worst frame of a 5 s window)

| What | Before | After |
|---|---|---|
| The Warden, phase 1, player standing still, average | 24.1–25.1 ms (37–41 FPS) | 16.65–16.68 ms (60 FPS) |
| The same, worst | 102–142 ms | 22–30 ms |
| The Warden, phases 1, 2 and 3, player moving, average | not measured | 16.66–16.69 ms (60 FPS) |
| The same, worst | not measured | 24–31 ms |
| Walk, average | 16.7–17.5 ms (57–60 FPS) | 16.64–16.70 ms (60 FPS) |
| Walk, worst | 45–66 ms | 23–34 ms |

- "Before" for the fight has none of the fixes. "Before" for the walk already had the sound effects on the worker and
  75% resolution, but not the music. There is no walk measured with none of the fixes.
- **Corrected in I3-600 (2026-12-15).** The first version of this table said "phases 1 to 3" for the first two rows.
  That was wrong: the `boss` option starts one hit *before* a phase, and nobody shot, so all of those runs were phase 1
  with the Warden standing on a still player, who absorbed every bolt. The "player moving" rows were measured
  afterwards with the scripted fight (F3-053), 3 windows a phase, with the camera at its normal distance.
- "After" for the walk is 24 windows over one walk of two minutes, the first (loading, 1.3 s) left out.
- **Resolution alone**, the still player's fight, all sound fixes but the music in: 100% 22.6 ms, 75% 16.7 ms.

**What caused the slow frames** (from sampling the GL thread's stack while a frame was late)
- **Sound effects:** `SoundPool.play` blocks for about 10 ms, and a ring of bolts landing together played a dozen.
- **Music:** setting the volume every frame of a fade, starting and stopping a track. The engine also set an unchanged
  volume every frame.
- **The average frame** was limited by the GPU's fill rate, which the resolution fixes.

**What the measurements did not ask for**
- **Sector generation:** worst 1.8 ms (the debug build showed 3–9 ms).
- **Room builds:** usually under 9 ms, once 10.8 ms.
- **Saves:** 13.0 ms at worst in the final walk, 19.9 ms in an earlier one. Most of that is waiting for the storage.

**Found while building**
- **Release builds crashed at start** in anything that loads glTF, because R8 stripped what gdx-gltf's loader reads by
  reflection. `KeepRules` now writes the rules, so every game gets them.

**Checks run (2026-12-15)**
- `gradlew -q check :games:ember-shooter:android:assembleDebug :games:ember-shooter:android:assembleRelease --continue`
  exited 0 (0 failures in the test reports).
- The release APK on the phone: the title, then a run with its models (criterion 6).
- The API 23 emulator (profile build): 20 rooms into the walk without a crash, 26 ms a frame, of which the engine's own
  work is 2.7 ms.
- Screenshot: `F3-052-phone-boss.png`.

**Deviations**
- **Criterion 3 is just missed:** 2 of the 23 walk windows had a worst frame over 33 ms (33.3 and 34.4 ms). Both are
  single frames. Their cause was not looked for; a room build or a save in the same frame is the likely one.

**Risks**
1. **No one has listened** to the result: whether effects feel late from the worker, and fades sound smooth.
2. **Pausing the app** while music calls are queued was reasoned through, not tested on the device.
3. **The demos' release builds** were not started after the R8 fix.
4. **Heat:** the longest run measured was about two minutes; a phone slows down when hot.
5. **Desktop** was not measured.
