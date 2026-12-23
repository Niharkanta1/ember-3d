# Quests

Tasks with steps are written in a JSON file. The game counts what happens, and the editor looks for mistakes. There is
no panel for quests; you write the file in a text editor.

**To try it:** `demo-rpg3d` has two in `quests/hollow.quests.json`: one with a choice and two ends, and a small one that
pays with coins. The stories in `assets-src/demo-rpg3d/ink` begin them and take them on.

## Write a quest
Make `quests/village.quests.json` in the game's assets and put it into the manifest as type `json`, say with the ID
`quests.village`:

```json
{ "version": 1, "quests": [
  { "id": "lantern", "title": "quest.lantern", "rewards": { "coins": 30 }, "stages": [
    { "id": "find", "text": "quest.lantern.find", "objectives": [
      { "id": "lantern", "have": "item:lantern", "place": "crypt-door" },
      { "id": "rats", "count": "rat", "need": 5, "optional": true } ] },
    { "id": "return", "text": "quest.lantern.return", "choice": ["keep"], "objectives": [
      { "id": "told", "flag": "miller.has-lantern" } ] },
    { "id": "keep", "text": "quest.lantern.keep", "end": "failed" } ] } ] }
```

- **Stages** follow each other as written. When all objectives are met that are not `optional`, the next one begins;
  after the last the quest is done.
- **`choice`** names stages that are only reached when the game says so (`advance`). They are left out otherwise.
- **`end`**, `done` or `failed`, ends the quest at that stage.
- **A stage without objectives** that must be met waits for the game.
- **`title` and `text`** are string IDs, or plain text in a game with one language.

Every objective says one of these:

| Key | Met when |
|---|---|
| `"count": "rat", "need": 5` | The game told of five rats since the stage began. `zone:<name>` is told by itself when a [trigger zone](exits.md) of that name is entered, by whomever its filters let in |
| `"have": "item:lantern", "need": 1` | The game answers that there are so many. It can become unmet again while the stage lasts |
| `"flag": "miller.has-lantern", "is": true` | The world flag has this value: true or false, a whole number or a text. Without `is` it is `true` |

It can also have a `text` of its own, and a `place`: the tag of a spawn point, for the game's marker.

## Warnings
The **Map** panel lists them under *warning(s)*, whatever map is open, for all quest files of the project. They are
looked for again when the map or a file changes.

| The warning says | Do this |
|---|---|
| ... needs one of count, have and flag | Look for a typing mistake in the key; there must be exactly one |
| have must be `<source>:<name>` | Write both, as in `item:lantern` |
| choice names the stage "...", which does not exist | Correct the name, or write the stage |
| the id "..." is taken | Give each quest, each stage of a quest and each objective of a stage its own |
| nobody reaches it | The stage is behind one with `end`: move it, or name it in a `choice` |
| there is no text "..." | Add it to a `strings.*` file. Only names with a dot and without a space are looked up |
| no map has a spawn point "..." | Correct `place`, or put a spawn point with this tag into a map |

The last three do not stop the game. **The others do:** the game refuses such a file when it reads it, and names all of
its mistakes. The editor does not know what the game answers to `have`: the game says so when a quest starts.

## In your game
```java
QuestLog log = new QuestLog(world(), QuestBook.parse(assets.get("quests.village", JsonValue.class), "quests.village"),
        flags, context.events())
        .source("item", name -> bag.count(name));                    // for "have": "item:..."
world().addSystem(log);

log.start("lantern");
log.tell("rat", 1);                                                  // when one dies
context.events().on(QuestFinished.class, e -> {
    if (!e.failed()) {
        log.quest(e.quest()).rewards().forEach(this::give);          // names and amounts from the file
    }
});
```

- **What to show:** `log.followed()` is the quest to point to, with `title()`, `text()`, `objectives()` and `next()`.
  `log.quests()` has all for a journal. The texts are what the file says; ask `Strings` for them.
- **Several files:** `book.with(other)` makes one of two.
- **Saving:** `log.save(data)` and `log.load(data)`. Load the flags and the bag first. When an update of the game took a
  stage away, the quest goes on from the last one before it that is still there.
- **From a conversation:** bind three functions, and declare them in the story as [flag](people.md) is:
  ```java
  talks.bind("quest", args -> log.state((String) args[0]).name())    // "UNKNOWN", "OPEN", "DONE", "FAILED"
          .bind("startQuest", args -> log.start((String) args[0]))
          .bind("advance", args -> log.advance((String) args[0], (String) args[1]));
  ```
  ```ink
  EXTERNAL quest(id)
  EXTERNAL startQuest(id)
  EXTERNAL advance(id, stage)

  { quest("lantern") == "UNKNOWN":
      Miller: My lantern is gone. Will you look for it?
      ~ startQuest("lantern")
  }
  ```
