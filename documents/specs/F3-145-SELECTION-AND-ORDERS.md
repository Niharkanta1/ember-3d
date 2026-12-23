# F3-145 — Selection and orders

- Status: Implemented 2026-12-23
- Phase: 9
- Module / package: `kit.selection`
- Depends on: F3-020 (picking), F3-018 (decals), F3-144
- Tasks: I3-1520

## Goal
The player picks units with a click, a frame or a finger and tells them what to do; a computer player gives the same
orders through the same door.

## Scope
- **`Selectable`** (component): kind, radius, height, priority (soldiers before workers before buildings).
- **`Selection`:** click, frame, double click for all of a kind in view, add and take away, groups 1 to 9, only one
  team's. A frame that holds units leaves buildings out. The dead leave by themselves.
- **`Order`:** a kind (a word), a place or a target. The kit's own: `move`, `attack`, `attack-move`, `patrol`, `hold`,
  `stop`. A game adds its own, such as `gather` and `build`.
- **`OrderQueue`** (component): the order being carried out and up to eight after it; replaced or added to.
- **`Orders`:** gives an order to a selection; says what a click on this ground or thing means, by rules the game sets
  (enemy: attack; tree: gather; ground: move); events `OrderGiven`, `OrderDone`, `OrderFailed`.
- **Shown:** a ring under each selected unit, health bars of the selected, the frame, a mark where the order went.
- **Fingers:** tap selects or orders, long press and drag draws the frame, two fingers move the camera.

## Non-goals
Carrying orders out: F3-146 moves, F3-147 fights, F3-149 builds and gathers. Orders over a network, undo.

## Decision: two packages, not one
`ARCHITECTURE.md` plans everything of this phase in `kit.selection`, on `kit.common` alone. Units that walk and shoot
need `kit.ai` and `kit.combat`. **Proposed:** `kit.selection` as here, on `kit.common` only, and a new
**`kit.strategy`** on `kit.common`, `kit.selection`, `kit.ai` and `kit.combat`. The table there changes with this task.

## API sketch
```java
@PublicApi public final class Selection {
    public Selection(World world, EventBus events, int team);
    public boolean click(Ray ray, boolean add);
    public int frame(Camera camera, Rectangle screen, boolean add);
    public void saveGroup(int number);
    public void loadGroup(int number);
    public int size();
    public int get(int index);
}
@PublicApi public final class Orders {
    public Orders(World world, EventBus events);
    public void give(IntArray units, Order order, boolean queue);
    public Orders on(String targetKind, String order);
    public Order meaning(Selection who, int target, Vector3 place);
}
```

## Performance
500 units: a frame 0.3 ms on the phone, rings and bars in at most 4 draw calls, no garbage per frame.

## Acceptance criteria
1. A click takes the unit that is seen in front; a frame takes all whose middle is in it, and none else.
2. The rules of priority, team, double click and groups hold, also when units died in between.
3. Queued orders are carried out in turn; a new one without queueing ends the rest.
4. An order to a target that dies ends with `OrderFailed`, and the next one begins.
5. Everything can be done by fingers alone, and by mouse and keys alone.

## Tests
`SelectionTest` (1, 2), `OrderQueueTest` (3, 4); (5) by the scripts of `demo-strategy` (F3-151).

## Risks and questions
**Proposed default:** left button selects, right button orders.

## Implementation notes (2026-12-23)
Criteria 1 and 2 are done in `SelectionTest`, 3 and 4 in `OrderQueueTest`. For 5, `SelectionTest` selects, frames and
orders with real events of a mouse and of fingers; a whole match by fingers comes with F3-151.

- **All who get the same `Order` object are a group.** F3-146 needs no other word for it.
- **`Selection.frame`** takes shares of the window, not pixels, so it does not depend on the size of the window.
- **`Orders` is a system:** it ends orders whose target is gone, so it must be added to the world, before the systems
  that carry orders out. An order `stop` empties the queue and is never carried out itself.
- **`Orders.only`** names the component an order needs; the others walk there instead.
- **`SelectionControls`** reads mouse and fingers, **`SelectionRings`** and **`SelectionOverlay`** show the result. The
  ring is a model of the game's.
- Priority 0 stands for buildings; the first of a selection is the one of the highest priority.
- Time on the phone is measured in `demo-strategy`.
