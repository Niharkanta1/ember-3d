# F3-069 — The animation state machine

- Status: Ready (2026-12-17), approved by the developer with its proposals; not started
- Phase: 5
- Module / package: `ember-core` (`ember.animation`, `ember.assets`), `kit-gameplay` (`kit.character`)
- Depends on: F3-067, F3-068, F3-064, F3-065; Ember2D's F-007 (its state machine and file format)
- Tasks: I3-790

## Goal
Which clip a character plays is written in a file, not in code: states, what they play, and when one changes to another.
The character's speed, its contact with the ground and its jumps drive it.

## Scope
- **`AnimationStates`,** a component naming a `*.asm.json` file, and its system.
- **The file:** parameters, states with a clip or a blend by a parameter, transitions with conditions.
- **Blends along one parameter** through any number of clips: idle, walk, run.
- **`CharacterAnimation`** in `kit.character` sets the parameters from the controller and the abilities.
- **Hot reload,** and a dev panel with the state, parameters and last change.

## Non-goals
- A graphical editor for states. State machines inside states. Blends along two parameters (walking sideways): the
  file's form leaves room for them.
- A state machine for the layer of F3-068: games call `play`.

## User-facing behaviour
```json
{ "version": 1,
  "parameters": { "speed": "float", "grounded": "bool", "rise": "float", "land": "trigger", "hang": "bool" },
  "initial": "move",
  "states": {
    "move": { "blend": "speed", "clips": [ { "at": 0, "clip": "Idle" },
                                           { "at": 1.5, "clip": "Walking_A", "speed": 1.8 },
                                           { "at": 5, "clip": "Running_A", "speed": 1.1 } ] },
    "rise": { "clip": "Jump_Start", "loop": false },
    "fall": { "clip": "Jump_Idle" },
    "land": { "clip": "Jump_Land", "loop": false },
    "hang": { "clip": "Ledge_Hang" } },
  "transitions": [
    { "from": "*",    "to": "hang", "when": "hang" },
    { "from": "hang", "to": "fall", "when": "!hang" },
    { "from": "move", "to": "rise", "when": "!grounded && rise > 0.5", "fade": 0.05 },
    { "from": "move", "to": "fall", "when": "!grounded" },
    { "from": "rise", "to": "fall", "when": "finished || rise < 0" },
    { "from": ["rise", "fall"], "to": "land", "when": "land" },
    { "from": "land", "to": "move", "when": "finished || speed > 1" } ] }
```
- `*` is every state but the target. Transitions are tried in the order of the file; the first true one is taken.
- `finished` is true when the state's clip has ended. `after` (seconds) makes a transition wait.
- `fade` on a transition wins over the one on its target state, and that over 0.15 s.

## API sketch
```java
// Happy path: a prefab with "AnimationStates": { "states": "asm.hero" } and, for a character, "CharacterAnimation": {}

@PublicApi public final class AnimationStates {
    public String states;                         // asset ID, manifest type "asm"
    public void set(String parameter, float value);
    public void set(String parameter, boolean value);
    public void trigger(String parameter);        // true for one evaluation
    public float get(String parameter);
    public String state();                        // null before the first evaluation
    public float timeInState();
    /** Changes the state whatever the transitions say: respawn, cut scenes. */
    public void go(String state, float fade);
}
@PublicApi public final class AnimationStatesSystem extends EntitySystem { }       // UPDATE, before drawing
@PublicApi public record AnimationStateChanged(int entity, String from, String to) { }

// kit.character: sets speed, rise, grounded, slide, hang, climb, climbProgress, and the triggers jump, airJump,
// wallJump, land; only those the file declares
@PublicApi public final class CharacterAnimation { public float landSpeed = 4f; }
@PublicApi public final class CharacterAnimationSystem extends EntitySystem { }    // UPDATE, before the one above
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** data only for a character; others call `set`.
- **Names:** states, transitions, parameters as elsewhere. Shorter than Ember2D's `AnimationStateMachine`; the file
  stays `*.asm.json`.
- **Units and conventions:** seconds; parameters have the game's units, here m/s.
- **Per-frame calls:** `set` by name costs a map lookup and allocates nothing.
- **Cost:** conditions are turned into small arrays when the file loads; a character costs some comparisons.
- **Internal state:** none handed out.
- **Misuse:** setting an undeclared parameter or one of another type is logged once with the declared ones.

## How it works
- **The system writes `Animator`:** clip, loop, speed, fade, and for a blend the two neighbouring clips and the weight
  (F3-067). A third clip never mixes in, so a blend costs two clips.
- **In a blend** moving past a middle clip swaps the pair without a fade, as both weights are then 0 or 1.
- **`speed` on a clip** is its playback speed at `at`; between two it is mixed. This keeps feet from sliding; S3-03's
  figures for the dummy are 0.83 m/s walking and 4.58 m/s running at normal speed.
- **Conditions:** numbers, `&&`, `||`, `!`, brackets and the six comparisons, ported from Ember2D's parser.
- **At most 4 changes a step,** then a loop of transitions is reported with its states.
- **`CharacterAnimation`** reads public state and events only. It does not know the file.

## Data model
Manifest type `asm`, `version` 1. The format is Ember2D's with `clip` names of the model in place of clip sets, `blend`,
and lists in `from`. Component `AnimationStates` with one data field.

## Dependencies
No new libraries. The parser and the checks are ported from Ember2D (`documents/TRANSFER.md` gets a line).

## Lifecycle/resource ownership
A file is read once and shared. After a hot reload characters stay in their state if it still exists, else they go to
`initial`.

## Error handling
All problems of a file at once with its name and the place: unknown states, parameters, types or keys; conditions that
cannot be read, with the position; a blend with fewer than two clips or with `at` not rising; states that can never be
reached (a warning). Unknown clips are reported when the first character uses them, as only then the model is known.

## Performance considerations
50 characters at most 0.2 ms a frame on the phone, besides the poses. No garbage.

## Worked example
The dummy as the platformers' hero: the file above with wall slide and climb. Used by both demos.

## Acceptance criteria
1. The file above gives the right state for a scripted run: idle, walk, run, jump, fall, land, hang.
2. Feet slide less than 5 cm a step at speeds from 1 to 6 m/s on flat ground.
3. Transitions follow the order of the file; triggers count once; `after` and `finished` work; `go` works at any time.
4. Every problem is reported as described, several at once.
5. A changed file works at once, and characters keep their state.
6. `CharacterAnimation` sets what the file declares and nothing else, for characters with any set of abilities.
7. The dev panel shows state, time, parameters and the last change with its condition.
8. The budget holds; `gradlew build` passes.

## Tests
`AsmFileTest` (4), `ConditionTest` (from `AsmTest`), `AnimationStatesTest` (1, 3, 5), `FootSlideTest` (2) in
`ember-core`; `CharacterAnimationTest` (6) in `kit-gameplay`. By hand: 7.

## Risks/open questions
1. **Order of the file instead of priorities.** Ember2D has `priority` numbers. **Proposed: order,** which needs no
   numbers and is read from top to bottom.
2. **Ember Shooter** keeps choosing its clips in code. **Proposed: yes;** changing it gains nothing for the player.
3. **Walking sideways and backwards** (blends along two parameters) will be wanted by GD3-002, a shooter that aims one
   way and walks another. It can be added to the file later; the layer of F3-068 covers a part.

## Notes for the implementer (2026-12-17)
Read "Handing over" under Phase 5 in `IMPLEMENTATION_PLAN.md` first.

**Where things are**
- Ember2D's version is in `D:\Coding\AI\ember-2d` (read only): `AsmDefinition`, `AsmLibrary`, `AsmSystem` and
  `AnimationStateMachine` in `ember-core/.../dev/ember2d/animation`, their test `AsmTest`, and
  `documents/specs/F-007-ANIMATION.md`. What is ported gets its line in `TRANSFER.md`.
- `AssetManifest.Type.ASM` loads a `JsonValue`, and `ManifestTool` gives `hero.asm.json` the ID `asm.hero`. Both stay.
- The dev tools' panels are in `ember-devtools`, `devtools/internal/Panels`.

**Settled here**
- **`Ledge_Hang` does not exist** in the dummy's 76 clips; F3-070 makes it. The tests give it the name of a clip that
  does, and criterion 1 checks states, not pictures.
- **Where the parameters come from:** `speed` is the length of `CharacterController.velocity` on X and Z, without the
  platform's part; `rise` is `velocity.y`; `slide` and `hang`, `climb`, `climbProgress` are F3-065's
  `WallMoves.sliding` and `LedgeGrab`. `jump`, `airJump` and `wallJump` come from `Jumped`, `land` from `Landed` with
  at least `landSpeed`.
- **Triggers and fixed steps:** events of several steps in one frame set a trigger once. A trigger that no transition
  used is gone after that evaluation.
- **Off the ground for a moment:** `grounded` can turn false for a step or two at a sharp edge. `fall` should wait
  (`after`, about 0.08 s) so the hero does not flicker; add it to the file of the worked example.
- **Conditions in `ember.animation`** may not use `ember.data`; the parser has no dependencies of its own.

**Who comes first:** this task needs F3-065 for the abilities' state. If F3-065 is not done yet, stop and ask.
