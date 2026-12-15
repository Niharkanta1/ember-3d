# ADR3-012: Android sound effects and music are driven from a worker thread

- Status: Accepted (2026-12-15, under the developer's approval for the session; F3-052)
- Date: 2026-12-15

## Context
- On the developer's phone (Android 13) one `SoundPool.play` call blocks its caller for about 10 ms. Part of that is a
  call into the system's audio service.
- `MediaPlayer` (music) has the same cost for starting, stopping and setting the volume, which a fade does every frame.
- The game calls both from the GL thread. When a ring of 12 bolts landed, 12 plays in one frame took about 110 ms
  (F3-052, found by sampling the GL thread's stack during slow frames).
- `CODING_GUIDELINES.md` allows no threads except documented asset-loading threads.

## Decision
- `ember-android` gives libGDX an audio object whose sounds and music queue every call on **one worker thread**
  (`WorkerAudio`, `WorkerSound`, `WorkerMusic`).
- `play` and `loop` return an ID at once. The worker maps it to the real stream when the sound has started.
- The same sound asked for again within 25 ms is **not played again**: the copies would only be louder, and they would
  hold up the queue.
- The worker touches only the sounds, the music and its own map. Game, world and GL state stay on the GL thread.
- A music fade sets only the newest volume when the worker cannot keep up. The engine also sets a music volume only
  when it changes.
- Desktop is unchanged.

## Consequences
- A sound starts a little later than the call, by the time the queue needs.
- `play` cannot report that the device refused a sound; it returns an ID anyway.

## Alternatives
1. **libGDX's `AsynchronousAndroidAudio`:** its `play` returns no usable ID, so instance limits, loops and stopping a
   sound would not work.
2. **Only drop the copies:** one play is still 10 ms of a 16.7 ms frame.
