# F3-134 — Quests

- Status: Draft 2026-12-23, at template depth, for the developer's review ("Write 7c specs")
- Phase: 7c
- Module / package: `kit.quests` (new), editor check
- Depends on: F3-029 (zones), `ember.save` (`WorldFlags`, `SaveData`); used with F3-132 and F3-046, without knowing them
- Tasks: I3-1370

## Goal
Tasks with steps are written as data. The game counts what happens, shows what to do next, and a save keeps it.

## Scope
- **A quest file** (`quests/*.quests.json`): quests with title, text, and **stages** that follow each other. A stage has
  **objectives**; when all that are not optional are met, the next stage begins. `choice` on a stage lists other stages
  the game may go to instead, for quests with two ends.
- **Objectives** are of three kinds, which cover the usual ones:
  - `count`: something happened so often, by `quests.tell("rat", 1)`;
  - `have`: a number the game is asked for, such as items carried. It can also become unmet again;
  - `flag`: a world flag has a value.
- **`QuestLog`** (system): start, advance, fail, finish; which quests are open and what is missing; the one followed.
- **Heard by itself:** `ZoneEntered` tells `zone:<tag>`. All else is one line in the game.
- **Rewards** are a list of names and numbers in the file. The game hears `QuestFinished` and hands them out.
- **Functions for Ink:** the game binds `quest(id)`, `startQuest(id)` and `advance(id, stage)`; the guide has the lines.
- **Where to go:** an objective can name a place, the tag of a spawn point, for the game's marker or minimap.
- **Editor check:** a file with an unknown stage, a stage nobody reaches, a missing string or a place that is in no map
  is reported with quest and stage.

## Non-goals
Quests made at random, time limits, quests shared by several players, a quest editor with boxes and lines, the log's
screen (the demo has one to copy).

## Data model
```json
{ "version": 1, "quests": [
  { "id": "lantern", "title": "quest.lantern", "stages": [
    { "id": "find", "text": "quest.lantern.find", "objectives": [
      { "id": "lantern", "have": "item:lantern", "need": 1, "place": "crypt-door" },
      { "id": "rats", "count": "rat", "need": 5, "optional": true } ] },
    { "id": "return", "text": "quest.lantern.return", "choice": ["keep"], "objectives": [
      { "id": "told", "flag": "miller.has-lantern", "is": true } ] },
    { "id": "keep", "text": "quest.lantern.keep", "end": "failed" } ],
    "rewards": { "coins": 30 } } ] }
```
Titles and texts are string IDs. Saved for each quest: its state, stage and counts, by ID. After an update of the game,
a stage that is gone goes back to the first stage that still exists before it, with a warning.

## API sketch
```java
@PublicApi public final class QuestLog extends EntitySystem {
    public QuestLog(World world, QuestBook book, WorldFlags flags, EventBus events);
    public QuestLog source(String prefix, ToIntFunction<String> amount);     // "item" -> inventory::count
    public boolean start(String quest);
    public void tell(String what, int amount);
    public void advance(String quest, String stage);  public void fail(String quest);
    public QuestState state(String quest);                                   // UNKNOWN, OPEN, DONE, FAILED
    public Quest quest(String id);                                           // text, stage, objectives with have/need
    public void follow(String quest);  public Quest followed();
    public void save(SaveData into);  public void load(SaveData from);
}
@PublicApi public final class QuestBook { public static QuestBook parse(JsonValue json, String source); }
@PublicApi public record QuestStarted(String quest) {}
@PublicApi public record ObjectiveChanged(String quest, String objective, int have, int need) {}
@PublicApi public record StageReached(String quest, String stage) {}
@PublicApi public record QuestFinished(String quest, boolean failed) {}
```

## API review
- **Happy path:** `log.source("item", inventory::count)`, `log.tell("rat", 1)` when one dies, `log.start("lantern")`.
- **Per-frame:** only open quests' `have` and `flag` objectives are looked at, without garbage. The rest is events.
- **Misuse:** `have` with a prefix that no source has, or an unknown quest: an exception that lists the known ones.
  Starting a quest twice does nothing and returns false.
- **Order:** `StageReached` comes after all `ObjectiveChanged` of the step, and one call can pass several stages.

## Acceptance criteria
1. The quest above plays through by both ends, and each event comes once and in order.
2. Dropping the lantern makes its objective unmet as long as the stage lasts, not after.
3. Saved and loaded at every stage, the rest plays the same way.
4. A kill before the quest starts does not count; one that a flag shows, already done, counts at once.
5. A hundred open quests with three objectives each: below 0.1 ms a step on the desktop, no garbage.
6. The check names each of six mistakes put into a file on purpose.

## Tests
`QuestLogTest` (1 to 4), `QuestBookTest` (6), `QuestAllocationTest` (5).
