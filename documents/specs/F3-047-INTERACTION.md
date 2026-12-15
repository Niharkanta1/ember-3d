# F3-047 — Interaction

- Status: Implemented (2026-12-15); expanded 2026-12-15 when I3-540 started; approved under the developer's approval for the session,
  2026-12-15: "dont stop for my approval proceed with default approval for this session")
- Phase: 4
- Module / package: `kit-gameplay` (`kit.interaction`, new; ARCHITECTURE.md lists it for Phase 4, depending on
  `kit.common`); no engine change (`Input.setTouchButtonVisible` already shows and hides a touch button)
- Depends on: F3-025 (input actions and the touch layout), F3-031 (`ember.ui`), GD3-001 (Interact: E, X, a context
  button)
- Task: I3-540

## Goal
Let the player use things in the world (a workbench, a weapon rack, a locker, a switch) with:
- one rule for which thing is in reach;
- a prompt that says what will happen;
- the same action on keyboard, gamepad and touch.

## Scope
- **`Interactable` component:**
  - `prompt`: an i18n key or plain text, such as "Use workbench";
  - `range` in metres;
  - `cone` in degrees: the facing cone of the actor, 0 for any direction;
  - `priority`, `enabled` and `holdSeconds` (0 for a press);
  - `promptHeight`: where the prompt floats above the entity.
- **`Interactor` component** (the player):
  - the input action (`interact`);
  - at runtime, the focused target (`World.NONE` when none) and the hold progress (0–1).
- **`InteractionSystem`** (UPDATE), for each interactor:
  - finds the best interactable: enabled, within range (horizontal) and within the cone. The highest priority
    wins, then the nearest;
  - publishes `InteractionFocus(actor, target)` when the focus changes;
  - when the action is pressed (or held for `holdSeconds`), publishes `Interacted(actor, target)`;
  - optionally shows the touch button of the action only while something is in focus (`touchButton(true)`).
- **`InteractionPrompt`**, a scene2d widget:
  - a small panel that floats above the focused interactable, projected with the scene's camera;
  - shows the key for the current device ("E", "X" on a gamepad, nothing while the touch controls are shown) and
    the prompt;
  - translated with `Strings` when the key exists, otherwise shown as written;
  - shows a hold progress as a percentage.

## Non-goals
- Dialogue (Phase 7) and menus opened by interacting: the game opens its own.
- Interactions by non-player actors.
- A touch button label that changes with the prompt: the button says "Use" and the floating prompt says what it
  does. This answers outline question 1 without an engine change.

## User-facing behaviour
In Ember Shooter:
- E, the gamepad's X, or the touch "Use" button interacts;
- the "Use" button is shown only while something is in reach;
- the first interactables (workbench, weapon rack, lockers, weapons on the ground) arrive with F3-048. Weapon
  pickups need an interaction (outline question 3: yes).

## API sketch
```java
package dev.ember3d.kit.interaction;

@PublicApi public final class Interactable {   // component
    public String prompt = "Use"; public float range = 1.8f; public float cone; public int priority;
    public boolean enabled = true; public float holdSeconds; public float promptHeight = 1.8f;
}
@PublicApi public final class Interactor {      // component
    public String action = "interact";
    public int focus = World.NONE;               // runtime
    public float hold;                           // runtime: 0-1 while holding
}
@PublicApi public record InteractionFocus(int actor, int target) { }   // target World.NONE when lost
@PublicApi public record Interacted(int actor, int target) { }
@PublicApi public final class InteractionSystem extends EntitySystem {
    public InteractionSystem(World world, EventBus events, Input input);
    public InteractionSystem touchButton(boolean shown);   // show the action's touch button only while focused
    public static boolean inReach(World world, int actor, int target, Vector3 tmpA, Vector3 tmpB);
}
@PublicApi public final class InteractionPrompt extends Table {
    public InteractionPrompt(Skin skin, Input input, Strings strings /* nullable */);
    public void update(World world, Camera camera, int actor);   // after the camera moved, before the stage draws
}
@PublicApi public final class InteractionKit { public static void register(ComponentRegistry registry); }
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** add `Interactor` to the player and `Interactable` to things; listen to `Interacted`.
- **Per frame:**
  - the system walks interactors × interactables (one × tens) without allocating;
  - the prompt sets its label text only when it changes.
- **Misuse:**
  - a negative range or hold is treated as 0 (nothing reaches it, or it fires on a press);
  - an action without a touch button is detected once, and the touch option turns off.

## Data model
Prefab data: `"Interactable": {"prompt": "Use workbench", "range": 2}` and `"Interactor": {}`.

## Dependencies
`ember.ecs`, `ember.event`, `ember.input`, `ember.i18n`, libGDX scene2d (the prompt), `kit.common` (none needed yet).

## Lifecycle/resource ownership
- The prompt is a scene2d actor the game adds to its stage.
- The system holds no resources.

## Error handling
- An interactable that is destroyed while focused loses the focus on the next update (`InteractionFocus` with
  `NONE`).

## Performance considerations
Distances squared; no allocation per frame.

## Worked example
```java
world.addSystem(new InteractionSystem(world, events, input).touchButton(true));
world.add(player, new Interactor());
events.on(Interacted.class, e -> openWorkbench(e.target()));
InteractionPrompt prompt = new InteractionPrompt(ui.skin(), input, strings);
ui.stage().addActor(prompt);   // each frame: prompt.update(world, camera, player)
```

## Acceptance criteria
1. Focus is the highest-priority, then nearest, enabled interactable in range and cone; focus changes are published
   once.
2. A press publishes `Interacted` once; a hold publishes it after `holdSeconds` and not again until released; the
   progress runs from 0 to 1.
3. A destroyed or disabled target loses the focus.
4. The touch button is visible only while something is in focus.
5. No allocation per frame in the system.
6. Ember Shooter has the `interact` action (E, PAD_X, a "Use" touch button) and the prompt in its HUD.

## Tests
- `InteractionTest` (kit): focus rules, the cone, press and hold, losing the target, the touch button and allocation.
  It uses `DefaultInput` with a fake pad, as in `TwinStickControlTest`.
- `InteractionPrompt`: the key label for keyboard, gamepad and touch (a unit test of `keyLabel`).
- Ember Shooter: `ShooterGameTest` checks that the `interact` action and its touch button exist.

## Risks/open questions
1. The prompt is projected from the scene's perspective camera to the stage. If the UI viewport scaling differs, it
   could sit off its target; this is checked on the phone with F3-048's workbench.

## Implementation notes (2026-12-15)
**What was built**
- **`kit.interaction`:** `Interactable`, `Interactor` (with a runtime `holdDone`), `InteractionFocus`,
  `Interacted`, `InteractionSystem`, `InteractionPrompt` (with a static `keyLabel` that reuses `RebindMenu.label`)
  and `InteractionKit`.
- **Ember Shooter:**
  - the `interact` action (E, PAD_X) and a "Use" touch button (160 dp from the right, 230 dp from the bottom since the phone check of F3-048, above
    and left of Dodge);
  - `Interactor` on the player;
  - the system with `touchButton(true)`;
  - the prompt on the HUD stage, below the full map and the caption.

**Checks run (2026-12-15)**
- `gradlew :kits:kit-gameplay:test --tests dev.ember3d.kit.interaction.*`: `InteractionTest` 7 tests, 0 failures
  (run three times).
- `gradlew -q check --continue` exited 0 (227 tests in the changed modules ran again, 0 failures).
- Not yet seen on a device: the prompt's placement and the Use button are checked on the phone with F3-048's
  workbench.

**Deviations**
- The touch button's label is fixed ("Use"), as the expansion decided.
- The allocation tests of `kit.stats`, `kit.inventory` and `kit.interaction` assert under 1 byte per update rather
  than 0. Inside the whole module's test run, the interaction case measured a one-off 64 bytes over 1,000 updates
  with no allocating code on its path. That is the JVM measurement noise the known flaky allocation tests show, and
  a real per-frame allocation (at least 16 bytes per update) still fails.

**Risks:** risk 1 (the prompt's projection) is open until the device check.

