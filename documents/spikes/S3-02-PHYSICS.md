# S3-02 — Physics: Jolt through xJolt

- Time box: 2 days
- Phase: start of Phase 5 (with S3-03 it decides the Phase 5 task list)
- Related spec/ADR: ADR3-005 (physics in an optional module, no library types in its API). It names gdx-bullet and asks
  to reconsider Jolt in Phase 5; this spike does that
- Status: run 2026-12-16; **the recommendation was accepted by the developer 2026-12-16** (ADR3-005 and ADR3-004
  amended). The developer had chosen to try Jolt first, through xJolt 5.3.0.2. The first version of this plan (for
  gdx-bullet) was never run

## Question
Is xJolt 5.3.0.2 good enough for `ember-physics` on desktop and Android from API 23: do its natives work in debug and R8
release builds, does it free its memory, and what do a character and 200 bodies cost? Yes or no, with numbers.

## The candidates
| | gdx-bullet 1.14.2 | xJolt 5.3.0.2 | jolt-jni 8.0.0 |
|---|---|---|---|
| Engine | Bullet 2.87 | Jolt 5.3 | recent Jolt |
| Lowest Android, as published | not tried | 21 (wrong, see the finding) | 33 |
| Upkeep of the binding | part of libGDX, few changes since 2022 | one developer, being renamed to jJolt | one developer, very active |

jolt-jni is the fallback: it needs API 33, which 68% of devices had in October 2026 (Google's figures), and then only
for games that use physics.

## Downloads
From Maven Central, Apache 2.0: `jolt-core` 0.5 MB, `jolt-desktop` 4.9 MB, `jolt-android` 5.6 MB, and from the same
author's jParser 1.0.0 `loader-core`, `idl-core`, `idl-helper-core`, `idl-helper-desktop` and `idl-helper-android`,
0.8 MB together. `kotlin-stdlib`, which `jolt-android` names, is left out: no class uses it.

## Approach
A throwaway module, `demos/spike-s3-02` (`core`, `desktop`, `android`). The tests run by themselves at the start, one
after the other, and write their results to the log and to a caption; afterwards the heap of bodies is shown.
- **Bodies:** 200 boxes, spheres and capsules dropped in a heap on a triangle mesh, at 60 steps a second, with their
  poses read back as for `Transform`. Measured while falling and at rest, without worker threads and with them.
- **Character:** Jolt's `CharacterVirtual`, a capsule 1.8 m high with a radius of 0.4 m: slopes of 30, 45 and 60
  degrees, steps of 0.2, 0.4 and 0.8 m, standing on a slope, and a platform that moves sideways and up.
- **Queries:** 100 rays and 20 capsule sweeps per step in the same scene.
- **Trigger and joint:** a sensor body that a ball falls through, and a hinge with limits.
- **Contact callbacks:** xJolt's contact listener, without worker threads and, apart from the other tests, with them.
- **Memory:** the scene is made and destroyed 1600 times, and the process's native memory is compared.
- **Same result twice:** a hash of all poses after 600 steps, compared between runs and devices.

**Where:** desktop, the API 23 emulator and the phone (API 33); on Android a debug and an R8 release build.

**Success**
- The natives load in all builds.
- 200 moving bodies, one character and the queries take under 4 ms per step on the phone.
- The character walks up 45 degrees and not 60, takes steps of 0.2 and 0.4 and not 0.8, rides the platform, and neither
  slides on a slope nor falls through.
- Native memory does not keep growing over 1500 scenes.
- No crash in any test. A trigger can be detected.

## Out of scope
- The API of the physics module and its components: they get specs after the decision.
- Vehicles, soft bodies, ragdolls. A good-feeling platformer character (`kit.character`).
- Measuring gdx-bullet or jolt-jni; they are tried only if xJolt fails.

## Finding
**xJolt 5.3.0.2 works well from Android API 29 and not at all on API 23.** Everything else asked for passed, on desktop
and on the phone, in debug and R8 release.

### The minimum Android version
On the API 23 emulator the natives do not load: `dlopen failed: unknown reloc type 16`. The package says minSdk 21, but
its build file compiles for API 29, and `libjolt.so` then keeps thread-local data in a way that Android's loader
understands only from API 29. The relocations are there for all three ABIs, so this is not only the emulator's. It ran
on API 33. **API 29 to 32 were not tried**: 29 is what the build file and the relocations say.

| Lowest API | Devices (Google, 1 October 2026) |
|---|---|
| 23 (the project today) | 99.7% |
| 29 (xJolt) | 93.9% |
| 33 (jolt-jni) | 68.1% |

A game with xJolt that keeps minSdk 23 would install on API 23 to 28 and fail when physics starts.

### Cost of a step, in ms
| | Desktop | Phone, release | Phone, 32-bit release |
|---|---|---|---|
| 200 bodies falling, no workers: median / p95 / worst | 0.57 / 0.95 / 1.06 | 1.41 / 1.63 / 1.76 | 1.59 / 1.98 / 2.02 |
| the same, 2 workers | 0.32 / 0.46 / 0.54 | 0.94 / 1.86 / 2.24 | 1.41 / 2.11 / 2.36 |
| the same, all cores | 0.30 / 0.39 / 0.49 | 2.38 / 3.22 / 3.53 | 2.54 / 3.55 / 4.15 |
| Reading 200 poses | 0.013 | 0.055 | 0.078 |
| 100 rays, 20 capsule sweeps | 0.076, 0.070 | 0.168, 0.120 | 0.346, 0.188 |
| Character | 0.003 | 0.017 | 0.018 |

On the phone bodies, queries, poses and character together take about 2 ms (the goal was 4). Worker threads do not help
there, and using all cores makes it slower: the step should run without workers. At rest the cost stays (1.3 ms): 188 of
200 bodies were still awake after 10 s in this heap (they sleep later; causes and cure in
`../specs/F3-060-PHYSICS-BASE.md`). The character was timed in an almost empty scene.

### The rest
- **Character:** walks up 30 and 45 degrees and not 60, takes steps of 0.2 and 0.4 m and not 0.8, does not slide on
  30 degrees in 5 s, and stays on the platform (1 cm of drift in 10 s). When a platform starts down, Jolt reports the
  character in the air for single steps; a controller must keep the platform's speed then, or it slips 0.2 m.
- **Trigger and hinge:** a sensor polled with `WereBodiesInContact` sees the ball come and go; the hinge stops at 90
  degrees. No body fell through the mesh.
- **Contact callbacks:** right without worker threads. With them the program **crashes**, on desktop (access violation)
  and on the phone: xJolt calls Java from threads that Java does not know.
- **Memory:** flat over 1500 scenes (phone 124.0 to 122.5 MB resident). A deliberate leak of about 32 KB per scene was
  seen as such, so the measurement would have shown one. Java garbage per step: none to speak of.
- **Same result twice:** identical between runs and for any number of workers. Desktop and 32-bit ARM agree bit for bit;
  64-bit ARM differs from step 40 at the latest. Enough for replays on one device, not between devices.
- **Size:** 12.1 MB more in an APK with three ABIs, 4.2 MB of natives for a 64-bit phone. Natives load in 7 to 25 ms on
  the phone. The 64-bit libraries are aligned for 16 KB pages.
- **Upkeep:** one developer. Traps found: `JoltNew.MeshShapeSettings` returns an object that can never be freed (the
  constructor is fine); the Android package leaves out a library it needs; returned objects are overwritten by the next
  call; shapes and constraints are counted by Jolt and must be released, not disposed; R8 needs keep rules. All can be
  hidden in our module.

### Success criteria
| | |
|---|---|
| Natives load in all builds | **No:** not on API 23 |
| Under 4 ms per step on the phone | Yes, about 2 |
| Character | Yes |
| Memory does not grow | Yes |
| No crash, a trigger can be detected | Yes without worker threads, which are not needed |

### Recommendation
Take Jolt, through xJolt 5.3.0.2, with **minSdk 29 for games that use physics**; the core and games without physics stay
on 23. Run it without worker threads. Name our module `ember-physics` and let no xJolt type out of it, so that jolt-jni
can replace it later if xJolt is given up. jolt-jni has the more active upkeep but loses a quarter of the devices more
and was not measured. If API 23 must stay for physics games, gdx-bullet is the one left to try.

If accepted, ADR3-005 (gdx-bullet, `ember-bullet`) and ADR3-004 (minSdk) need an amendment, and an API 29 emulator is
needed for tests (a download).

### Not checked
API 29 to 32; x86_64 on a version that loads it; mid and low-end phones; xJolt's newer name and versions; long sessions.

### How to repeat
`demos/spike-s3-02`: the tests run at the start; on Android the results are also in the app's `results.txt` (external
files folder). `-Ds302.threadedContacts=true` (Android: `--ez threadedContacts true`) runs the test that crashes.
