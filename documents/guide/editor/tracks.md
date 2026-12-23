# Tracks

A race track is a row of points in a map. The way goes through them smoothly and closes by itself; cars, drivers, laps
and the small map all follow it. The road that one sees is a model of its own, so a track works on any ground.

**To try it:** open the project `demo-racing`. Its two maps, `harbour` and `pass`, have 16 and 17 points.

![The points of the Harbour Ring, seen from above](img/track-points.png)

The yellow lines are the edges and the line between them the middle. The green line across is the start; the way goes on
from there to the point with the next number.

## 1. Make a track
1. Make a prefab with a `TrackPoint` on it and nothing else, or use `prefab.track-point` of the demo.
2. Put at least **4** into the map. In the Object panel, open `TrackPoint` and give each its values:

| Value | What it says |
|---|---|
| `order` | Its place in the row. The smallest number is the line of start and finish. Each number only once; gaps are fine, so count in tens and there is room for more |
| `halfWidth` | Metres from the middle to the edge, here. Between two points it changes evenly |
| `track` | The name, if the map has more than one. Leave it at `track` otherwise |

3. The lines appear as soon as there are four points without mistakes. Move a point with `G` and they follow.

Points **15 to 50 m** apart do well. Put them closer in a bend, and two or three in a row on a straight, or it will
swing. The height of a point counts too: put it on the ground.

**Leave room before the line.** Cars start behind it, on the way that leads to it: six cars need 40 m, best straight.

## 2. Build the demo's road again
The road, kerbs, land, trees and barriers of `demo-racing` are made by a script **from the points in the maps**. After
you have moved, added or removed points:

1. Save the map in the editor.
2. In `demos/demo-racing`:
   ```powershell
   python make_tracks.py
   ```
3. As the editor would save them:
   ```powershell
   $env:EMBER_WRITE_LEVELS=1; .\gradlew.bat :ember-devtools:test --tests "*DemoLevelFilesTest" --rerun;
   $env:EMBER_WRITE_LEVELS=$null
   ```

> **The script writes the whole map again.** It keeps the points and nothing else: objects that you added are gone. Add
> them to `levels()` in the script, or copy the finished models to a project of your own.

## 3. Play it
**F5** plays the open map: a race of three laps, with you at the back.

## If something does not work
The game does not start on a track with mistakes; the message says which.

| It says or shows | Do this |
|---|---|
| no lines in the map | There are fewer than 4 points, or a mistake below. Press **F5** to read it |
| needs at least 4 points | Add points, or correct `track`: it must be the same name on all |
| has two points with order ... | Give one of them another number |
| has the points ... less than 2 m apart | Move one; a copy often lies on its original |
| has no width at point ... | Set `halfWidth` above 0 |
| the way crosses itself wildly | Two numbers are in the wrong order |
| drivers leave the road in a bend | The road model is not the one of these points: build it again (section 2) |

How cars, races and drivers work is in [chapter 08](../08-racing.md).
