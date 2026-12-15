# 04 — Making a game

This chapter goes from an empty folder to a game with a title, a boss, saves and a release build. It has two parts:
sections 3 to 5 build a tiny game step by step, and sections 6 to 16 show how Ember Shooter, the Phase 4 vertical
slice, does each part of a full one.

> Status: written 2026-12-15 for the developer's review at the Phase 4 gate (G3-4). Written from the delivered code,
> `games/ember-shooter` and its tests. The small game of sections 3 to 5 was generated, built for desktop and Android,
> run on desktop and then removed again.

Conventions from the earlier chapters still hold: Y is up, units are metres, seconds and degrees, an entity's forward
is its `Transform`'s +Z, and gameplay is planar on the XZ ground plane. This chapter does not repeat collision, combat
and AI (chapter 02) or generated worlds (chapter 03).

## 1. What you get in Phase 4
- **Three more kits** in `kits/kit-gameplay`:
  - `kit.stats`: attributes with modifiers, for upgrades and buffs;
  - `kit.inventory`: items, pickups, loot tables and containers;
  - `kit.interaction`: things the player can use, with a prompt.
- **Menus** (`ember.ui`): `MenuList` works with mouse, touch, keys and gamepad; `RebindMenu` changes keys and
  `TouchLayoutEditor` moves the touch controls.
- **Phone budgets:** a render scale (`Renderer.setRenderScale`), and Android sound on a worker thread (ADR3-012).
- **App icons** generated from one image (chapter 00, section 6).
- **Ember Shooter** (`games/ember-shooter`): the first game's vertical slice, from the title to a boss.

## 2. Running Ember Shooter
```powershell
.\gradlew.bat :games:ember-shooter:desktop:run
```
On Android, `run-emulator.bat ember-shooter` and `run-phone.bat ember-shooter` install and start the debug build.

The title has three save slots. In a run, WASD or the left stick moves, the mouse, the arrow keys or the right stick
aims, the left button or right trigger fires, Space dodges, **E** (X on a gamepad) uses things, **M** opens the map and
Esc pauses. Enemies drop scrap. The workbench in the safe room sells upgrades, the treasure room has a weapon and a
free upgrade, and the key opens the boss room. Defeating the Warden opens the way out of the sector.

![The pause menu on the phone](../specs/F3-051-phone-pause.png)

Dev options work with the desktop dev launcher. Android debug and profile builds take extras of the same names.

| Option | Effect |
|---|---|
| `--slot <1-3>` | The slot the other options use (default 1) |
| `--seed <n>` | A fixed seed for New world |
| `--fresh` | Start a new world in the slot at once; **it overwrites the slot** |
| `--continue` | Take the slot's Continue at once |
| `--map` | Open the full map at the start |
| `--boss <1-3>` | With `--fresh`: start in the boss room, one hit before that phase; the player takes no damage |
| `--walk <rooms>` | A scripted walk for measuring, in a new world; with `--boss`, a scripted fight |

```powershell
.\gradlew.bat :games:ember-shooter:desktop:run --args="--slot 3 --seed 7 --fresh"
```

Add options like these to your own game early. They are what makes a boss or a late room quick to look at again.

## 3. A small game: create it
The game: walk over scrap to collect it, and spend three scrap at a bench for faster boots. It is saved.

```powershell
.\gradlew.bat newGame "-PgameName=scrapyard" "-PgamePackage=com.example.scrapyard"
```
Chapter 00, section 6, lists the options and the files this writes. Then:

**1. Use the kit.** In `games/scrapyard/core/build.gradle`:
```groovy
dependencies {
    api project(':ember-core')
    testImplementation testFixtures(project(':ember-core'))
    api project(':kits:kit-gameplay')
}
```

**2. Register the kits' components** in `ScrapyardComponents`, so prefabs can use them and the Android release build
keeps them:
```java
@Override
public void register(ComponentRegistry registry) {
    CharacterKit.register(registry);
    CommonKit.register(registry);
    InteractionKit.register(registry);
    InventoryKit.register(registry);
    StatsKit.register(registry);
}
```

**3. Copy some models** from Ember Shooter (their sources are in its `ART-CREDITS.txt`; list them in yours too):
```powershell
$from = "games/ember-shooter/core/assets/models"; $to = "games/scrapyard/core/assets/models"
New-Item -ItemType Directory -Force $to
Copy-Item "$from/Floor_Prototype.*", "$from/Bullet.*", "$from/Workbench_Decorated.*", "$from/prototypebits_texture.png", "$from/dummy.glb" $to
```

## 4. A small game: the data
Four new files and the input, all in `games/scrapyard/core/assets`.

`prefabs/player.json`: a character (chapter 02) that also has stats, an inventory, and takes and uses things.
```json
{ "version": 1, "components": {
  "Transform": { "scale": [0.75, 0.75, 0.75] },
  "Model": { "asset": "model.dummy" },
  "Collider": { "radius": 0.53 },
  "Mover": {},
  "Intent": {},
  "TwinStickControl": {},
  "CharacterMotor": { "speed": 6 },
  "Stats": {},
  "Inventory": {},
  "Collector": {},
  "Interactor": {} } }
```
`prefabs/scrap.json`:
```json
{ "version": 1, "components": {
  "Transform": { "scale": [6, 6, 6] },
  "Model": { "asset": "model.bullet" },
  "Pickup": { "item": "scrap" } } }
```
`prefabs/bench.json`:
```json
{ "version": 1, "components": {
  "Transform": { "scale": [0.6, 0.6, 0.6] },
  "Model": { "asset": "model.workbench_decorated" },
  "Collider": { "shape": "BOX", "halfX": 1.5, "halfZ": 0.75, "maxY": 2.6 },
  "Interactable": { "prompt": "Faster boots: 3 scrap", "range": 2.4, "promptHeight": 2.2 } } }
```
`items.json`, the item catalog:
```json
{ "items": [ { "id": "scrap", "name": "Scrap", "prefab": "scrap" } ] }
```
`input.json`:
```json
{ "version": 1,
  "contexts": {
    "gameplay": {
      "actions": {
        "fire": ["MOUSE_LEFT", "PAD_R2"],
        "dodge": ["SPACE", "PAD_A"],
        "interact": ["E", "PAD_X"],
        "quit": ["ESCAPE", "BACK", "PAD_BACK"] },
      "axes": {
        "move": { "left": ["A", "PAD_LSTICK_LEFT"], "right": ["D", "PAD_LSTICK_RIGHT"],
                  "up": ["W", "PAD_LSTICK_UP"], "down": ["S", "PAD_LSTICK_DOWN"] },
        "aim": { "left": ["LEFT", "PAD_RSTICK_LEFT"], "right": ["RIGHT", "PAD_RSTICK_RIGHT"],
                 "up": ["UP", "PAD_RSTICK_UP"], "down": ["DOWN", "PAD_RSTICK_DOWN"] } } } },
  "touchControls": {
    "joystick": { "axis": "move", "mode": "floating" },
    "buttons": [ { "action": "interact", "label": "Use", "x": 72, "y": 210, "radius": 32 } ] } }
```

Then let the asset tool add the new files to `manifest.json`:
```powershell
.\gradlew.bat assetManifest "-Pgame=scrapyard"
```
It prints each ID it made: `model.dummy`, `model.workbench_decorated` (from the file's name), `player` and `bench` (a
prefab's ID is its path under `prefabs/`), and `items`. **Use those IDs in prefabs and code.** You may rename an ID in
the manifest; the tool keeps existing entries. Ember Shooter's prefabs are called `prefab.player` and so on, because its
manifest was written by hand.

## 5. A small game: the scene
`MainScene.java`, without its package and import lines:
```java
final class MainScene extends Scene {

    static final int PRICE = 3;

    private ItemCatalog items;
    private int player;
    private InteractionPrompt prompt;
    private Label hud;
    private Subscription used;

    @Override
    protected void enter(EngineContext context) {
        items = ItemCatalog.parse(context.assets().get("items", JsonValue.class), "items");
        Collision collision = new Collision(world(), context.events());
        world().addSystem(new StatsSystem(world(), context.events()).bind("move.speed", SPEED));
        world().addSystem(new TwinStickControlSystem(world(), context.input()));
        world().addSystem(new InteractionSystem(world(), context.events(), context.input()).touchButton(true));
        world().addSystem(new CharacterSystem(world(), context.events(), collision));
        world().addSystem(new CollisionSystem(world(), collision));
        world().addSystem(new PickupSystem(world(), context.events(), items));

        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                int floor = world().create();
                world().add(floor, new Transform()).position.set(x * 4f, 0f, z * 4f);
                world().add(floor, new Model("model.floor_prototype"));
            }
        }
        int sun = world().create();
        Transform t = world().add(sun, new Transform());
        t.position.set(10f, 20f, 7f);
        t.lookAt(0f, 0f, 0f);
        world().add(sun, new DirectionalLight()).intensity = 3f;

        player = context.prefabs().spawn(world(), "player", 0f, 0f, 0f);
        context.prefabs().spawn(world(), "bench", 0f, 0f, -6f);
        for (int i = 0; i < 8; i++) {
            context.prefabs().spawn(world(), "scrap", -7f + 2f * i, 0.5f, 5f);
        }
        int camera = world().create();
        TopDownCamera rig = world().add(camera, new TopDownCamera());
        rig.target = world().ref(player);
        rig.distance = 18f;
        world().addSystem(new TopDownCameraSystem(world(), context.renderer().camera(), context.time()));

        prompt = new InteractionPrompt(ui().skin(), context.input(), null);
        ui().stage().addActor(prompt);
        hud = new Label("", ui().skin());
        ui().root().top().add(hud).padTop(ui().dp(10f));

        used = context.events().on(Interacted.class, e -> buy());
        load(context);
        context.saves().setSuspendSave(this::save);
    }

    /** One more stack of the modifier for three scrap. */
    private void buy() {
        Inventory bag = world().get(player, Inventory.class);
        if (bag.has("scrap", PRICE)) {
            bag.remove("scrap", PRICE);
            world().get(player, Stats.class).add(Modifier.multiply("move.speed", 0.2f, "boots"));
            save();
        }
    }

    private void save() {
        SaveData data = new SaveData();
        world().get(player, Stats.class).save(data.child("stats"));
        world().get(player, Inventory.class).save(data.child("inventory"));
        context().saves().save(0, new SlotMeta("run", 0f, "Boots"), data);
    }

    private void load(EngineContext context) {
        LoadResult saved = context.saves().load(0);
        if (saved.ok() && saved.data() != null) {
            world().get(player, Stats.class).load(saved.data().child("stats"));
            world().get(player, Inventory.class).load(saved.data().child("inventory"), items);
        }
    }

    @Override
    protected void update(float delta) {
        prompt.update(world(), context().renderer().camera(), player);
        hud.setText("Scrap " + world().get(player, Inventory.class).count("scrap")
                + "  |  Boots " + world().get(player, Stats.class).count("boots"));
        if (context().input().justPressed("quit")) {
            Gdx.app.exit();
        }
    }

    @Override
    protected void exit() {
        save();
        context().saves().setSuspendSave(null);
        used.cancel();   // the event bus outlives the scene
    }

    static final StatBinding SPEED = new StatBinding() {
        @Override
        public float read(World world, int entity) {
            CharacterMotor m = world.get(entity, CharacterMotor.class);
            return m == null ? Float.NaN : m.speed;
        }

        @Override
        public void write(World world, int entity, float value) {
            world.get(entity, CharacterMotor.class).speed = value;
        }
    };
}
```
Run it with `.\gradlew.bat :games:scrapyard:desktop:run`.

![The bench, with its prompt](../specs/G3-4-worked-example.png)

What to take from it:
- **A scene is put together from systems.** A component does nothing without its system: `Pickup` needs `PickupSystem`,
  `Stats` needs `StatsSystem`, and so on.
- **The rule of the game is `buy()`**, a few lines. The kits supply walking, picking up, the prompt and the sums.
- **Cancel event subscriptions in `exit()`.** The event bus belongs to the game, not the scene, so a forgotten
  handler keeps running in the next scene.
- **The boots are saved as a modifier,** not as a speed. Change the prefab's speed later and old saves still make sense.
- **Scrap lies on the ground again after a restart,** because only the player is saved. Section 11 covers the world.

And a test, `BootsTest.java` (with AssertJ, beside the generated `ArchitectureTest`):
```java
class BootsTest {

    @Test
    void bootsMakeThePlayerFaster() {
        World world = new World(false);
        TimeState time = new TimeState(1f / 60f);
        world.addSystem(new StatsSystem(world, new DefaultEventBus(true)).bind("move.speed", MainScene.SPEED));
        int player = world.create();
        world.add(player, new CharacterMotor()).speed = 6f;
        Stats stats = world.add(player, new Stats());
        stats.add(Modifier.multiply("move.speed", 0.2f, "boots"));
        for (Phase phase : Phase.values()) {
            world.runPhase(phase, time);
        }
        assertThat(world.get(player, CharacterMotor.class).speed).isCloseTo(7.2f, within(1e-4f));
    }
}
```
```powershell
.\gradlew.bat :games:scrapyard:core:check
```

## 6. How Ember Shooter is laid out
Everything is in `games/ember-shooter/core`, in one package:

| Class | Its job |
|---|---|
| `ShooterGame` | the `EngineConfig` and the dev options |
| `ShooterComponents` | the kits' components |
| `TitleScene`, `SettingsMenu`, `GameSettings` | the slots, the settings pages, the game's own settings |
| `RunScene` | puts a run together, the HUD, the pause menu, deaths |
| `RunSave`, `RunRules`, `RunTotals` | the save slot, the run's rules, the numbers on the victory screen |
| `ShooterStats`, `ShooterUpgrades`, `ShooterWeapons` | attributes, and upgrades and weapons from JSON |
| `ShooterLoot`, `Stations` | items and drops; the workbench, rack, cache and lockers |
| `EnemyStates`, `EnemyMix`, `Warden` | what enemies do, which ones a room has, the boss |
| `RunMusic`, `WorldWalk`, `TimedRoomBuilder` | the music, and the scripted walk with its measurements |

Three habits keep it manageable:
- **Classes talk through events.** `Warden` publishes `BossDefeated`; `RunRules` opens the exits; `RunScene` shakes the
  camera. None of them calls the others for it.
- **Numbers to tune are in `assets/world/*.json`** and the prefabs. Each file has a small parser that refuses mistakes
  with the file's name in the message.
- **Rules live outside the scene,** in classes that need only the world and the event bus, so tests can run them without
  a window (section 14).

**Order matters in a few places.** Handlers of one event run in the order they subscribed: `EnemyMix` and `Warden`
change a loaded room's spawners, so they are created before `Rooms`, which collects the fight; `RunRules` locks doors
that `Rooms` sets up, so it comes after.

## 7. Stats and upgrades
An attribute is a name the game chooses, such as `weapon.rate`. Its value is

> (base + all `ADD`) × (1 + all `MULTIPLY`), or the latest `OVERRIDE`

so two +20% upgrades give +40%, not +44%. A **binding** connects an attribute to a component's field: the base is read
from the field, and the computed value is written back.

```java
world.addSystem(ShooterStats.bind(new StatsSystem(world, events)));   // once
stats.add(Modifier.multiply("weapon.rate", 0.2f, "upgrade.quick-hands"));
stats.add(Modifier.add("weapon.damage", 1f, "buff").timed(5f));        // for 5 seconds
int stacks = stats.count("upgrade.quick-hands");
stats.remove("buff");                                                  // everything with that source
```

- The new value arrives when `StatsSystem` next runs, not at the `add`.
- **Do not write a bound field yourself** and leave it at that. When something gives the field a new base, such as
  another weapon, set the field and call `stats.rebase(attribute)`. `ShooterWeapons.equip` does it, so upgrades carry
  over to the new weapon.
- `ShooterStats` binds `health.max` so that a new heart arrives full. That is a game's choice, so it is in the game's
  binding.

An upgrade in Ember Shooter is only data (`world/upgrades.json`):
```json
{ "id": "long-barrel", "name": "Long Barrel", "text": "shot speed +25%, range +20%", "limit": 2,
  "modifiers": [ { "stat": "weapon.speed", "multiply": 0.25 }, { "stat": "weapon.range", "multiply": 0.2 } ] }
```
How often it was taken is counted from the player's modifiers, so there is no second list to keep in step.

## 8. Items and loot
- **Catalog** (`items.json`): each item's `id`, `name`, the `prefab` of a dropped one, and optionally `limit` (the most
  one can carry, 0 for no limit), `perPickup` and `tags`.
- **Pickups:** an entity with `Pickup` flies to a nearby `Collector` and goes into its `Inventory`. `ItemTaken` is
  published.
- **Loot tables:** `LootDrop` names the table to roll when its entity dies. An entry may be an item, another table, or
  nothing:

```json
"crate": { "entries": [ { "weight": 5, "item": "scrap", "min": 1, "max": 2 },
                        { "weight": 1, "item": "heart" },
                        { "weight": 3 } ] }
```
```java
ItemCatalog items = ItemCatalog.parse(assets.get("world.items", JsonValue.class), "world.items");
LootTables tables = LootTables.parse(assets.get("world.loot", JsonValue.class), "world.loot", items);
world.addSystem(new PickupSystem(world, events, items));
LootSystem drops = new LootSystem(world, events, prefabs, items, tables, seed);   // dispose it with the scene
```

- **Something used at once,** such as a heart, is an ordinary item: on `ItemTaken`, `ShooterLoot` sees the tag `heal`,
  heals and removes it from the inventory.
- **Seed the props.** A crate that rolls again each time its room loads can be farmed. `ShooterLoot.propSeed` gives
  every prop a seed from its sector, room and node.

## 9. Things to use
Put `Interactor` on the player and `Interactable` on the thing. `InteractionSystem` picks the target in reach, and
`InteractionPrompt` shows the key and the text over it. `Interacted(actor, target)` says it was used; what happens
then is the game's.

| `Interactable` field | Meaning |
|---|---|
| `prompt`, `promptHeight` | the text, and how high above the entity it floats |
| `range`, `cone` | how near the player must be; the facing it needs, 0 for any |
| `priority` | which wins when two are in reach |
| `holdSeconds` | above 0, the key must be held |
| `enabled` | false for something used up |

`touchButton(true)` on the system shows the action's touch button only while there is something to use. The action must
have a button in `input.json` (`"Use"` in section 4).

![The workbench on the phone](../specs/F3-048-phone-workbench.png)

`Stations` places the workbench, rack, cache and lockers when a room loads, by the room's role. What was used is kept
in a world flag per sector (`shooter.cache.0.0`), so it is still used up after the room was unloaded or the game
restarted.

## 10. Enemies and a boss
**Variants are prefabs.** The Brute is the Chaser with another size, health, speed and brain state; chapter 02 covers
the parts. `EnemyMix` decides who comes, from `world/enemies.json`: a row of weights for each depth from the safe
room.
```json
{ "from": 3, "enemies": { "prefab.chaser": 3, "prefab.shooter": 2, "prefab.spreader": 1,
                          "prefab.brute": 2, "prefab.gunner": 2, "prefab.spinner": 1 } }
```
It sets the prefab of the room's spawners on `RoomLoaded`, rolled from the room's seed. The room modules do not change.

![Enemy variants](../specs/F3-053-desktop-variants.png)

**The boss** is one class, `Warden`, and worth reading as a whole. Its parts:
- **It takes over the room's fight:** on `RoomLoaded` the first spawner of the boss room becomes the Warden's and the
  others are switched off. Doors, clearing the room and a reset after a death then come from `Rooms` as for any fight.
- **Two brain states:** `warden` moves and fires the current phase's pattern; `warden shield` is the second between
  phases, in which `Health.damageMultiplier` is 0.
- **Phases come from health,** in the `Damaged` handler: 1 above two thirds, 2 above one third, then 3.
- **It announces, others react:** `WardenPhase` and `BossDefeated` drive the sounds, the shake and the exits.

![The Warden's spiral](../specs/F3-049-phone-spiral.png)

**Watch out: `Spawned` handlers cannot use the new entity's components.** While a system runs, the world queues changes,
so `world.get` still returns null for an entity spawned in that step. Remember the entity in the handler and finish in
the next `update`, as `Warden.update()` does.

## 11. The run: rules and saves
`RunRules` holds what makes it a run: the exits are locked until the Warden falls, a death costs half the unspent scrap,
and the totals are counted. All of it reacts to events.

`RunSave` writes one slot. Each part saves itself into a child of the slot's data:
```java
state.capture();                                  // the world's changes (chapter 03, section 8)
SaveData data = new SaveData();
flags.save(data);
stats.save(data.child("run.stats"));
inventory.save(data.child("run.inventory"));
data.set("run.weapon", weapons.held());
SaveResult result = saves.save(index, new SlotMeta("run", playSeconds, "Seed 7, 9 rooms"), data);
```
- **When to save:** after a fight, a purchase or a new weapon, on pause, every 60 seconds, on leaving the scene, and
  from `saves().setSuspendSave(...)`, which Android needs because it may end a suspended app. `RunScene` collects the
  reasons in a flag and saves at most once a frame.
- **When to load:** the player first, then `Stats.load` and `Inventory.load`, then the weapon.
- **Read defensively.** `load` never throws for a bad file; it reports a state. `TitleScene` shows a damaged slot as
  such and offers only Delete. An unknown weapon ID from an old save gives the pistol.
- **When the save's format changes,** raise `EngineConfig.saveVersion` and register a step with `saves.addMigration`.

`EngineConfig` needs `saveFolder` (without it saves stay in memory) and `saveSlots`.

## 12. Menus and settings
```java
MenuList menu = new MenuList(ui());
menu.add("Resume", this::close);
menu.add("Settings", this::openSettings);
menu.addValue("Music", () -> volume, v -> setVolume(v), 0, 100, 10);   // left and right change it
menu.onBack(this::close);
menu.focus(0);
```

**A menu needs its own input context.** Otherwise Space picks an entry and also makes the player dodge. Give
`input.json` a `ui` context with `ui_nav`, `ui_confirm` and `ui_back` (the generated one has it; section 4's small game
has no menus and leaves it out), and:
```java
context.input().pushContext("ui");   // the menu opens
context.input().popContext();        // it closes; also when the scene is left with it open
```
Pause the game under the menu with `context.time().setPaused(true)`, and **set it back to false when a scene starts**,
since "Quit to title" leaves a paused run.

**Settings** are in `saves().settings()`, shared by all slots. The engine keeps volumes, key bindings and the touch
layout there. `GameSettings` adds the game's own, under `game.`: resolution, shadows and aim help. It checks each value
it reads, applies it, and `context.saveSettings()` writes them when the menu closes.

![Moving the touch controls](../specs/F3-051-phone-touch.png)

## 13. Music and sound
```java
context.audio().playMusic("music.fight", 0.6f);   // crossfades from what plays now
context.audio().playVaried("sfx.pickup", 0.1f);   // pitch a little different each time
context.audio().playAt("sfx.hurt", x, y, z);
```
- `RunMusic` chooses a track from the state (exploring, a fight, the Warden) each frame and calls `playMusic` only when
  it changes. It fades into a fight quickly and out slowly.
- **Limit repeated sounds** with `"maxInstances"` in the manifest. A boss's ring of bolts can land all at once.
- On Android, sounds and music run on a worker thread. The same sound asked for again within 25 ms is not played twice.
- Ember Shooter's music and its newer effects are generated by `assets-src/audio/shooter_sounds.py` (it needs ffmpeg),
  so there is no licence to track.

## 14. Testing without a window
`HeadlessRun`, in the game's tests, puts a run together as `RunScene` does, but without drawing. A test can then play:
```java
HeadlessRun run = new HeadlessRun(3, null);          // seed 3, a new world
run.stats().add(Modifier.multiply(ShooterStats.WEAPON_RATE, 0.2f, "quick-hands"));
run.frame();
assertThat(run.world.get(run.player, Weapon.class).rate).isCloseTo(7.2f, within(1e-4f));
```
What paid off:
- **A run from start to end** (`SliceTest`): three seeds, every room, enemies that see and shoot, the Warden, the exits,
  the save.
- **The generated world pinned** (`ShooterGoldenTest`), so a change that would alter players' worlds is noticed.
- **A strict event bus:** `new DefaultEventBus(true)` makes a failing handler fail the test. The normal bus only logs
  it, and that hid a crash until the game ran on the phone.

Tests like these use a few classes from the engine's `internal` packages (`TimeState`, `DefaultEventBus`, `GameLoop`).
They may change between versions; keep them in one helper class.

## 15. Phone budgets
At 60 FPS a frame has 16.7 ms. **Measure on a phone, in a release-like build;** a debug build showed sector
generation at 3 to 9 ms, the profile build at most 1.8 ms. Ember Shooter adds a `profile` build type for this: the
release build, signed with the debug key, with the overlay and the dev options (`android/build.gradle`,
`src/profile/AndroidManifest.xml`, `AndroidLauncher`). `newGame` does not write it; copy those three.

```powershell
.\gradlew.bat :games:ember-shooter:android:assembleProfile
adb install -r games/ember-shooter/android/build/outputs/apk/profile/android-profile.apk
adb shell am start -n dev.ember3d.games.shooter/dev.ember3d.games.shooter.android.AndroidLauncher --ei slot 3 --el seed 7 --ez fresh true --ei walk 14
```
**These options overwrite slot 3.** The overlay shows the average and the worst frame of the last 5 seconds.

Measured on the developer's phone (Android 13, 2408 × 1080, 75% resolution, seed 7):

| | Average | Worst frame in 5 s |
|---|---|---|
| Scripted walk, 14 rooms | 16.64–16.69 ms | mostly under 33 ms; 34.0, 35.9 and 36.9 ms in three windows |
| The Warden, scripted fight | 16.65–16.74 ms | 24–28 ms |

What made the difference:
- **Resolution.** With a still player in the boss fight, 100% took 22.6 ms a frame and 75% took 16.7 ms. The world is
  drawn smaller and the interface stays sharp. Android starts at 75%.
- **Sound.** One `SoundPool.play` blocked the frame for about 10 ms, hence the worker thread.
- **Warming up.** `RunScene.warmEnemies` spawns one of everything out of sight at the start, so shaders compile before
  the first fight.
- **The camera's distance.** Pulling back to 23 m in the boss fight no longer held 60 FPS; 20 m does.

**Measure what players will do.** The first boss numbers came from a player standing still, which was not a fight.
`--boss` with `--walk` now runs the player in circles so that each phase is really measured.

## 16. Releasing
```powershell
.\gradlew.bat :games:ember-shooter:android:assembleRelease
```
- **Start the release APK on a device** before you give it to anyone. R8 removes code it thinks is unused, and that
  only shows when the app runs. The build keeps registered components and what glTF loading needs.
- **Signing:** chapter 00, section 9. Without your own key the APK is signed with the debug key, which a store refuses.
- **Icon:** `games/<name>/icon.png`, square, 512 px or larger.
- **Credits:** list every asset with author and licence in `assets/ART-CREDITS.txt`.
- **Desktop:** release builds never contain the dev tools; `verifyReleaseClasspath` checks it in every `check`.

## 17. A checklist
1. `newGame`, add the kit, register the components.
2. One room, the player, one enemy. Is moving and shooting fun? Tune that first.
3. Dev options: a seed, a slot, a way to jump to the part you are working on.
4. The loop: what you earn, what you spend it on, what a death costs.
5. Saving, as soon as there is something to lose.
6. A headless test of a whole run.
7. The phone, early. Then menus, settings, music.
8. The release build, on a device.

## 18. Known limits
- **Nobody has yet played a whole run by hand.** Difficulty, length (the aim is 15 to 25 minutes), the feel on touch,
  the sound mix and a gamepad are not judged. The measurements come from scripts.
- **Enemies notice the player by sight only.** `EnemyStates.alert` is meant to alert them when they spawn, but is called
  from a `Spawned` handler and has no effect (section 10). Whether to fix it is open, since it makes every fight harder.
- **Enemies do not path around obstacles** in a streamed world (chapter 03, section 10).
- **The Warden's cover is a list in code** (`Warden.COVER`); a change to the boss room's props needs the same change
  there.
- **Single slow frames** remain in the phone walk (section 15), and the longest measurement was about two minutes, so a
  hot phone is untested.
- **Only the `blank` template** exists for `newGame`.
