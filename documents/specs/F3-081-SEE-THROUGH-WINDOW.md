# F3-081 — See-through window

- Status: Draft at template depth 2026-12-18, written with the rest of Phase 5b's specs (F3-076 to F3-094) for one
  review by the developer
- Phase: 5b
- Module / package: `ember-core` (`ember.render`, `render.internal`, shader includes)
- Depends on: F3-011 (shaders and materials), F3-077 (render fixes), F3-083 (tiers); spike S3-11
- Tasks: I3-865

## Goal
Let the player be seen behind trees, walls and anything else that stands between the camera and them: **a window**
cut into objects that list the feature, shaped by a mask picture, in one of three styles, centred on a point the game
sets once a frame. S3-11 built it for trees at no measurable cost; the developer asked for a mask so the window's look
can change (smooth, dithered, textured).

## Scope
- **A shader feature `seeThrough`**: any shader that lists it in its `features` gets the window's uniforms and an
  include (`see_through.glsl`) with one function to call in its fragment stage. `ember.toon`, `ember.pbr` and
  `ember.unlit` list it, off unless a material turns it on with the parameter `seeThrough` (1).
- **One window per renderer** (`Renderer.seeThrough()`), set by the game:
  - `focus` (world point, usually the camera's target at chest height), set each frame;
  - `radius` on screen as a share of the screen's height (S3-11: the same size on screen wherever the object is);
  - `mask`: a texture id, white open and black closed, laid over the circle; two masks ship with the engine
    (`ember/textures/window-soft.png`, `window-leafy.png`);
  - `style`: `DITHERED` (default), `CUT`, `SMOOTH`;
  - `enabled`.
- **Which pixels open:** only fragments that lie **between the camera and the focus** (their view depth less than the
  focus's) and inside the circle; behind the player nothing opens.
- **Styles:**
  - `DITHERED`: a fixed 4 × 4 screen pattern removes more pixels the more the mask is open; looks half see-through
    without blending (S3-11);
  - `CUT`: a hard edge in the mask's shape;
  - `SMOOTH`: the object's alpha follows the mask; needs a blended material. **On the phone's tier it falls back to
    `DITHERED`** (S3-11: blending every tree cost about 20 ms), on desktop it blends only materials that turn on
    `seeThrough`, which the world pass then draws in the blended queue.
- **Shadows:** objects keep casting their full shadow (the shadow pass ignores the window).
- **A dev panel** row (Render panel) to switch style, mask and radius while playing.

## Non-goals
- Several windows (split screen, several players).
- Outlines around the window's edge.
- Fading whole objects (a different feature, if ever needed).

## User-facing behaviour
When a tree, a roof or a wall stands between the camera and the player, a round (or leafy) opening shows the player
through it; the opening follows the player and closes when nothing is in the way.

## API sketch
```java
// ember.render
@PublicApi public interface Renderer { SeeThroughWindow seeThrough(); /* ... */ }

@PublicApi public final class SeeThroughWindow {
    public enum Style { DITHERED, CUT, SMOOTH }
    public SeeThroughWindow setFocus(float x, float y, float z);   // world point, every frame
    public SeeThroughWindow setRadius(float shareOfScreenHeight);  // default 0.12
    public SeeThroughWindow setMask(String textureId);             // default "ember.window-soft"
    public SeeThroughWindow setStyle(Style style);                 // SMOOTH falls back to DITHERED on LOW_POLY
    public SeeThroughWindow setEnabled(boolean on);
    public Style effectiveStyle();                                 // after the tier's fallback
}
```
```glsl
// see_through.glsl, in a fragment shader that lists the feature
float seeThroughAlpha();   // 1 closed, 0 open; DITHERED and CUT discard inside it, SMOOTH returns the share
```
Happy path in a game, after the camera system:
```java
renderer.seeThrough().setEnabled(true).setFocus(player.x, player.y + 1.2f, player.z);
```
A tree material: `"params": { "seeThrough": 1 }`.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** turn it on and set the focus each frame; mask, style and radius have defaults.
- **Names:** "see-through window", the term the developer used; "focus", "mask", "style".
- **Units and conventions:** focus in world metres; radius as a share of the screen's height.
- **Per-frame calls:** `setFocus` (no allocation, stores three floats).
- **Cost:** constant; the shaders do the rest.
- **Internal state:** the window owns its values; uniforms are set once a frame for every shader that lists the
  feature (as the environment's uniforms are).
- **Misuse:** a mask id that is not a loaded texture → dev-mode error naming it, the default mask used; `SMOOTH` on a
  phone → a one-time dev-mode note that it fell back.

## Data model
Two mask textures in `ember-core` resources (RGB, see F3-077). The `seeThrough` material parameter.

## Dependencies
`ember-core` only.

## Lifecycle/resource ownership
The window belongs to the renderer; its mask textures are engine assets, loaded with the engine's other textures.

## Error handling
As in the API review; nothing is thrown while playing.

## Performance considerations
S3-11 measured no difference within 0.3 ms on the phone for every style with opaque trees. Budget: at most 0.3 ms on
the phone (three rounds, standing behind a canopy), checked in `demo-ground`.

## Worked example
A game switches to the leafy cut window in its settings:
```java
renderer.seeThrough().setMask("ember.window-leafy").setStyle(SeeThroughWindow.Style.CUT);
```

## Acceptance criteria
1. Standing behind a tree, the player is visible through the window in each style on desktop; on the phone `DITHERED`
   and `CUT`, and `SMOOTH` falls back to `DITHERED`.
2. Objects behind the player, and those not listing the feature, are not opened.
3. The window is the same size on screen for near and far objects.
4. Shadows are not opened.
5. A grey mask works (F3-077).
6. Cost at most 0.3 ms on the phone.

## Tests
`SeeThroughWindowTest` (defaults, fallback by tier, uniforms set once a frame), shader compile tests with the feature
on `ember.toon`, `ember.pbr` and `ember.unlit`; pictures of each style in `demo-ground` (the trees) and in
`demo-shaders` (a wall).

## Risks/open questions
1. **Smooth on the phone** stays dithered (proposed). Blending only the instances inside the window would need the
   world pass to split instanced batches each frame; possible later if the developer wants smooth on the phone.
2. **Which objects list it** in a game: trees and tall props; walls of hand-made places. Ground and characters must
   not, or the player would see through themselves.
