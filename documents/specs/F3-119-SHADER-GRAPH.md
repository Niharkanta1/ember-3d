# F3-119 — Shader graph

- Status: Implemented 2026-12-23 (approved 2026-12-22)
- Phase: 7
- Module / package: `ember-editor`
- Depends on: ADR3-011, F3-107, F3-124
- Tasks: I3-1245
- Requirements: ED-200 to 206

## Goal
Water, holograms, dissolving enemies and own post effects without writing GLSL, as ordinary shader assets.

## Scope
- **Two kinds of graph:** *surface* and *post effect*.
- **Files:** `shaders/<name>.graph.json` is what is edited; saving writes `<name>.shader.json`, `.frag` and, with a
  vertex offset, `.vert`, with a line "made from … do not edit". Games and builds know only the latter.
- **Types:** number, 2, 3 and 4 numbers, colour, texture. Numbers widen by themselves; other joins need a node.
- **Nodes, first set (about 45):**
  - *Input:* parameter (number, colour, texture), UV, position and normal (object, world), view direction, vertex
    colour, time, screen place, scene depth, scene picture (post only), constant;
  - *Maths:* add, subtract, multiply, divide, power, min, max, clamp, saturate, mix, step, smooth step, sine, cosine,
    fract, floor, abs, one minus, dot, cross, normalise, length, remap, split, join;
  - *Pictures:* sample texture, tile and move UV, turn UV, noise (value, simplex, cells), checker, gradient, triplanar;
  - *Looks:* Fresnel, dissolve, normal from height, desaturate, blend modes;
  - *Output:* surface (colour, normal, roughness, metal, glow, alpha, cut-off, vertex offset) or post (colour).
- **Own GLSL** in one node (*Code*), with named inputs and one output.
- **Making the shader:** nodes in order, equal parts once, unused parts left out; joined to the engine's chunks for
  light, shadow, fog, skinning, instances and tiers (ADR3-011), so all of these work.
- **Editing:** search by name with Space or by dropping a line on empty ground; boxes with comments; copy and paste; a
  small picture on each node of what it gives.
- **Preview** on a ball, cube, plane or a model of the project; the parameters become the material's list.
- **Mistakes:** types that do not fit are refused while joining. A compiler's error is led back to its node by line
  numbers; the last good shader stays.

## Non-goals
Turning GLSL into a graph, compute shaders, visual scripting, materials that need several passes.

## Design sketch
```java
record NodeType(String id, List<Port> in, List<Port> out, String glsl) {}                 // "{a} * {b}"
final class ShaderGraph { List<GraphNode> nodes; List<Link> links; List<String> problems(); }
final class GraphCompiler { GeneratedShader compile(ShaderGraph graph); }   // pure, tested without a window
```
Node types are a table in a resource file, so a new node is a few lines. The canvas is `imgui.extension.nodeditor`, in
the registered library.

## Performance
Compiling a graph of 60 nodes to text within 10 ms, seen within 200 ms. A warning when a shader reads more than 4
textures or is estimated heavier than `ember.pbr` on the phone.

## Acceptance criteria
1. Dissolve, hologram, moving water, flag in the wind, triplanar rock, and the post effects heat haze and outline are
   made from nodes and run on desktop and the phone.
2. A generated surface shader takes light, shadow and fog as `ember.toon` or `ember.pbr` does.
3. Every node type compiles on OpenGL 3.3 and ES 3.0.
4. A mistake in a *Code* node is shown at that node, and the picture stays.
5. The same graph gives the same text, so git shows only true changes.

## Tests
`GraphCompilerTest` (golden text), `GraphTypesTest`, `EveryNodeCompilesTest` (a hidden window, one graph a node),
`GraphFileTest`, `ErrorLineTest`; a phone run of the example shaders.

## Risks and open questions
1. The node canvas of imgui-java was not tried in S3-12. The task's first step does; `imnodes` is the other choice, also
   in the library.
2. Skinned models with a vertex offset need care with outlines and shadows, which must bend the same way.

## Implementation notes (I3-1245, 2026-12-23)
- **Core:** chunks `ember/pbr` and `ember/standard.vert` have hooks (`EMBER_ROUGHNESS`, `EMBER_METAL`, `EMBER_NORMAL`,
  `EMBER_LOCAL_NORMAL`, `EMBER_VERTEX_OFFSET`), nothing without them. `Materials.previewShader(id, content, glsl)` shows
  GLSL that no file has, after compiling it once, and gives the compiler's messages with GLSL ID and line.
- **Node types** are 67 rows of `ember-devtools/src/main/resources/ember/editor/graph/nodes.json`. What differs between
  surface, vertex, post and picture (where the UV comes from, say) is in `GraphStage`.
- `GraphCompiler` is pure. It also makes one shader with all nodes for the small pictures (`NodePictures`), so a graph
  costs one compilation more.
- `ShaderGraphDocument` saves the graph with its generated files as parts; the graph itself is not in the manifest.
- **UV:** the engine gives a model's texture coordinates to a shader only when a glTF material has a texture. Generated
  shaders define `textureFlag` themselves when the mesh has coordinates.
- `ReadyGraphs`: seven graphs, used by `demo-shaders` (`GraphsScene`). `ReadyGraphsTest` fails when the demo's files are
  not what the graphs give today; with `EMBER_WRITE_GRAPHS=1` in the environment it writes them.

**Deviations**
- The canvas is the editor's own (`GraphCanvas`, on ImGui's draw list). `nodeditor` and `imnodes` were **not tried**:
  undo steps, refusals while dragging, zoom and scripted checks need the positions and lines in our own hands.
- **Shadows and `ember.outline` do not bend** with a vertex offset (risk 2). The engine's depth shader is one for all
  materials. The guide says so.
- 67 nodes instead of about 45. `GraphFileTest`, `GraphTypesTest` and `ErrorLineTest` are parts of `ShaderGraphTest` and
  `GraphCompilerTest`. `EveryNodeCompilesTest` is part of the scripted checks, as it needs a real window.

**Measured:** 60 nodes to text with pictures 1.7 ms (goal 10). Seen after a change: at most 0.08 s of rest and about
20 ms of compiling on the desktop. The estimate of cost is a count of steps, not a measurement.

**Checked:** `runChecks -Ppart=graphs`: 270 shaders, each node with each light and as a post effect, on OpenGL 3.3, and
each node's code as GLSL ES 3.00 in the desktop's driver; a graph joined with the mouse, a colour refused by a number, a
mistake in *Code* told at its node, saved, a material of it, the seven ready ones. The pictures of `demo-shaders` are
the same as before the hooks. **On the phone (RMX3461):** `GraphsScene` with all seven at 60 fps.
**Not checked:** each single node on the phone; the panels, search and comment boxes by hand; graphs on skinned models.
