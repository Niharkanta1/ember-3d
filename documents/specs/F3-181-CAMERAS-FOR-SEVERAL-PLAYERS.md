# F3-181 — Cameras and screens for several players

- Status: Implemented 2027-01-01, not reviewed by the developer yet (spec approved 2026-12-28)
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

## Implementation notes (2027-01-01)
`GroupCamera` with `GroupCameraSystem` and `SeatCameras` in `ember.camera`; `SplitScreen` and `SplitLayout` in
`ember.app`; `GroupEdgeSystem` in `kit.character`; `Audio.listenFrom(cameras)`; `RenderView.seeThrough()`;
`SeeThroughWindow.setFocus(index, …)`.

| Criterion | Result |
|---|---|
| 1. Four apart and together for a minute | Never nearer to the edge than the margin of 12%, up to the limit |
| 2. One target as `TopDownCamera` | The same matrix in 120 frames of running |
| 3. Each part's figure, HUD and window, after resizing | Places, cameras and foci by tests; the pictures come with `demo-coop` (F3-182) |
| 4. One player as before | The view, its shader variants and the listener are the same; all tests pass. No demo was looked at |
| Group camera at most 0.05 ms | 0.0009 ms on the desktop with the whole frame of the test, without garbage |

**How the distance is found:** each edge of the picture asks for a least distance for each figure. Moving the focus
makes one edge easier and the opposite one harder, so the best focus is where both ask the same; no search is needed.
The camera eases, but never closer than what the figures need now.

**Differences from the spec:**
- `GroupEdge` is `GroupCamera.hold(world, entity, move)` in the engine and `GroupEdgeSystem` in the kit, because only
  the kit knows what moves figures. Pushes and dodges are not held; at the limit they use up the margin.
- `SplitScreen` is in `ember.app`, which alone may know views, sound, seats and UI. It is made with
  `new SplitScreen(context, ui())` (the seats are the context's) and wants `update()` in every frame.
- `ui(seat)` is a table in the scene's own `Ui`, so touch and drawing need nothing new. It is smaller by the root of its
  share of the window; `setUiScale` changes that. In one picture for all it lies where the part would be.
- `setSplit(false)` is new: one picture for all, for a game that offers both.
- The rays of the mouse are those of the part of who has it.
- `FollowCameraSystem` and `ShoulderCameraSystem` for several seats take the seats' inputs too.

**Limits:**
- Shadows of the sun are made for the first part (F3-123): far away from it the other parts have none.
- A figure that `FollowCamera` or `ShoulderCamera` hides because the camera is too close is hidden in every part.
- Two or more points of the see-through window are other shader variants, compiled at the first use.

**Checked:** `gradlew -q check assembleDebug --continue`: 3,756 tests, 0 failed, 6 skipped; every other check and all
debug builds pass. Pictures of split screens come with `demo-coop` (I3-1870).
