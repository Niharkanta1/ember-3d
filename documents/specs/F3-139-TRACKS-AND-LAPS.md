# F3-139 — Tracks, checkpoints and laps

- Status: Implemented 2026-12-23. Written and implemented under the developer's standing approval
  ("proceed with the implementation without the approval. choose recommended defaults", 2026-12-23); not reviewed by
  them yet
- Phase: 8
- Module / package: `kit.vehicle`
- Depends on: F3-138, F3-062 (levels), F3-063 (`PathPoint` as the pattern)
- Tasks: I3-1420

## Goal
A closed track is a row of points in a map. From it come laps that cannot be shortened, places, times, the way back
after an accident, and what drivers need to know.

## Scope
- **`TrackPoint`** (component of map objects): track name, order, half width. The editor draws the middle line and both
  edges, and says when something is wrong.
- **`Track`:** a closed smooth curve through the points, sampled every metre: place, direction, width and bend at a
  distance; the nearest distance for a place, looked for near the last one.
- **`Racer`** (component): written: distance, lap, place, times, wrong way, finished.
- **`RaceSystem`:** countdown (cars held), checkpoints as equal parts of the track that must be passed in order, laps,
  places, finish; `putBack` onto the track; events `RaceStarted`, `LapDone`, `RaceFinished`, `WrongWay`.

## Non-goals
Open tracks from A to B, forks, championships over several races, ghosts, saving more than a best time (the game does
it).

## API sketch
```java
@PublicApi public final class Track {
    public static Track read(World world, String name);
    public float length();
    public float nearest(Vector3 place, float hint);
    public Vector3 at(float distance, float side, Vector3 out);
    public float bend(float distance);
}
@PublicApi public final class RaceSystem extends EntitySystem {
    public RaceSystem(World world, Track track, EventBus events);
    public void start(int laps, float countdown);
    public void putBack(int car);
}
```

## Performance
Six racers: 0.05 ms a step on the phone; no garbage.

## Acceptance criteria
1. Driving round counts a lap; turning back over the line and across it again does not, nor does a short cut that leaves
   out a checkpoint.
2. Places are right in every step while two change them, and at the finish follow the times.
3. A car put back stands on the track, looks along it, and is not in another one.
4. Mistakes in the points are named: fewer than four, two with the same order, points too close.
5. The editor draws the track and its page in the guide says how to make one.

## Tests
`TrackTest`, `RaceTest` in `kit-gameplay` (1 to 4); the editor's check part of the demo (5).

## Implementation notes (2026-12-23)
- As specified. The editor draws a track as soon as it has no mistakes; a mistake is named by `Track.read` when the map
  is played, not in the Map panel.
- Tests: `TrackTest` (4), `RaceTest` (4), and `demo-racing`'s with whole races.
