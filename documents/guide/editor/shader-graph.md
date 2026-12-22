# The shader graph
Water, holograms, dissolving enemies and own post effects, made of boxes that are joined with lines. No GLSL is needed.

![A ball with a glowing edge: the scene, the graph, and the chosen node's values](img/graph-glow.png)

## Make one
1. Press **New shader** in *Open*.
2. Choose what it **begins as**: an empty surface, an empty post effect, a ready one, or a copy of the open one. Ready
   are dissolve, hologram, moving water, flag in the wind, rock from three sides, heat haze and outline.
3. Give it a name and press **Create**. The *Graph* opens beside the scene.

A **surface** is the look of a model. A **post effect** changes the whole picture. This cannot be changed later.

## First steps: a glowing edge
1. In an empty surface, move the mouse over the graph and press **Space**. Type `fresnel` and press Enter.
2. Drag from the dot on the right of *Fresnel* and let go on empty ground. The list has only nodes that fit: choose
   *Multiply*.
3. Drag from *b* of *Multiply* to empty ground and choose *Colour setting*. Name it `edge` in the panel and give it a
   colour.
4. Drag from the right dot of *Multiply* to *glow* of *Surface*. The ball glows at its edge.
5. Save, then press **New material with it** (choose nothing in the graph to see the button). The material has *edge* as
   a value of its own.

## Working on the graph
| Do this | For |
|---|---|
| Space, right click, or **Add** | a new node, by name or by what it does |
| Drag from dot to dot | joins them; onto empty ground, a new node that fits |
| Drag from a joined dot on the left | takes the line off, to put it elsewhere |
| Click, Shift+click, drag a box | chooses nodes; click a line to choose it |
| Drag a node | moves it, and all chosen ones |
| X or Delete | removes what is chosen; a right click removes a line |
| Shift+D, Ctrl+C, Ctrl+V | copies; pasting works in another graph too |
| Ctrl+J or **Comment** | a box with a comment round the chosen nodes; right click its title to write |
| A | all or none |
| Middle or right mouse, wheel | moves the ground, zooms |
| Home or **Show all** | the whole graph, or the chosen nodes |
| Ctrl+Z, Ctrl+S | as everywhere |

These keys work while the mouse is over the graph.

**The dots' colours** are kinds of values: grey a number, green two, blue three, violet four, yellow a colour, red a
picture. A number fits everywhere and widens by itself. When two do not fit, the line turns red and the text below says
what to put between them.

**The small picture** on a node is what it gives, on a ball seen from the front. Turn them off with **Pictures**.

## Values
Choose a node to see its inputs in the panel. An input without a line has a value there. Some say *the model's own* or
*the usual*: take the tick away to give a value. Right click a value to go back.

**Settings** are nodes too: *Number*, *Colour*, *Two numbers* and *Picture setting*. Each material has its own value for
them, and code can change them: `params.set("amount", 0.5f)`. When nothing is chosen, the panel lists them all.

## What the result takes
| Input of *Surface* | |
|---|---|
| color, alpha | without a line, those of the model and its picture |
| cutoff | what has less alpha is not drawn; for holes with sharp edges |
| glow | added after the light; above 1 it feeds the *Glow* post effect |
| roughness, metal, normal | for the light |
| offset | moves each corner of the model, in metres: flags, waves, breathing |

**light** in the panel is *as ember.pbr*, *cartoon, as ember.toon* or *none*. Light, shadows, fog, animated models and
copies work with all graphs.

- An offset needs a model with enough corners. A flat board of four corners cannot wave; *cloth* and *plane* in the
  preview have many.
- *Face normal* gives light that follows the bent shape. Without it the light stays that of the unbent model.
- **Shadows, and the outline of `ember.outline`, keep the unbent shape.** With large offsets this can be seen.

## Your own GLSL
*Code* takes a few lines of GLSL. Write its inputs as `a float, tint color`, choose what it gives, and end with
`return`. A mistake makes the node red and is told in the panel; the last good shader goes on being shown.

![A mistake in a Code node](img/graph-mistake.png)

## What it costs
Above the graph stands how often each point looks into a picture, and about how many steps the nodes take. It turns
orange with more than 4 pictures or when the nodes cost more than the light itself. This is an estimate: try heavy
shaders on a phone.

## Files
`shaders/<name>.graph.json` is what you edit. Saving also writes `<name>.shader.json`, `<name>.frag` and, when needed,
`<name>.vert`. The game uses only those. **Do not edit them by hand**: the next save writes over them. Shaders that were
written by hand have no graph and do not open here.

To use a post effect, add it to an [environment](environment.md) or in code:
`renderer.postEffects().add("shader.my-effect")`.

## To look at
`demo-shaders` shows all seven ready graphs: press E until *made as graphs in the editor* stands below.

![Dissolve, hologram, flag, rock and water, with outline and heat haze, on a phone](img/graph-examples.png)

```powershell
./gradlew :demos:demo-shaders:desktop:run "-Dgraphs=true"
```
