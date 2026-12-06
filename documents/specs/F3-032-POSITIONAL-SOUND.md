# F3-032 — Positional sound

- Status: Implemented (I3-380, 2026-12-06; approved under the developer's standing approval of 2026-12-04, open
  questions taken as proposed)
- Phase: 2
- Module / package: `ember-core`:
  - `dev.ember3d.audio`: 3D `playAt`, world loops, distances, the listener; `SoundEmitter` and `SoundEmitterSystem`;
  - `dev.ember3d.audio.internal`: `GdxAudio` (gain and pan from the listener, loops re-panned every frame);
  - `dev.ember3d.app`: `EmberGame` hands the renderer's camera to the audio each frame; `dev.ember3d.data` registers
    `SoundEmitter`.
  - `kits/kit-gameplay` (`kit.combat`): fire and impact sounds on `Weapon`.
- Depends on: F-011 (Ember2D's audio service, carried over), F3-002 (the perspective camera), F3-029 (weapons and
  impacts), F3-031 (the same hooks for particles); GD3-001 (shots, hits and deaths are heard where they happen)
- Tasks: I3-380

## Goal
Ember2D placed a sound left or right of a 2D camera. In Ember3D a shot, a hit or a burning barrel happens somewhere in
the world: it should be louder when near, fade out with distance and come from the side it is on. The engine gets a
listener that follows the camera, sounds played at a world position, looping sounds that can move, and an emitter
component for steady sources on entities. Everything stays within what libGDX offers on desktop and Android: one
volume and one stereo pan per playing instance.

## Scope
- `Audio.playAt(soundId, x, y, z)` and `playAt(soundId, x, y, z, volume, pitch)`: one-shot sounds at a world
  position. They replace Ember2D's 2D `playAt(soundId, worldX, worldY)`, which the engine never wired up.
- `Audio.loopAt(soundId, x, y, z, volume, pitch)`: a looping sound at a world position. It returns an instance ID
  for `setSoundPosition(instance, x, y, z)`, `stop(instance)` and `isLooping(instance)`. Gain and pan of every loop
  are recomputed each frame as the listener and the loop move.
- `Audio.tether(instance)`: a loop that stops by itself at the first frame in which its position was not set, for
  loops owned by entities (destroyed entities and cleared scene worlds have no removal hooks).
- Distances: within `near` a sound plays at full volume; between `near` and `far` its gain falls linearly to 0;
  beyond `far` a one-shot is not played and a loop is silent (it keeps running). `setDefaultDistances(near, far)`
  (defaults 4 m and 30 m) and `setDistances(soundId, near, far)` per sound.
- Pan: the side of the listener the sound is on, `dot(direction to the sound, listener right)`, reduced towards the
  centre within `near` (a sound at the listener is centred).
- The listener: by default the engine sets it every frame from the renderer's camera. When the camera looks down
  (its direction's y below -0.25) the listener is the point where the view ray meets the ground plane (y = 0), at
  most 100 m away, so a raised top-down camera hears the play area as the player does; otherwise it is the camera's
  position. Its right is the camera's right. `setListener(x, y, z, rightX, rightY, rightZ)` overrides it (for
  example, to hear from the player), `listenFromCamera()` gives it back to the camera. Without a camera (tests,
  boot) the listener is at the origin, right = +X.
- `SoundEmitter` (component: `sound`, `volume`, `pitch`, `playing`) and `SoundEmitterSystem` (`UPDATE`): a tethered
  loop at the entity's world position while `playing`; stopped when `playing` turns false, when the entity is
  destroyed or its world is cleared (by the tether), and restarted if it was stopped from outside.
- `kit.combat`: `Weapon.fireSound` and `Weapon.impactSound` (asset IDs, null = none); `ProjectileSystem.audio(Audio)`
  plays them at the muzzle and where a projectile lands, as it does the particle effects (F3-031).
- `ComponentRegistry` registers `SoundEmitter`, so prefabs can place sound sources.
- demo-shaders: an impact sound where projectiles land and a crackling loop on the burning crater, from two small
  mono WAV files generated for the demo.

## Non-goals
- HRTF, Doppler, occlusion by walls, reverb zones, OpenAL's own 3D sources: libGDX exposes none of them on both
  platforms. One volume and one pan per instance is the model.
- Front/back cues: a sound behind the listener sounds like one in front.
- Curved fall-off (inverse-square, custom curves); linear is predictable and easy to tune. A curve can be added later
  without breaking the API.
- Positional music. Music stays as it is (F-011).
- Pausing sounds with the game: as in F-011, game pause does not touch audio; the app being suspended pauses
  everything.
- Stereo sound files: libGDX pans only mono sounds; stereo files play centred. Documented, not converted.

## User-facing behaviour
A shot to the right of the screen is heard on the right; one far across the arena is quieter, and one beyond 30 m is
not played at all. A fire on a barrel is heard more on the left as the camera moves right past it, and falls silent
when the camera moves away; when the barrel is destroyed or the scene ends, its crackle stops.

## API sketch
```java
// ember.audio.Audio: the 2D playAt(soundId, worldX, worldY) is replaced by:

/**
 * Plays a sound at a world position: its gain falls with the distance from the listener (full within near, silent at
 * far) and it is panned by the side it is on. Not played beyond far. Returns the instance ID, or -1.
 */
long playAt(String soundId, float x, float y, float z);

long playAt(String soundId, float x, float y, float z, float volume, float pitch);

/** Starts a looping sound at a world position; it plays until stopped, silent while beyond far. Returns the
 *  instance ID, or -1 if nothing played. */
long loopAt(String soundId, float x, float y, float z, float volume, float pitch);

/** Moves a loop started with loopAt; ignored for other or stopped instances. */
void setSoundPosition(long instance, float x, float y, float z);

/** Stops one instance (a loop or a one-shot). */
void stop(long instance);

/** True while a loop started with loopAt is running. */
boolean isLooping(long instance);

/**
 * Ties a loop to its owner's updates: it stops by itself at the first frame in which setSoundPosition was not called
 * for it. For loops on entities, which may be destroyed or cleared with their scene.
 */
void tether(long instance);

/** Full volume within near metres, silent beyond far (near < far); the default for every sound: 4 and 30. */
void setDefaultDistances(float near, float far);

/** The distances of one sound; overrides the default. */
void setDistances(String soundId, float near, float far);

/** Hears from this point with this right direction (any length) instead of the camera, until listenFromCamera(). */
void setListener(float x, float y, float z, float rightX, float rightY, float rightZ);

/** The listener follows the renderer's camera again (the default). */
void listenFromCamera();

// ember.audio
@PublicApi
public final class SoundEmitter {
    /** A sound asset ID; mono, to be panned. */
    public String sound;
    public float volume = 1f;
    public float pitch = 1f;
    /** Loops while true. */
    public boolean playing = true;

    long instance = -1;   // the running loop
    String started;       // the sound it was started with
}

@PublicApi
public final class SoundEmitterSystem extends EntitySystem {   // UPDATE
    public SoundEmitterSystem(World world, Audio audio);
}

// ember.audio.internal.GdxAudio (engine hooks)
public void setCamera(Camera camera);   // each frame, before update(realDelta)
public void update(float realDelta);     // fades, then loops: tether check, gain and pan

// kit.combat.Weapon
public String fireSound;     // played at the muzzle on each shot
public String impactSound;   // played where a projectile lands
// kit.combat.ProjectileSystem
public ProjectileSystem audio(Audio audio);
```

## API review (`CODING_GUIDELINES.md`, "API design")
- Instance IDs stay `long`, as libGDX and F-011 have them; -1 means nothing played, and every instance method
  ignores -1 and unknown IDs, so callers need no checks.
- Breaking change: the 2D `playAt(id, x, y)` is removed, not deprecated. It was never wired to a camera in Ember3D and
  a 2D overload beside the 3D ones would be read as "on the ground plane". Nothing in the repository calls it.
- `tether` is explicit rather than the default for loops: a game's own loop (an ambience at a fixed point) should not
  need a call every frame.
- Distances are per sound ID, like limits (F-011): sounds are tuned once, not at each call.
- The listener override is a pair of calls rather than a mode enum; `listenFromCamera()` reads as what it does.

## Data model
- `SoundEmitter`: public fields `sound`, `volume`, `pitch`, `playing` (serialised by the component registry), plus
  package-private run-time state (the loop's instance ID and the sound it was started with), not serialised.
- `GdxAudio` keeps a list of running loops (sound ID, `Sound`, instance, position, volume, pitch, tethered, moved
  this frame), pooled, and a map of per-sound distances.

## Dependencies
- libGDX `Sound.play/loop(volume, pitch, pan)`, `Sound.setPan(instance, pan, volume)`, `Sound.stop(instance)`,
  `Camera` (position, direction, up). No new libraries.
- `ember.audio` stays at tier 3: `SoundEmitterSystem` uses `ember.ecs` only.
- `kit.combat` uses `ember.audio.Audio`, as it uses `ember.particles.Particles`.

## Lifecycle/resource ownership
- Loops are owned by `GdxAudio` until stopped; `stop(String)`, `release(assetId)` (before an asset is unloaded) and
  `stopAll()` (shutdown) also end the loops of that sound.
- Tethered loops end within one frame of their owner going away. A scene covered by another (or a scene transition)
  does not run its systems, so its emitters fall silent and restart when it runs again.
- While the app is suspended, `update` does nothing (no loop is stopped by the tether), and all sounds are paused.

## Error handling
- `near` must be ≥ 0 and `far` > `near`, otherwise `IllegalArgumentException`.
- Unknown sound IDs fail as `play` does (the asset service's error). An emitter with a null sound does nothing.
- NaN positions: the sound is treated as beyond `far`.

## Performance considerations
- One-shots: a distance and a dot product per call; no allocation.
- Loops: one `setPan` per loop per frame. Steady state allocates nothing (pooled loop records, an array list). A
  benchmark keeps 32 loops and 64 emitters under 0.05 ms per frame on the desktop.
- `SoundEmitterSystem` asks for the world position of each emitter once a frame.

## Worked example
```java
// a scene's enter(): a burning barrel and a shot heard where it lands
world.addSystem(new SoundEmitterSystem(world, context.audio()));
int barrel = world.create();
world.add(barrel, new Transform()).teleport(-6f, 0f, 5f);
SoundEmitter fire = world.add(barrel, new SoundEmitter());
fire.sound = "sfx.fire";
fire.volume = 0.6f;
context.audio().setDistances("sfx.fire", 2f, 18f);

// in update(): a landing at (x, 0, z)
context.audio().playAt("sfx.impact", x, 0f, z, 0.8f, 1f);
```

## Acceptance criteria
1. `playAt` at the listener plays at full volume, centred; between near and far the volume falls linearly; beyond
   far nothing plays (-1). Category volumes and the call's volume multiply in.
2. A sound to the listener's right pans right (and left to the left), at full pan when beyond `near` straight to the
   side; pan shrinks towards 0 as it gets closer than `near`.
3. Per-sound distances override the defaults; invalid distances throw.
4. The camera listener: a camera looking down hears from the ground point it looks at; a level camera from its
   position; right is the camera's right. `setListener` overrides it until `listenFromCamera`.
5. A loop's gain and pan follow its position and the listener each frame; beyond far it is silent but running;
   `stop(instance)` ends it.
6. A tethered loop not moved during a frame stops at the next update; one moved every frame keeps playing.
7. A `SoundEmitter` loops at its entity while `playing`, follows it, stops when `playing` turns false or when the
   entity is destroyed or its world cleared, and restarts if its loop was stopped from outside.
8. A weapon's fire and impact sounds play at the muzzle and the landing point.
9. Steady state with loops and emitters allocates nothing.
10. demo-shaders plays the impact and crater sounds on desktop and Android without errors.

## Tests
- `GdxAudioTest` (recording fake sounds): criteria 1-6, the 2D test rewritten for 3D; stop/release/stopAll end loops.
- `SoundEmitterSystemTest`: criterion 7, with a world, a `GameLoop` and the recording audio.
- `ProjectileSystemTest`: criterion 8.
- `AudioAllocationTest`: criterion 9; `AudioBenchmarkTest`: the budget above.
- The component listings (`EngineContextTest`, `PrefabLibraryTest`, `ComponentSchemaTest`) gain `SoundEmitter`.
- Manual: demo-shaders on desktop and the phone (criterion 10). Sound cannot be heard in the development session;
  the check is that the demo runs with the sounds loaded and playing, without errors in the log.

## Risks/open questions
- Proposed: linear fall-off, defaults 4 m / 30 m (GD3-001's arena is about 30 m across).
- Proposed: the listener on the ground point for downward cameras, rather than the camera position or the player.
  Games that want the player's ears call `setListener` each frame.
- Proposed: loops ignore instance limits (`setLimit` applies to one-shots); a game controls how many loops it starts.
- Risk: OpenAL on desktop ignores pan for stereo buffers; stereo assets play centred. The demo uses mono files and the
  javadoc says so.
- Risk: Android's `SoundPool` has a small number of streams; long loops take one each. Not a concern at the demo's
  scale; noted for demo-arena.

## Implementation notes (2026-12-06, I3-380)
- As sketched. `GdxAudio.setCamera(Camera)` is called by `EmberGame` before `update`, with the previous frame's
  camera; `GdxAudio.listener()` exposes the listener for tests.
- `kit.combat`: the fire sound plays once a volley (from `WeaponSystem`, at the muzzle), not once a projectile, so a
  ring of eight shots is one sound.
- `stop(long)` of a one-shot asks every sound used so far; instance IDs are global in both libGDX backends.
- Fixed in passing: `play` with a limit allocated a capturing lambda per call (F-011 code), which the allocation
  test found once positional sounds played every frame.
- demo-shaders: `sounds/impact.wav` (0.3 s) and `sounds/fire.wav` (1.9 s loop), mono 22 050 Hz, generated by a
  script for the demo; one landing in 20 is heard (300 bolts land about a hundred times a second), at most four at
  once.
- Checked: the desktop and phone demos run with the sounds loaded and no errors (`F3-032-desktop.png`,
  `F3-032-phone.png`, which look as F3-031's: sound is not visible). On the phone the system log shows the crater's
  loop panned left (left 0.39, right 0.03) and its volumes changing frame by frame as the orbit camera moves. The
  sound itself could not be heard in the development session.
