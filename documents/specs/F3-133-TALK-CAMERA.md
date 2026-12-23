# F3-133 — The camera of a conversation

- Status: Draft 2026-12-23, at template depth, for the developer's review ("Write 7c specs")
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
