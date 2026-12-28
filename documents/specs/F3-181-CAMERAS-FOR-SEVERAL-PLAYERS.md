# F3-181 — Cameras and screens for several players

- Status: Ready; approved by the developer 2026-12-28 with the proposed answers
- Phase: 11, part B
- Module / package: `ember-core` (`ember.camera`, `ember.ui`, `ember.audio`)
- Depends on: F3-123 (`RenderViews`), F3-180, F3-081 (the see-through window), F3-032 (positional sound)
- Tasks: I3-1860

## Goal
Everybody sees their own figure: together in one picture while they are near each other, or each in a part of the
screen.

## Scope
1. **`GroupCamera`:** a top-down rig that keeps all its targets in the picture, moving away as they part, up to a
   limit. At the limit the game decides: figures are held at the picture's edge (`GroupEdge`), or the screen is split.
2. **`SplitScreen`:** one view for each seat over `RenderViews`: 2 side by side or one above the other, 3 and 4 in
   quarters. People coming and going change the parts. Each view has a camera rig of its own.
3. **Camera systems for a view:** a world takes one system of a class, so `TopDownCameraSystem`, `FollowCameraSystem`
   and `ShoulderCameraSystem` learn to move several cameras: a rig with a `seat` moves that seat's view.
4. **HUD for each part:** `SplitScreen.ui(seat)` gives a stage area over that part, scaled to its size.
5. **Sound:** several listeners. A sound is as loud as for the nearest one, and its side is that listener's.
6. **The see-through window** opens round each seat's figure in its own view, and round the nearest four in a shared
   one.

## Non-goals
Split screen with first-person weapons (`ViewModel` is made for one view), split views on phones as a promise
(measured only), slanted dividing lines, several streamed worlds at once.

## User-facing behaviour
Two people walk apart: the camera rises, and at its limit they are held or the screen splits, as the game chose.

## API sketch
```java
GroupCamera group = world.add(rig, new GroupCamera());
group.targets.add(heroOne);
group.targets.add(heroTwo);
group.nearest = 12f;                // metres from the ground point, with everybody together
group.farthest = 26f;
group.margin = 0.12f;               // share of the picture kept free round them

SplitScreen split = new SplitScreen(context, seats).setLayout(SplitLayout.SIDE_BY_SIDE);
split.camera(1);                    // the camera that seat 1's rig moves
split.ui(1).addActor(healthBar);
```

## API review
- **Happy path:** targets, or one `SplitScreen`. **Units:** metres, shares of the picture. **Per-frame calls:** the
  systems'; nothing allocates.
- **Cost:** each view draws the world again (F3-123: 1.03 to 1.12 times one view on the desktop); in the Javadoc.
- **Internal state:** `targets` is the game's list; the dead are skipped.
- **Misuse:** a split for one seat is one full view. No targets: the camera stays.

## Data model
`seat` in three camera rigs, 0 when missing. Nothing is saved.

## Dependencies
None new.

## Lifecycle/resource ownership
`SplitScreen` is disposed by its scene and gives the main view back.

## Error handling
As in F3-123.

## Performance considerations
| | Desktop (reference PC) | Phone |
|---|---|---|
| Two views, `demo-coop` | 60 frames a second | measured; no promise |
| Four views | 60 frames a second | not meant |
| Group camera | 0.05 ms | 0.1 ms |

## Worked example
As the sketch; `demo-coop` uses both and switches in its settings.

## Acceptance criteria
1. Four figures running apart and together for a minute are never outside the picture before the limit is reached.
2. With one target `GroupCamera` gives the same picture as `TopDownCamera` with the same numbers.
3. In a split each part shows the right figure, HUD and see-through window, and still after the window was resized.
4. Games with one player hear and see exactly what they do now.

## Tests
`GroupCameraTest`, `SplitScreenTest` (layouts, coming and going, resizing), camera systems with two rigs, sound with
two listeners, an allocation test, pictures from `demo-coop`.

## Risks and open questions
1. **Streamed worlds follow one point.** With a group camera that is the middle, and the limit keeps people near
   enough. Split views in streamed worlds need `WorldStreamer` with several points; left out until a game wants it.
2. **Question: which is the usual way for your games?** *Proposed:* one shared picture with people held at its edge,
   as most top-down games do; split as a setting.
