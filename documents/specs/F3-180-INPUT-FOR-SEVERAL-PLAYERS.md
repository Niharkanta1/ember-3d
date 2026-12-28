# F3-180 — Input for several players on one device

- Status: Ready; approved by the developer 2026-12-28 with the proposed answers
- Phase: 11, part B
- Module / package: `ember-core` (`ember.input`), `kits/kit-gameplay` (`kit.character`, `kit.interaction`)
- Depends on: F-005 and I-530 (gamepads, from Ember2D)
- Tasks: I3-1850

## Goal
Up to four people play at one computer or phone: each with a gamepad, one of them with keyboard and mouse or touch.
Today `Input` mixes all devices into one player and reads only the gamepad used last.

## Scope
1. **`PlayerInputs`:** four seats. Each has an `Input` of its own that hears only its devices, with the same action
   names and bindings as the game's file.
2. **Joining:** a person presses *join* (Start or A; Enter) on a device nobody uses. A game may also seat people
   itself.
3. **Leaving:** a gamepad that is unplugged keeps its seat; the game is told, may pause, and the same or another free
   gamepad takes the seat with *join*.
4. **`context.input()`** stays as it is, all devices together, for menus and games for one.
5. **Kit controls take a seat:** `TwinStickControl`, `CharacterControls` and the interactor get a field `seat`, 0 when
   missing, and their systems a constructor with `PlayerInputs`. `TwinStick` needs nothing: it takes an `Input`.

## Non-goals
Two mice or two keyboards (libGDX sees one), halves of a keyboard as two seats, rebinding for each person, players
over a network, touch controls for more than one.

## User-facing behaviour
"Press Start to join" works. Everybody moves only their own figure. The prompt at a door shows the buttons of who
stands there.

## API sketch
```java
PlayerInputs seats = context.playerInputs();
seats.setJoining(true);                                  // in the lobby
events.on(PlayerJoined.class, e -> spawnHero(e.seat()));
events.on(PlayerDeviceLost.class, e -> pause(e.seat()));

Input second = seats.input(1);                           // an Input like any other
world.addSystem(new TwinStickControlSystem(world, seats));
world.get(hero, TwinStickControl.class).seat = 1;
```
More: `seat(int, InputDevice, int gamepad)`, `leave(int)`, `isTaken(int)`, `count()`, `device(int)`,
`PlayerInputs.MOST = 4`.

## API review
- **Happy path:** joining and one field. **Names:** *seat*, since `Player` is a word of games, not of the engine.
- **Per-frame calls:** those of `Input`; none allocates. **Cost:** each taken seat is read once a frame.
- **Internal state:** an `Input` of a seat cannot change bindings. `setMouseCaught` works only for the seat with the
  mouse.
- **Misuse:** `input(4)` → "Seats are 0 to 3, not 4". A seat nobody has reads as nothing pressed.

## Data model
Nothing saved. `seat` is a new field of three components; prefabs without it are seat 0. `InputBindings` gets one
optional action, `join`, with the defaults above.

## Dependencies
None new: gdx-controllers gives all gamepads; `GdxGamepads` reads them one by one instead of the last used.

## Lifecycle/resource ownership
Belongs to the `EngineContext`. Seats stay when the scene changes; a game empties them in its menu.

## Error handling
Without a gamepad backend only seat 0 can be taken; a line in the log, as today.

## Performance considerations
Four seats read in 0.1 ms on the phone. Allocation test with four.

## Worked example
As the sketch.

## Acceptance criteria
1. Two gamepads and the keyboard drive three figures at once, and none hears another's device.
2. Pulling a gamepad and plugging it in gives the seat back after *join*, on Windows and Android.
3. Every present demo plays as before without a change.
4. One press of *join* seats one person, and does not also fire in the game in the same frame.

## Tests
`PlayerInputsTest` (with made up gamepads: joining, losing, same frame), `GdxGamepadsTest`, the kit's tests with seat
1, an allocation test. **By hand:** two real gamepads.

## Risks and open questions
1. **Two gamepads of one model** may change places when plugged in again. Seats go by libGDX's unique ID where there
   is one.
2. **Question: have you two gamepads to test with?** Without them only made up ones are checked, and the notes say so.
