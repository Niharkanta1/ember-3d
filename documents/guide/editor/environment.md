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
| **Lit fog** | Semirealistic games: fog that lamps, sun and moon shine into; see below |
| **Moon**, **Stars**, **Clouds** | The night sky, and clouds by day; see below |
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

**In a low poly game** only the stops work, unless the game asks for more: see
[What a low poly game and a phone show](#what-a-low-poly-game-and-a-phone-show). The panel says which part is **off**.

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
| **Smooth edges** | Takes the stairs off edges in the finished picture |
| **Depth of field** | Semirealistic games: sharp at **distance** metres, give or take **range**; blurred before and behind, by **blur** |
| **Motion blur** | Semirealistic games: a blur when the camera turns or moves fast. **strength** 0.5 is like a film |
| Others | The game's own: every shader with `"features": ["post"]` is in the list by itself |

The order matters. Scanlines before the bloom shine; after it they are dark lines over the shine.

![A game's own scanlines before the bloom; the vignette is for PCs only](img/environment-effects.png)

**In a semirealistic game** the bloom works on light: only what is brighter than white shines, in five sizes from close
to wide. It always runs before the tone map, and the other effects after it. An own effect that is to work on light too
has `"hdr": true` in its shader file.

**Depth of field:** set **distance** to how far the camera is from what matters. Start with **blur** 0.5; 1 is already a
lot. For aiming or a talk, let the game add it instead, for that time only ([in code](#in-code)).

![Sharp at the second box, 5 m away](img/environment-focus.png)

**Motion blur is off until the player turns it on**, since it makes some people feel sick. So it does nothing in your
game either until the setting `motionBlur` is on. What is in the player's hand stays sharp.

**Smooth edges without an effect.** Semirealistic games draw each point of the picture several times and smooth the rest,
without anything in this list: 4 times at the graphics level *High*, 2 at *Medium*, once at *Low* and on phones. Add
**Smooth edges** here for a low poly game, or to say where in the order it runs.

![Above one sample of each point, below four](img/environment-smooth-edges.png)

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

**Shadows of lamps** (semirealistic games)
1. Select a point or spot light and tick **castsShadows** in the **Object** panel.
2. Move the light out of its lamp's own model, for example 15 cm below the shade. The model shades it otherwise.
3. Is a shadow missing because there are too many? Raise **shadowImportance** of the light that matters.

![Shadows from a spot light, in the engine's test scene](img/environment-lamp-shadows.png)

| Graphics level | Spot lights with a shadow | Point lights with a shadow |
|---|---|---|
| Low | 2 | none |
| Medium | 4 | none |
| High | 8 | 2 |

The lights that are bright and near get them; the others shine without. A point light costs as much as six spot lights:
use a spot light where the light goes one way. In low poly games one spot light can, if the game asks for
**LAMP_SHADOWS**.

**How many lights in a low poly game.** If it asks for **MANY_LIGHTS**, up to 32 in view, and each shines on everything
it reaches. Otherwise an object is lit by the strongest few only: 4 point and 2 spot lights. The
**Map** panel counts the lights and names the object that most of them reach. It turns yellow when there are too many.
Make ranges shorter, or cut large floors into parts.

**How many lights in a semirealistic game.** Up to 256 in view, and each shines on everything it reaches, also on one
large floor. What costs time is many lights on the same spot: the **Map** panel shows the most on one part of the
picture and turns yellow above 60. Shorter ranges help. A light fades out over the last part of its range. At the
graphics level *Medium* 128 shine, at *Low* 64; the weakest and farthest go first.

![Many lamps over a floor of one piece, in the engine's test scene](img/environment-many-lamps.png)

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

## Fog that catches the light
For semirealistic games. Lamps get a glow round them, and light that falls between columns shows as rays.
1. Tick **Lit fog**. **thickness** 0.05 hides two thirds of what is 20 m away; 0.02 is a haze, 0.15 a thick mist.
2. **height** is where it has thinned to a third. For mist that lies on the ground, take 1 to 1.5.
3. For a camera high above the ground, set **top** a little above the heads: over it there is no fog at all.
4. **uneven** makes slow clouds in it, which the wind moves. **towards you** makes it brighter against the light.
5. Does a lamp shine too much or too little in it? Change its **fogAmount** in the **Object** panel: 0 for none, 4 for
   a strong glow round a weak lamp.

![The night of the engine's test scene: a file with moon, stars, clouds and lit fog](img/environment-night.png)

**Fog in one place:** a cellar, a swamp, a spell.
1. **Shift + A** > **(fog volume)**, and click where it goes. The environment needs no lit fog for it.
2. Drag the orange dots. **round** makes a ball of it.
3. **thickness** counts on top of the fog around it. **edge** is how far from its sides it reaches its full thickness;
   with a small one you see where it ends.

![A fog volume with the dots of its sides](img/environment-fog-volume.png)

Only the 16 nearest in view are drawn. Light that must not come through a wall needs **castsShadows** on its lamp.
At the graphics level *Low* the fog is worked out more coarsely.

## Dark corners
For semirealistic games. Corners, folds and the ground under things get less light from around, so things stand on the
ground instead of floating before it. It is on without doing anything; the environment can change it.
1. Tick **Dark corners**.
2. **radius** is how many metres away a thing still makes a corner darker. 0.6 is right for rooms and people; take 1.5
   for dark places under tables, 0.2 for small things seen from close by.
3. **strength** is how much of it there is. 0 takes it away.
4. To see it alone, choose the look [**Occlusion**](views.md#direction-and-look).

![Above without, below with dark corners](img/environment-dark-corners.png)

It takes away light from the sky and from around only. What the sun or a lamp shines on stays as bright. Something that
should have none of it, such as a drawn figure, gets a [material](materials.md) with **occlusion** off. Windows, water
and other things that one sees through have none. At the graphics level *Low* there is none at all.

## What a low poly game and a phone show
A low poly game draws light as it always did, since that is fast on every phone. The parts of a dark mood are added one
by one, by name, in the game's code. Each can be turned off again without the others.

| Name in code | In the menu | What it adds |
|---|---|---|
| **TONE_MAPPING** | Tone map | The tone map: bright colours do not end flat |
| **COLOR_TABLE** | Table of colours | The colour table |
| **BRIGHT_TARGET** | Brighter than white | Light brighter than white, for bloom and for **by itself** under *Exposure* |
| **LIT_FOG** | Lit fog | Fog that lamps and sun shine into. No fog in one place |
| **MANY_LIGHTS** | 32 lamps | Up to 32 lamps in view, each on everything it reaches |
| **LAMP_SHADOWS** | A lamp's shadow | The shadow of one spot light with **castsShadows** |
| **SKY_LIGHT** | Light from the sky | Soft light and reflections from the sky. Cartoon materials stay as they are |
| **DARK_CORNERS** | Baked dark corners | Dark corners that were [baked at the import](assets.md#dark-corners-for-phones) |

**See it in the editor**
1. Open the map or the environment.
2. Choose **Phone > As a phone draws it**. The view is drawn at the graphics level *Medium*, as phones start.
3. Take the ticks below it away one by one to see what each part does. A grey one is not asked for by the game.
4. Close the editor or choose it again to go back. Nothing of this is saved: it is only for looking.

![The Phone menu](img/environment-phone.png)

**Ask for parts in the game,** where its configuration is made:
```java
config.features.add(RenderFeature.TONE_MAPPING);
config.features.add(RenderFeature.LIT_FOG);
```

**Let the player turn one off,** in a settings menu:
```java
renderer.graphics().features.remove(RenderFeature.LIT_FOG);
renderer.setGraphicsLevel(renderer.graphicsLevel());          // from the next frame on
```
At the level *Low* only **TONE_MAPPING**, **COLOR_TABLE** and **DARK_CORNERS** are left. A phone that cannot draw a part
goes without it. Whether a phone keeps its frame rate with the parts you chose, only the phone can tell
([Playing on a phone](play-on-device.md)). A semirealistic game has all of it, in its better way, without asking.

## A night sky
Works in every game, low poly ones too.
1. Give **Sky** dark colours, such as `#101830` above and `#26365a` at the horizon.
2. Tick **Moon**. **yaw** and **pitch** say where it stands, **phase** how much of it is lit. It lights the scene and
   casts the shadows when it is brighter than the sun. So take the **Sun** out, or give it a strength of 0.
3. Tick **Stars**. With *Day and night* they turn by the hour.
4. Tick **Clouds**. **cover** is how much of the sky they hide, by day too. **shadows** is how dark their shadows on the
   ground are, which wander with the wind; a low sun or moon makes none.

![The parts in the panel](img/environment-night-panel.png)

## Day and night
1. Make at least two environments, such as `env.noon` and `env.night`.
2. Make a third one and tick **Day and night**.
3. Give each hour its environment. In between they go over into each other.
4. **length** is how many seconds a day takes. **hour now** shows any hour, without saving it.
5. For a night with a moon, give the evening a **Moon** too, just under the horizon (**pitch** -2). It then rises instead
   of appearing.

## In code
```java
renderer.environment().show("env.cave", 2f);    // in 2 seconds, with its effects
renderer.environment().setHour(20f);            // of an environment with a day
renderer.exposure().automatic = true;           // where the file says nothing about it
renderer.exposure().toneMap = ToneMap.FILMIC;
renderer.litFog().enabled = true;               // counts where the file has no "litFog"
renderer.litFog().thickness = 0.03f;
renderer.occlusion().radius = 1f;               // counts where the file has no "occlusion"
renderer.lighting().contactShadows = 0.2f;      // the sun's shadow of small things, looked for this far; 0 for none
GraphicsSettings g = renderer.graphics();
g.samples = 4;                                  // 1, 2 or 4 times each point, on desktops
g.fxaa = true;                                  // smooth edges in the finished picture
g.motionBlur = true;                            // lets "ember.motion" run
renderer.setGraphicsLevel(renderer.graphicsLevel());    // now they count
PostEffect focus = renderer.postEffects().add("ember.focus").set("distance", 6f).set("range", 2f).set("blur", 0.6f);
lamp.lumens(800f);                              // a PointLight or SpotLight as bright as a bulb of 800 lumens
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
A foggy night:
```json
"moon":   { "yaw": 200, "pitch": 25, "size": 2.5, "phase": 1, "color": "#c8d8ff", "intensity": 0.8 },
"stars":  { "amount": 0.6 },
"clouds": { "cover": 0.4, "speed": 1, "shadows": 0.5 },
"litFog": { "thickness": 0.05, "height": 3 }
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
| A lamp casts no shadow | It is a low poly game that does not ask for **LAMP_SHADOWS**, **castsShadows** is off, or nearer lights took all places |
| A lamp with a shadow lights nothing | It hangs inside its own model: move the light out |
| No lit fog | It is a low poly game that does not ask for **LIT_FOG**, or nothing shines into it: it takes its light from sun, moon, lamps and *Light without a sun* |
| The moon gives no light | It stands under or just over the horizon, or its **phase** is near 0 |
| White is a little grey | The *neutral* tone map keeps room for what is brighter; *none* does not |
