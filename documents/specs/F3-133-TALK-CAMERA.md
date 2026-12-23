# F3-133 — The camera of a conversation

- Status: Implemented 2026-12-23. Approved 2026-12-23 with its defaults ("Approve, start")
- Phase: 7c
- Module / package: `kit.dialogue`
- Depends on: F3-132, F3-019 and F3-066 (cameras, probe), F3-026 (clips)
- Tasks: I3-1360

## Goal
A conversation looks like one: the camera goes to the two who talk, shows who speaks, and comes back afterwards.

## Scope
- **`TalkCamera`** (system) takes over the main view while a `Talk` runs, and gives it back with the same place and
  angles as before. The game's rig is switched off for that time.
- **Shots:** `SHOULDER` (past the listener at the speaker), `CLOSE` (the speaker's face), `BOTH` (from the side) and
  `WIDE`. Without any tag it is `BOTH` for the first line and then `SHOULDER` of whoever speaks.
- **Tags in the story** for the rest: `#shot:close`, `#anim:Cheer` (a clip of the speaker, once).
- **One side:** the camera stays on one side of the line between the two, so that nobody seems to change places.
- **Free sight:** a shot that a wall would cover is moved nearer by the `CameraProbe`, or the next shot is taken.
- **Cuts and glides:** in and out in 0.6 s, between shots a cut or a glide as the game sets.

## Non-goals
Cutscenes and timelines, moving shots, depth of field, lips and faces, conversations of three.

## API sketch
```java
@PublicApi public enum TalkShot { SHOULDER, CLOSE, BOTH, WIDE }
@PublicApi public final class TalkCamera extends EntitySystem {
    public TalkCamera(World world, Talks talks, PerspectiveCamera camera, CameraProbe probe);   // probe may be null
    public float inSeconds = 0.6f, outSeconds = 0.6f, betweenSeconds = 0f;    // 0: a cut
    public float fieldOfView = 40f, eyeHeight = 1.55f, side = 0.5f;           // side: metres off the shoulder
    public TalkCamera free(Runnable off, Runnable on);                        // the game's rig, off and on again
}
```

## API review
- **Happy path:** one system after the game's camera system, and `free(() -> rig.enabled = false, ...)`.
- **Units:** metres, degrees, seconds. **Per-frame:** the system, no garbage.
- **Misuse:** the rig left on: `RigGuard` warns, as with any two rigs. An unknown shot or clip in a tag: one warning
  with the story's name, and the shot that would come without the tag.

## Acceptance criteria
1. In every shot the speaker's head is in the middle half of the picture, for two of different heights and on stairs.
2. Over a whole conversation the camera never crosses the line between the two.
3. In a corner with walls on two sides the speaker is seen in each shot (a ray from camera to head is free).
4. After the conversation the game's camera is where it was within 1 cm and 0.1 degrees, also when ended early.
5. Two people 0.8 m and 3 m apart both work.

## Tests
`TalkCameraTest` (all, computed without a window), pictures of the four shots in the demo, looked at.

## Risks
A good picture is a matter of taste: the numbers above are starting values, settled by looking at the demo's pictures.

## Implementation notes (I3-1360, 2026-12-23)
![The first line, two shoulder shots, close, wide](F3-133-shots.png)

- **The constructor also takes the `Time`,** for the seconds of a frame and where moving people are drawn, as the
  engine's camera systems do. Add it after the game's camera system: it writes over that camera, so a rig that was not
  switched off does no harm but still turns with the player's input. `RigGuard` does not know it and does not warn.
- **`Talker.eyeHeight`** was added, for people of different heights. `probeMask` was added: characters should be left
  out of it. If they are not, the listener is looked past as far as possible.
- **Numbers after looking at the pictures** (a figure with a large head, which is harder than a slim one): the shoulder
  shot is 1.5 m behind and at least 0.8 m beside, more when the two stand close, so that the look passes 0.75 m beside
  the listener; the close one is 1.9 m from the face.
- **Too little room** means less than 70% of a shot's way: then the shot with the most is taken. The camera's side is
  that of the game's camera, unless the first shot has too little room there and more on the other side.
- **`#anim:`** is in `Talks`, so it works without this camera. It plays on the speaker's `AnimationLayer`, on the
  other's for a narrator. The engine names an unknown clip.
- **Speakers `player` and `other` without a `Talker` name** are shown without a name, not with that word.
- **The pictures** came from two figures put into demo-fps for the time of the test, as no demo has conversations yet.
  With real walls and characters of the physics it is first seen in I3-1400; the tests use walls and round bodies.
- **Checked:** 3,107 tests, 0 failed, 6 skipped; the module checks; four Android debug builds.
