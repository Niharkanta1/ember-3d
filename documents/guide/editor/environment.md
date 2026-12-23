# Environment, lights and post effects

The mood of a map is a file: `environments/....env.json`, with the ID `env....`. It holds sky, sun, fog, shadows, wind
and post effects such as bloom. A map names one, and areas in the map can have others.

![The yard's environment, with the map in its light](img/environment-panel.png)

## Change one
1. Open the map. In the **Map** panel, press **Edit** beside *Environment*. Or click the file under **Environments** in
   the **Open** panel, or double click it in the asset browser.
2. It opens in a tab. The map you came from stands in its light, with its unsaved changes. **shown in** chooses another
   map, or simple shapes.
3. Change values in the **Environment** panel. The scene shows them at once.
4. **Ctrl + S** saves. The played game has the same.

Until its tab is closed, every map with this environment shows the unsaved changes too. Closing without saving takes
them back. Undo works as everywhere.

**The boxes in front of the parts** put a part into the file or take it out. What a file leaves out is as the game sets
it. Grey values are not in the file either: they are the standard ones. Right click a value to take it out again.

| Part | What it does |
|---|---|
| **Sky** | Three colours, or a **picture** that goes all round; size and glow of the sun |
| **Sun** | Where it stands, its colour and strength. It makes the shadows |
| **Light without a sun** | What lights the shadows: one colour from above, one from below |
| **Fog** | Where it begins and ends. **the sky's colour** hides the edge of the world. **fog on the ground** lies in hollows |
| **Shadows** | How soft and dark, and up to where. A shorter distance makes them sharper |
| **Exposure** | How bright the picture is taken, and the **tone map**; see below |
| **Colours** | Brightness, contrast, colour and a tint. It is done last |
| **Post effects** | See below |
| **In the air** | Leaves, rain, snow or dust round the camera |
| **Wind** | What bends grass and carries what is in the air |
| **Day and night** | See below; there once the project has two other environments |

## Turn the sun with the mouse
1. Choose **Scene > Turn the sun**, or tick **turn it by dragging in the view** under *Sun*.
2. Drag in the scene: sideways turns it, up and down raises and lowers it. A yellow line points to it.
3. Choose it again when you are done. One drag is one step to undo.

## Exposure and tone map
Light can be brighter than white: a lamp, the sun, a sunlit wall seen from a cave. In a **semirealistic** game the
picture is drawn with all of that light, and these values decide what the screen shows of it.

| Value | What it does |
|---|---|
| **stops** | How bright the picture is taken: +1 is twice as bright, -1 half |
| **by itself** | Follows how bright the picture is, as an eye gets used to light and dark. The stops are added |
| **least**, **most** | How far it may go. A small **most** keeps a night dark |
| **to light**, **to dark** | How fast, in stops a second |
| **colour table** | A picture that turns each colour into another, for a mood |
| **tone map** | *neutral* keeps colours; *filmic* has more contrast and white lamps; *none* cuts off at white. *the game's* leaves it to the code |

![Exposure and tone map in the panel](img/environment-exposure.png)

**Make a table of colours**
1. Take [table-neutral.png](img/table-neutral.png), which changes nothing (1024 x 32 pixels).
2. Lay it over a screenshot of your game in a paint program, change the colours of both, and save the table alone.
3. Import it as a texture and choose it here.

**In a low poly game** only the stops work: they make the lights brighter or darker. The panel then says
**SEMIREALISTIC only** beside the rest.

## Post effects
They change the finished picture, one after the other, from the top of the list down.

1. Press **Add effect** and choose one.
2. Open it with its arrow and change its values.
3. The buttons at the right move it **up** or **down** and remove it (**x**). The box switches it off and keeps its
   values.

| Effect | What it does |
|---|---|
| **Bloom** | Bright things shine beyond their edges. **threshold** is how bright they must be. To make one thing glow, give its material an `ember.emissive` shader with a strength above it |
| **Colour grading** | Exposure, contrast, colour, or a table of colours from a picture (`lut`) |
| **Vignette** | Darker corners |
| **Pixels** | Large pixels |
| **Edges** | Lines round things |
| **Fade** | One colour over everything |
| Others | The game's own: every shader with `"features": ["post"]` is in the list by itself |

The order matters. Scanlines before the bloom shine; after it they are dark lines over the shine.

![A game's own scanlines before the bloom; the vignette is for PCs only](img/environment-effects.png)

**In a semirealistic game** the bloom works on light: only what is brighter than white shines, in five sizes from close
to wide. It always runs before the tone map, and the other effects after it. An own effect that is to work on light too
has `"hdr": true` in its shader file.

**What a phone runs.** Behind each effect is the time it takes on your PC. Phones start at the graphics level *Medium*,
PCs at *High*. With **runs** set to *at High only*, phones leave the effect out, and it says **PC only** in yellow. The
line below the list counts what a phone runs. A phone is many times slower than your PC: try the map there
([Playing on a phone](play-on-device.md)).

**Scene > Post effects** hides them all while you build.

## Make a new one
1. In the **Open** panel, press **New environment**. While an environment is open, the new one is a copy of it.
2. Type a name, such as `cave`, and press **Create**. It opens as `env.cave`.
3. In the map: **Map** panel > *Environment* > **Change**.

## Lights
1. Point into the scene and press **Shift + A**. Type `light` and choose **(point light)**, **(spot light)** or
   **(sun light)**.
2. Click where it goes. Point and spot lights hang 2.5 m above that place. **Esc** ends placing.
3. Drag the **orange dots**: how far it reaches and, for a spot light, how wide the full and the fading part of its cone
   are. With **Snap** or **Ctrl** they go in steps.
4. Colour and strength are in the **Object** panel. For a flame, add the component **Flicker** there.

![A point light with the dots of its range](img/environment-light.png)

A map whose environment has a sun needs no sun light.

**How many lights.** An object is lit by the strongest few only: 4 point and 2 spot lights in low poly games, 8 and 4 in
semirealistic ones. The **Map** panel counts the lights and names the object that most of them reach. It turns yellow
when there are too many. Make ranges shorter, or cut large floors into parts.

## Areas: a cave with its own mood
1. **Shift + A** > **(environment area)**, and click where it goes.
2. In the **Object** panel, set **environment**, such as `env.cave`.
3. Drag the orange dots until the box fills the cave. For a ball, tick **ball**.
4. **blend** is how many metres outside the box the change begins. The outer lines show it.
5. Move the camera in: the scene changes as the game will. **Scene > Environments of areas** turns that off.

![An area over the cave of the Physics demo's yard](img/environment-area.png)

Where areas overlap, the higher **priority** wins. What the area's environment leaves out stays as outside.

**The game needs one line,** after its camera's systems:
```java
EnvironmentAreaSystem areas = new EnvironmentAreaSystem(world, renderer.environment(), renderer.camera());
world.addSystem(areas);
areas.follow(player);   // optional: goes by the player's place instead of the camera's
```
Try it in the Physics demo: play `map.yard` and walk into the brick-coloured hut in the corner.

## Day and night
1. Make at least two environments, such as `env.noon` and `env.night`.
2. Make a third one and tick **Day and night**.
3. Give each hour its environment. In between they go over into each other.
4. **length** is how many seconds a day takes. **hour now** shows any hour, without saving it.

## In code
```java
renderer.environment().show("env.cave", 2f);    // in 2 seconds, with its effects
renderer.environment().setHour(20f);            // of an environment with a day
renderer.exposure().automatic = true;           // where the file says nothing about it
renderer.exposure().toneMap = ToneMap.FILMIC;
```
Effects that a game adds with `postEffects().add(...)` run after those of the file.

## The file
```json
{
  "version": 2,
  "fog": { "color": "#141a24", "start": 2, "end": 22 },
  "post": [ { "shader": "ember.glow", "threshold": 0.6, "from": "HIGH" },
            { "shader": "ember.vignette", "strength": 0.6 } ]
}
```
`post` and `day` need version 2; the editor sets it. Files of version 1 go on as they are.

## If something does not work
| You see | Reason and remedy |
|---|---|
| Red text in the panel | It names the value or the effect. The rest goes on, or the last good look stays |
| The map looks different from the file | An area is over it: **Scene > Environments of areas** |
| No post effects | **Scene > Post effects** is off, or the graphics level is too low for them |
| An own effect is not in the list | Its shader has no `"features": ["post"]`, or is not in the manifest |
| An area does nothing in the game | The game has no `EnvironmentAreaSystem` |
| The bloom shines everywhere | Raise its **threshold**, or lower the sun's strength |
| Nothing shines in a semirealistic game | The lamp is not brighter than white: give its `ember.emissive` material a strength of 5 or more |
| White is a little grey | The *neutral* tone map keeps room for what is brighter; *none* does not |
