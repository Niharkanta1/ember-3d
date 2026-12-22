# Effects: particles, trails and beams
Fire, smoke, sparks, magic, sword swings and lightning, made by looking at them.

![A campfire: emitters on the left, what they do on the right, the time line below](img/effects-campfire.png)

## Make one
1. Press **New effect** in *Open*.
2. Choose what it **begins as**: an empty effect, an empty trail or beam, one of the ready ones, or a copy of the one
   that is open. Ready are fire, smoke, sparks, explosion, muzzle flash, magic, dust, waterfall, sword swing, bullet
   trail and lightning.
3. Give it a name and press **Create.** It opens in a tab of its own.

A ready effect is copied into your game, with its pictures (`textures/fx-*.png`). Change it as you like.

## Emitters
An effect has one or more *emitters*: each makes one kind of particle. A campfire has flames, embers and smoke.

- **Add**, **Copy**, **Remove**, **Up** and **Down** stand over the list. Click a name to work on that emitter.
- The **tick** hides an emitter here, the **circle** shows it alone. The file does not change by that.

## What an emitter does
The panel on the right has everything in groups. Grey values are not in the file: the game uses its own. Point at a name
to read what it does; right click it to take the value away again.

| Group | For |
|---|---|
| Emission | how many particles, when, for how long; *bursts* make many at once |
| Shape | where they begin and which way they go |
| Particle | how long they live, how fast, how large, which colour |
| Look | how they are drawn: facing you, stretched, flat, upright, as models; texture and blending |
| Sheet | several pictures in one texture |
| Forces, Turbulence, Swirl, Pull | what moves them on their way |
| Collision | bouncing off the ground, sticking, ending there |
| On birth, on hit, on death | start another emitter, play a sound, leave a mark |
| Light | one light for the whole emitter |
| Trail | each particle draws a line behind it |

The groups from *Sheet* on are switched on with their tick. Two numbers side by side are the least and the most; each
particle gets something between.

**Curves.** The tick **~** beside a value adds a curve over the particle's life, from left to right.
- Drag a point. **Double-click** makes a new one. All moving of one drag is one step to undo.
- **Right click** for ready shapes, copy and paste, and to remove the point.

**Colours.** *Over its life* gives a gradient. Click a mark below the bar to change its colour, drag it, double-click
for another one. The last of the four numbers is how solid it is: end with 0 to fade out.

**Smoke** should have *blend* `alpha`, *sort* on and some *lit*. **Fire** and magic use `additive`, which adds light.

## In the view
The effect plays all the time, and changes are seen at once. The shape of the chosen emitter is drawn in blue. Drag the
orange dots for its size, its place and where a pull goes to.

On the left you choose what is round it:
- **source:** it stands, circles, flies past or swings. Trails need something that moves.
- **place:** dark, light, or the map that was open before.
- **wall** and **figure:** the figure is 1.8 m tall, so that you see how large things are. The wall is there for effects
  that name a wall of your game under *Collision, with*.

## The time line
![An explosion, stopped after 0.35 seconds](img/effects-blast.png)

- **Pause**, **Step** (a sixtieth of a second), **Again** and the **speed**, down to a tenth.
- Click or drag on the numbers above the bars: the effect is shown as it is at that time.
- Drag a bar for its delay, its end for its length, and the small marks for its bursts.
- The same **seed** always throws the same particles. While it plays again and again, each round has another one.

## What it costs
Below the emitters stand the particles, trails, the time on this computer, and about how long a phone would need. The
small picture shows how often each place is drawn over: blue a few times, red 16 times and more. Large, soft particles
over each other cost most. A line in red is over what a phone should have to do.

The time for a phone is worked out from measurements on one (RMX3461, Android 13). It is an estimate; try effects that
matter on a real phone.

## Trails and beams
They open in the same tab. **shown as** puts the file on a thing that moves, on a blade that swings, or between two
points as a beam. A beam with *jagged* over 0 is lightning, and *branches* gives it smaller ones.

## Into a map
Put an effect into a map as you put a prefab there: from **Place**, from **Add**, or by dragging it out of the asset
browser. The object gets an `EffectSource`, whose values are in the Object panel. **Scene > Effects** turns effects in
the scene view on and off.

The scene of your game needs one line for it, and a second one for trails on entities:
```java
world().addSystem(new EffectSourceSystem(world(), context.particles()));
world().addSystem(new TrailSystem(world(), context.particles()));
```
To play an effect once from code: `context.particles().play("effect.explosion", x, y, z)`. More about that is in
[chapter 02](../02-collision-combat-and-ai.md).

**Save** (Ctrl + S) and a game that runs takes the effect over at once.

## When something is wrong
- **Red text at the top of the right panel:** the game could not read the effect as it is now. The last good one goes on
  playing. For example, *draw* `model` needs a *model*.
- **Nothing is seen:** is the emitter hidden, or another one shown alone? Does it have a *rate* or *bursts*?
- **It has no emitters:** it is a file of the first version, with one kind of particle. **Give it emitters** makes it
  one that can do everything. It is then no longer for a `ParticleEmitter`, but for `play` and an `EffectSource`.
