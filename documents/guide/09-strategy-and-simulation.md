# 09 — Strategy and simulation

This chapter is about games seen from above in which many act and one decides: selecting and ordering units, groups
that walk and fight, the fog of war, goods and buildings, people who find their own work, and a computer that plays
against you. The worked examples are `demo-strategy`, a match against the computer, and `demo-sim`, a small colony.

You need maps ([chapter 07](07-editor.md)). How maps for these games are made is in the editor's pages
[Strategy maps](editor/strategy.md) and [Colony maps](editor/colony.md).

> **Status:** written for Phase 9 (G3-9) from the delivered code and the two demos.
> Both games were played by scripts, on the desktop and on a phone; nobody has played them by hand.
> The developer approved the chapter on 2026-12-23.

## 1. Play them first
```powershell
.\gradlew.bat :demos:demo-strategy:desktop:run
```
```powershell
.\gradlew.bat :demos:demo-sim:desktop:run
```

| In both | Mouse and keys | Fingers |
|---|---|---|
| Move the view | WASD, the screen's edge, middle button | One finger |
| Zoom, turn | Wheel, Q and E | Two fingers |
| Select | Click | Tap |
| Build | B, click the place, R turns | *Build*, tap a place, tap it again |
| Pause | Esc | *Menu* |

| `demo-strategy` | | `demo-sim` | |
|---|---|---|---|
| Frame around units | Drag; fingers: hold, then drag | Time stands still | Space |
| Order | Right click; fingers: tap | Speed | 1, 2, 3 |
| Attack on the way, patrol, hold, stop | F, G, H, X | What work comes first | P |
| Groups | Ctrl and 1 to 9, then the number | To the village | H |

In `demo-strategy` you win when the other side has no main house left. In `demo-sim` nobody attacks: have 40 people and
150 meals when the second winter ends. Nothing grows in winter, so fill the stores in autumn.

![Birch Valley by night](../specs/F3-152-night.png)

## 2. The view, and who is meant
```java
StrategyCamera rig = world().add(world().create(), new StrategyCamera());
rig.bounds = new Rectangle(-40f, -40f, 80f, 80f);
world().addSystem(new StrategyCameraSystem(world(), context.renderer().camera(), context.time(), context.input())
        .setGround(ground::heightAt));

Orders orders = new Orders(world(), context.events());
world().addSystem(orders);
Selection selection = new Selection(world(), context.events(), 1);          // 1: the player's team
SelectionControls controls = new SelectionControls(world(), context.input(), context.time(),
        context.renderer().camera(), selection, orders).setGround(ground::heightAt);
```
- **`Selectable`** makes something selectable: its kind, how wide and high it is, and its priority. In a frame with
  units and buildings, only those of the highest priority are taken. **`Team`** says whose it is.
- **`SelectionControls`** reads the mouse and fingers. What a right click means depends on the target:
  `orders.on("gold", GatherSystem.GATHER)`. `orders.only(Order.ATTACK, UnitFighter.class)` keeps the others out of it.
- **`SelectionRings`** and **`SelectionOverlay`** draw the rings, health bars and the frame.
- **An order from your own code:** `orders.give(units, order, queue)`. With `queue` it comes after the present one.
- **Hills at the map's rim:** keep `bounds` about as far from the rim as the camera is from the ground, or it ends up
  behind them.

Without orders, as in `demo-sim`, `Selection.click` with your own `Gestures` is enough.

## 3. Units that walk
A unit is a prefab with `Unit` (speed, radius, rank), `Selectable`, `Team` and `OrderQueue`.
```java
GroupMoveSystem moving = new GroupMoveSystem(world(), grid, orders).setGround(ground::heightAt);
world().addSystem(moving);
orders.give(units, GroupMoveSystem.march(Order.MOVE, x, z, Formation.BLOCK, yaw, true), false);
```
- **`grid`** is a `NavGrid` with cells of 1 m ([chapter 02](02-collision-combat-and-ai.md)). Buildings, trees and rocks
  close their cells.
- **A group** is everybody who gets the same `Order` object. It finds one way for all and arrives in formation:
  `LINE`, `BLOCK`, `WEDGE` or `LOOSE`. Lower ranks stand in front. `true` at the end: all go as slowly as the slowest.
- **Single walks** by your own systems: `moving.walk(unit, x, z, within)`, then ask `arrived` and `failed`.
- In a narrow lane two units on single walks may block each other. After 2.5 s without progress they slip through.

**Many at once** are cheap only if the graphics card moves them:
1. In the manifest, name the clips: `"bake": ["Idle", "Running_A"]`.
2. In the prefab, `Model.instanced` is true and a `BakedAnimator` plays the clips.
3. `DetailLevels` names two simpler models for far away. On a phone these decide.

`Model.tint` colours each unit; the material needs `tinted`, and the vertices' alpha says how much of it they take.

## 4. Fighting and fog
**`UnitFighter`** in the prefab says with what and how: weapon, damage, range, seconds between strikes. With `shotSpeed`
it shoots. `Armour` is what the target wears, and a table says what each does against each:
```json
{ "version": 1, "damage": { "spear": { "cloth": 1.3, "iron": 0.8 }, "ram": { "stone": 1.5, "iron": 0.3 } } }
```
What is not in the table counts as 1. The `mood` says what a unit does without orders: `AGGRESSIVE` goes for whom it
sees, `DEFENSIVE` comes back to its place, `HOLD` stays.
```java
FogSystem fogs = new FogSystem(world());
fogs.add(new FogOfWar(world(), 1, -half, -half, grid.width(), grid.depth()).setGround(ground::heightAt));
fogs.of(1).hideOthers(true).shade(context.renderer().groundShade(), 0.5f, 0.12f);
```
`Sight.radius` is how far one sees. `hideOthers` hides the other side where you see nothing, and `shade` darkens the
ground: 0.5 where you have been, 0.12 where you have not. Hills block the view, buildings do not.

## 5. Goods and buildings
Prices, sizes and times are in files ([Strategy maps](editor/strategy.md), section 3), read by `StrategyTypes`. A
mistake in them is named with file and entry.

| Class | What it does |
|---|---|
| `Stocks`, `Stock` | What each team has: `get`, `add`, `tryPay(price)`, `setLimit` |
| `Buildings` | `check` says what speaks against a place, `tryPlace` pays and begins, `place` puts a finished one |
| `BuildPlacer` | The building in the player's hand, green or red, and walls in a line |
| `ProductionSystem` | Queues of units in buildings, their places and where they go |
| `GatherSystem`, `BuildSystem` | Carry out the orders to fetch goods and to build |

```java
BuildCheck check = buildings.check(types.building("house"), cellX, cellZ, 0, 1);
if (!check.ok()) {
    hud.say(check.refusal() + " " + check.missing());       // such as TOO_EXPENSIVE wood
}
```

## 6. People who find their own work
In a colony nobody gets orders. The player says what is to be done and what comes first.
```java
WorldClock clock = new WorldClock(world(), context.time(), context.events());
clock.minutesPerSecond = 8f;                                                  // a day takes three minutes
JobBoard board = new JobBoard(world(), context.events(), 1, buildings, stocks, work);
ColonistSystem people = new ColonistSystem(world(), board, buildings, moving, clock, context.events());
board.setPriority("farm", 5);                                                 // 5 comes first, 0 is never done
board.mark(tree);                                                             // have it felled
```
- **`Colonist`** has food, rest and joy, each 0 to 1. Who is hungry eats at a store, who is tired looks for a bed
  (`Comfort` with `REST`), who is bored for an inn (`JOY`). Who starves for two days leaves.
- **`Workplace`** names a recipe of `work.json`: what goes in, what comes out, how long. It puts up its jobs by itself,
  and people fetch what it needs. `until` stops it when there is enough; `closed` shuts it, as winter does the fields.
- **`people.notices()`** says what is wrong and where: no bed, no work, stores full.
- **`GameSpeed`** makes 0 to 3 times as many steps. If the device cannot keep up for four seconds, it goes back by one
  and says so (`SpeedChanged.tooSlow`).

**If people starve or stand about,** look at the way goods take, not at the numbers of a recipe: most of the time goes
into walking. Put kitchens beside the store and the store between the fields.

![The same valley in winter](../specs/F3-152-winter.png)

## 7. A computer that plays
```java
CommanderSystem thinking = new CommanderSystem(world());
world().addSystem(thinking);
```
A `Commander` gives orders to its team as a player does, pays the same prices and knows only what its own fog shows.
What it builds and with how many it attacks is in `plan.json`; `skill`, 0 to 1, is how quickly and how well it does so.
[`Field`](../../demos/demo-strategy/core/src/main/java/dev/ember3d/demo/strategy/Field.java) has all of it together.

`commander.wants()` says in words what it is after. Whether a plan is good, only many matches tell:
```powershell
.\gradlew.bat :demos:demo-strategy:core:test --tests "*MatchPlayTest"
```

## 8. Saving without a jerk
Gathering, encoding and writing take 20 to 40 ms on a phone, long enough to be seen. `saveLater` spreads them over
three frames:
```java
context.saves().saveLater(slot, new SlotMeta(map, seconds, "Winter 2"), data, done -> {
    hud.say(done.ok() ? "Saved" : "Could not be saved");
});
```
Build `data` new for each save and leave it alone afterwards. If the game loads, is suspended or closes before the save
is written, that is done first.

What to put in: goods, buildings, trees, people with their needs, the clock. Leave out who does what; they find work
again within a second. Therefore a loaded colony goes on **much like, not exactly like,** one that was never saved.
`Save` in each demo shows it.

## 9. An example: spearmen
We give `demo-strategy` a cheap unit against riders and archers, without a line of Java. All paths are in
`demos/demo-strategy/core/assets`.

1. Copy `prefabs/swordsman.json` to `prefabs/spearman.json` and change three components in the copy:
   ```json
   "Health": { "max": 45, "destroyOnDeath": true },
   "Armour": { "kind": "cloth" },
   "UnitFighter": { "weapon": "spear", "damage": 7, "range": 1.4, "every": 1, "strikeAfter": 0.4 },
   ```
2. In `rules/units.json`, add its price:
   ```json
   "spearman": { "prefab": "prefab.spearman", "price": { "wood": 30 }, "seconds": 8 },
   ```
3. In `rules/buildings.json`, let the barracks train it: `"makes": ["swordsman", "spearman"]`.
4. In `strings/en.json` and `strings/de.json`, add its name: `"spearman": "Spearman",`.
5. In `demos/demo-strategy`, run `python make_maps.py manifest`. It puts the new prefab into the manifest.
6. Start the game and build barracks. The spearman has its own button there.

It still looks like a swordsman; a model of its own goes into `Model.asset` and `DetailLevels`. For the computer to use
it, add it to `army` in `rules/plan.json`.

`git checkout demos/demo-strategy` takes back the changed files; delete `spearman.json` by hand.

## 10. Let a script play
```powershell
.\gradlew.bat :demos:demo-sim:desktop:run "-Drun=season"
```

| Demo | Runs |
|---|---|
| `demo-strategy` | `crowd`: 210 units at war; `match`: a whole match; `build`: by touches only |
| `demo-sim` | `village`: 60 people and 60 buildings; `speed`: the same three times as fast; `season`: from the start to summer; `look`: each panel and season for five seconds |

For a phone that is attached and unlocked:
```powershell
.\gradlew.bat :demos:demo-sim:android:assembleRelease
```
```powershell
bash tools/dev-scripts/phone-sim.sh village
```
Measure the release build. The debug build is much slower and says little about what players get.

**Measured** on a mid-range phone (RMX3461, *Medium*), as pictures on the display:

| Run | Median | Over 20 ms |
|---|---|---|
| `demo-strategy`, 210 units at war | 16.7 ms | 0.78% |
| `demo-sim`, 60 people and 60 buildings, speed 1 and 3, saved meanwhile | 16.7 ms | 0% |

## 11. If something does not work
| It shows | Do this |
|---|---|
| Units cannot be selected | They lack `Selectable`, or their `Team.id` is not that of the `Selection` |
| They are selected but do not go | They lack `OrderQueue`, or `Orders` or `GroupMoveSystem` is not in the world |
| Orders end at once | The place cannot be reached: too steep, in deep water, or closed off |
| Units have no colour | Their material needs `"tinted": 2` |
| Units slide without moving their legs | The clip is not in `"bake"` in the manifest |
| Everything is black | The fog has nobody to look: units and buildings need `Sight` |
| Nobody works | The priority is 0, no store has room, or it is night |
| The same number of units is slow on the phone | It is the debug build, or `DetailLevels` is missing |

## 12. Known limits
- Units never walk over each other, on walls or in the air, and swim nowhere. There are no ships and no aircraft.
- One map is one `NavGrid`; both demos stay below 130 m.
- A `Commander` plans for one main house and never makes peace.
- Playing together over a network is not planned.
