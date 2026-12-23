# 08 — Racing

This chapter makes cars that drive, tracks, races with laps and places, drivers who race against you, and the cameras
for it. The worked example is `demo-racing`.

You need physics ([chapter 05](05-physics-and-platformers.md)) and maps ([chapter 07](07-editor.md)).

> **Status:** written for Phase 8 (G3-8) from the delivered code and `demo-racing`. The races were driven by scripts, on
> the desktop and on a phone, and once through the touch controls; how the cars feel by hand has not been judged yet.
> The developer approved the chapter on 2026-12-23.

![Harbour Ring](../specs/F3-142-harbour.png)

## 1. Play it first
```powershell
.\gradlew.bat :demos:demo-racing:desktop:run
```

| Do | Keys | Pad | Phone |
|---|---|---|---|
| Steer | A, D or arrows | Left stick | A finger at the left |
| Gas, brake and reverse | W, S or arrows | R2, L2 | Buttons; the car can also go by itself |
| Hand brake | Space | A | Drift |
| Other view, look back | C, B | Y, X | View |
| Back on the track | R | Back | Reset |
| Pause | Esc | Start | II |

The menu has two tracks, three cars, 1 to 9 laps and three kinds of drivers. *Harbour Ring* is flat, *Pine Pass* has
hills and a jump. The best lap of each track is kept.

## 2. A car
A car is a prefab: a body with four children, the wheels. From
[`car-red.json`](../../demos/demo-racing/core/assets/prefabs/car-red.json), shortened:
```json
{ "version": 1, "components": {
    "Model": { "asset": "model.car-red" },
    "RigidBody": { "type": "DYNAMIC", "halfExtents": [0.82, 0.3, 1.98], "offset": [0, 0.62, 0], "mass": 900,
      "friction": 0.15, "linearDamping": 0 },
    "Vehicle": { "power": 9.5, "topSpeed": 42 },
    "VehicleControl": {}, "Racer": {} },
  "children": [
    { "name": "front-left", "position": [0.74, 0.35, 1.25],
      "components": { "Model": { "asset": "model.wheel" }, "Wheel": { "steers": true } } },
    { "name": "back-left", "position": [0.74, 0.35, -1.25],
      "components": { "Model": { "asset": "model.wheel" }, "Wheel": { "handBrake": true } } } ] }
```

Four things matter:

- **The front is +Z,** the left side +X. The car's place is on the ground, in the middle of its wheels.
- **The body's box must not touch the ground.** Here it begins 32 cm above it. The wheels carry the car.
- **`position` stands beside `components`,** not in a `Transform`. With it in the wrong place all wheels are in the
  middle of the car, and it jumps and does not turn. The demo had this mistake first.
- **`linearDamping` 0.** The usual 0.05 keeps the car below its top speed.

The systems, in this order:
```java
world.addSystem(new PlayerDriverSystem(world, context.input()));
VehicleSystem wheels = new VehicleSystem(world, physics);
wheels.mask = 1;                       // the layers one can drive on
world.addSystem(wheels);
world.addSystem(new PhysicsSystem(world, physics));
```
Whoever drives writes a `VehicleControl`: `throttle`, `brake`, `steer` and `handBrake`. For a person, add a
`PlayerDriver`; it names the actions and the axis of your `input.json`:
```java
PlayerDriver p = world.add(car, new PlayerDriver());
p.steerAxis = "steer";
p.autoGas = true;                      // for a phone: gas by itself, unless one brakes
```

## 3. How it feels
Change one thing at a time. The first four matter most:

| You want | Change | Usual |
|---|---|---|
| More grip in bends | `Wheel.grip` on all four | 1.8 |
| A tail that comes round sooner | Less `grip` on the back wheels, or more on the front ones | the same |
| Faster off the line; a higher end | `Vehicle.power`; `topSpeed` | 10; 45 m/s |
| Calmer at speed | Less `steerFast` | 7° |
| Softer over bumps | Less `Wheel.spring`, more `travel` | 2.2, 0.2 m |
| Less leaning | Less `Vehicle.lean` | 0.35 |
| Flatter jumps | More `airLevel` | 1.5 |

The demo's three cars differ in `power`, `topSpeed` and `grip` only; see `tune` in
[`Course`](../../demos/demo-racing/core/src/main/java/dev/ember3d/demo/racing/Course.java).

**The ground** has a say: put a `Surface` on what one drives on. The demo's grass has `grip` 0.62 and `drag` 0.35, which
is enough that nobody cuts corners twice.

## 4. A track
Points in a map, made in the editor: see [Tracks](editor/tracks.md). In the game:
```java
Track track = Track.read(world, "track");      // after the map is loaded
```
Places on it are told in metres from the line, and metres to the side, right positive:
```java
track.at(120f, -2f, out);                      // 120 m on, 2 m left of the middle
float d = track.nearest(position);             // where on the way somebody is
```

## 5. A race
```java
RaceSystem race = new RaceSystem(world, track, context.events());
world.addSystem(race);                         // before the systems that drive
race.start(3, 3f);                             // three laps, after a countdown of three seconds
```
Everybody with a `Racer` takes part. Put them **behind the line**, as `Course.add` does:
```java
Vector3 at = track.at(-5f - 6f * row, row % 2 == 0 ? 2f : -2f, new Vector3());
```

`Racer` says it all while they drive: `place`, `lap`, `time`, `lastLap`, `bestLap`, `wrongWay`, `cut`. And there are
events:
```java
context.events().on(LapDone.class, e -> show(e.car(), e.time()));
context.events().on(RaceFinished.class, e -> show(e.car(), e.place()));
```

- **A lap counts** when all parts of the track were passed in order. Whoever leaves out too much sees `cut` and has to
  go back; `race.putBack(car)` puts them where they left off, standing.
- **The race is over** when all are in. The demo shows the result 2.5 seconds after the player, with those still on
  the way.

## 6. Drivers
```java
world.addSystem(new DriverSystem(world, race));    // after the race, before the wheels
Driver d = world.add(car, new Driver());
d.skill = 0.6f;
```

| Value | What it does |
|---|---|
| `skill` | 0 brakes early and uses half the grip, 1 uses nearly all |
| `side` | Which side of the road they like, −1 to 1. Give each another, or they drive in a row |
| `keepUp` | How much they wait for the player when far ahead, and hurry when behind. 0 is honest, 0.3 is usual |

They slow down for bends, take them on the inside, go round each other, and drive back when they are stuck. After six
seconds without getting on they are put back on the track.

On the demo's tracks, the best laps alone on the road with the even car:

| Skill | Harbour Ring | Pine Pass |
|---|---|---|
| 0 | 30.2 s | 32.5 s |
| 0.5 | 26.9 s | 28.7 s |
| 1 | 24.6 s | 26.3 s |

They know the car they drive: with more grip they brake later. So balance cars first, then skills.

## 7. The camera
```java
VehicleCamera camera = world.add(world.create(), new VehicleCamera());
camera.target = world.ref(car);
camera.probeMask = ~(1 << 1);                  // other cars do not push it
world.addSystem(new VehicleCameraSystem(world, context.renderer().camera(), context.time(),
        new PhysicsCameraProbe(physics)));
```
`view` is `CHASE`, `COCKPIT` or `BONNET`; set `back` while one looks behind. `cockpit` and `bonnet` are the places of
the eye in the car, in metres. For a bump, set `shake` up to 1; it fades by itself.

## 8. Sound and smoke
The engine is one loop whose pitch follows the revs. A `SoundEmitter` takes changes while it plays:
```java
engine.pitch = 0.55f + 1.1f * vehicle.revs;
engine.volume = 0.25f + 0.35f * vehicle.revs;
```
`Vehicle.sliding` is made for the sound of the tyres, `Wheel.slip` and `Wheel.contact` for smoke and marks. For bumps
set `RigidBody.hitSpeed` and listen to `BodiesHit`. All of it is in
[`CarNoise`](../../demos/demo-racing/core/src/main/java/dev/ember3d/demo/racing/CarNoise.java). Cars farther than 45 m
are silent there, because phones play only a few sounds at a time.

## 9. An example: another bend
We pull the tip of the inner bend of Harbour Ring outwards.

1. `.\gradlew.bat editor "-Pgame=demo-racing"` and open the map `harbour`.
2. Click `point-08` in the hierarchy. It is the tip, at 72, 0, 34.
3. Set its position to **84, 0, 34**. The yellow lines follow. Save with Ctrl + S.
4. In `demos/demo-racing`, run `python make_tracks.py`. It says how long the track is now and how tight:
   `harbour: 687 m, the tightest bend has a radius of 10 m`. Before it was 695 m and 15 m: the tip has become softer,
   and the bends beside it sharper.
5. Press **F5**, or let the drivers try it:
   ```powershell
   .\gradlew.bat :demos:demo-racing:core:test --tests "*DriverTest"
   ```
   All of them get round, and their best laps are half a second shorter than in the table of section 6.

`git checkout demos/demo-racing` brings the old bend back.

## 10. Let a script drive
```powershell
.\gradlew.bat :demos:demo-racing:desktop:run "-Drun=harbour"
```
A driver takes your car: `harbour` and `pass` go to the result, `crowd` is the first half minute. For a phone that is
attached and unlocked:
```powershell
.\gradlew.bat :demos:demo-racing:android:assembleDebug
```
```powershell
bash tools/dev-scripts/phone-racing.sh crowd
```

## 11. If something does not work

| What you see | Why |
|---|---|
| The car jumps and does not turn | All wheels are in one place: `position` in the prefab (section 2) |
| It lies on its belly | The body's box touches the ground, or `Wheel.radius` is not that of the model |
| It never reaches `topSpeed` | `RigidBody.linearDamping` is not 0 |
| It drives over barriers or other cars | `VehicleSystem.mask` has their layer |
| Nobody moves | The race was not started: cars are held until it runs |
| Laps do not count | They started before the line, or left out a part (`cut`) |
| It turns the wrong way | The axis: −1 is left |

## 12. Known limits
- **Cars take no damage** and lose no parts.
- **There are no real gears.** The car changes them by itself, for the sound only.
- **Drivers follow one track.** Ways that part and meet again are not known to them.
- **One race at a time** in a world, for one player.
