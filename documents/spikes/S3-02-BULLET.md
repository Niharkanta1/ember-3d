# S3-02 — gdx-bullet: natives, characters and bodies

- Time box: 2 days
- Phase: start of Phase 5 (with S3-03 it decides the Phase 5 task list)
- Related spec/ADR: ADR3-005 (physics through gdx-bullet in `ember-bullet`, no Bullet types in its API)
- Status: plan written 2026-12-16, waiting for the developer's approval and for the download (below). Nothing is
  downloaded and no code is written

## Question
Do gdx-bullet's natives work on desktop, the API 23 emulator and the phone, in debug and R8 release builds? What do a
kinematic capsule character and 200 bodies cost there? Yes or no for the natives, with numbers for the rest.

## Download to approve
gdx-bullet 1.14.2, the version of the libGDX in use, from Maven Central, about 18 MB. Its files were looked up there on
2026-12-16 (they exist; sizes from the server):

| File | Size |
|---|---|
| `gdx-bullet-1.14.2.jar` | 1.4 MB |
| `gdx-bullet-platform-1.14.2-natives-desktop.jar` | 11.9 MB |
| `...-natives-arm64-v8a.jar`, `-armeabi-v7a.jar`, `-x86_64.jar` | 1.5, 1.4 and 1.7 MB |

The library is already accepted in ADR3-005 and listed in the dependency register. In this spike only the throwaway
module uses it. An APK grows by the native library of each ABI.

## Approach
A throwaway module, `demos/spike-s3-02` (`core`, `desktop`, `android`), with launchers copied from `spike-s3-08`.
- **Level:** a floor, boxes as walls, slopes of 30, 45 and 60 degrees, steps of 0.2, 0.4 and 0.8 m, a platform that
  moves sideways and up, and one glTF mesh as a static triangle shape.
- **Bodies:** 200 boxes, spheres and capsules dropped in a heap, stepped at the engine's fixed 60 Hz; their poses copied
  to `Transform`.
- **Character:** one kinematic capsule (1.8 m high, 0.4 m radius) in two versions, driven by the same scripted path:
  - Bullet's own `btKinematicCharacterController`;
  - a small one of ours on convex sweep tests (move, slide, step up, snap to the ground).
- **Queries:** 100 rays and 20 capsule sweeps per step against the full scene.
- **Trigger and joint:** one ghost object that reports enter and exit, one hinged door.
- **Memory:** Bullet objects live outside the Java heap and have to be disposed. The scene is made and destroyed 20
  times, with gdx-bullet's own report of undisposed objects switched on.
- **Same result twice:** the script runs twice on each device, and a hash of all poses is compared, within a device and
  between devices.
- **Measured:** the time per fixed step with bodies falling and at rest, per character and per query; load time of the
  natives; garbage per step; APK size with and without Bullet.

**Where:** desktop, the API 23 emulator and the phone; on Android both a debug and an R8 release build.

**Success**
- The natives load in all builds, with and without R8.
- 200 moving bodies, one character and the queries take under 4 ms per fixed step on the phone.
- One of the two characters passes the level: walks up 45 degrees but not 60, takes the steps of 0.2 and 0.4 but not
  0.8, rides the platform and does not shake or fall through.
- No undisposed objects after 20 scenes.

Equal hashes between devices are not a condition: physics results are not saved or used for world generation.

## Also answered
- **16 KB memory pages:** newer Android devices and Google Play expect native libraries aligned to 16 KB. The alignment
  of the three `.so` files is read from the files and written down.
- **Jolt instead?** ADR3-005 asks to reconsider it in Phase 5. If Bullet passes, it stays. If it fails, the finding
  proposes a Jolt spike with its own download to approve; none is downloaded now.

## Out of scope
- The API of `ember-bullet` and the components: they get specs after the finding.
- Vehicles (Phase 8), soft bodies, ragdolls.
- A good-feeling platformer character: coyote time, wall jumps and ledges come with `kit.character`.
- Animation: spike S3-03, which needs no download.

## Finding
Not run yet.
