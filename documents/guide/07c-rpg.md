# 07c — A role-playing game

This chapter goes through what makes a place feel lived in: people with a day and something to say, quests that
remember, and things to wear. The worked example is `demo-rpg3d`; in section 3 you add a person to it.

You need the editor ([chapter 07](07-editor.md)), brains and stats ([chapter 02](02-collision-combat-and-ai.md)),
characters on physics ([chapter 05](05-physics-and-platformers.md)) and navmeshes ([chapter 06](06-navmeshes.md)).

> **Status:** written for Phase 7c (G3-7c) from the delivered code and `demo-rpg3d`. Scripts played the demo through
> on the desktop and on a phone. Nobody has judged yet how it plays by hand.
> Approved by the developer on 2026-12-23.

![Brook Hollow in the evening](../specs/G3-7c-village.png)

## 1. Play it first
```powershell
.\gradlew.bat :demos:demo-rpg3d:desktop:run
```

| Do | Keys and mouse |
|---|---|
| Walk, look, jump | WASD, mouse, Space |
| Talk, open, pick up | E |
| Strike, block with a shield, dodge | Left button, right button, Shift |
| Eat a stew | R |
| Bag, and from there the quests | Tab |
| Let an hour pass | T |
| Pause: save, load, settings | Esc |

Oswin the miller has lost a lantern, and Hedda in the inn needs herbs. The game goes on from the last save when you
start it again; *New game* is in the pause menu.

## 2. Four files and one line each
The kits do not know each other. Quests cannot see the bag, and a story cannot give a sword. Each has its own file, and
the game joins them:

| What | File | Made with |
|---|---|---|
| What people say | `assets-src/demo-rpg3d/ink/hollow.ink` | Ink, a language for branching stories |
| What there is to do | `quests/hollow.quests.json` | A text editor |
| Who is where, and when | `schedules/*.schedule.json` | A text editor; the places are spawn points in the map |
| What can be owned and worn | `items/items.json`, `items/gear.json` | A text editor |

The files lie in the demo's `core/assets`, apart from the stories, which are compiled into it.

**World flags** hold it together: names that are true or false, such as `lantern.back`. The story sets one, a quest
waits for it, a schedule asks for it, and all are saved with the game. When something shall change the world, look for
the flag first.

The joints are in
[`Story`](../../demos/demo-rpg3d/core/src/main/java/dev/ember3d/demo/rpg/Story.java):
```java
quests = new QuestLog(world, QuestBook.parse(json("quests.hollow"), "quests.hollow"), flags, events)
        .source("item", this::count);                          // "have": "item:herb"
talks.bind("give", args -> give((String) args[0], number(args[1])))
        .bind("quest", args -> quests.state((String) args[0]).name())
        .bind("startQuest", args -> quests.start((String) args[0]));
events.on(Interacted.class, i -> use(i.target()));             // talks to people, opens chests
```

## 3. Add a person
Vera, a peddler, has walked all night. She stands at the well, sits in the inn in the evening, and pays for a stew.

**Do not run `make_village.py` afterwards:** it writes the village's map, schedules and prefabs anew, without her.

**What she says.** Put this into `hollow.ink`, before `=== child ===`:
```ink
=== peddler ===
{ quest("vera") == "DONE":
    Vera: I can feel my feet again. The arrows are yours, I only sell them. #leave
    -> END
}
{ quest("vera") == "UNKNOWN":
    ~ startQuest("vera")
}
Vera: I walked all night. Is there anything warm to eat in this village?
+ {count("stew") > 0} [Have my stew.]
    ~ take("stew", 1)
    ~ setFlag("vera.fed", true)
    Vera: You are an angel. #anim:Cheer
+ [I will look around.]
    Vera: Please do. #leave
- -> END
```
The knot goes from the end back to the beginning: first what is over, then what has begun, then the rest. The choice
with the stew is only offered to who has one.

`hollow.de.ink` needs a knot of the same name, with the texts in German. Then compile both. This needs `inklecate`
([how to set it up](editor/people.md#write-a-story)):
```powershell
.\gradlew.bat -q :demos:demo-rpg3d:core:compileInk
```

**What there is to do.** In `quests/hollow.quests.json`, before the quest `herbs`:
```json
{ "id": "vera", "title": "quest.vera", "rewards": { "arrow": 10 }, "stages": [
  { "id": "feed", "text": "quest.vera.feed", "objectives": [
    { "id": "fed", "text": "quest.vera.feed.fed", "flag": "vera.fed", "place": "well" } ] } ] },
```
Add the three texts to `strings/en.json`, and to `de.json` in German:
```json
"quest.vera": "A Cold Night",
"quest.vera.feed": "Vera has walked all night, and nobody has fed her.",
"quest.vera.feed.fed": "Give Vera a stew",
```

**Her day.** Make `schedules/peddler.schedule.json`:
```json
{ "version": 1, "id": "peddler", "day": [
  { "from": "07:00", "place": "well" },
  { "from": "19:00", "place": "inn-seat", "clip": "Sit_Chair_Idle" },
  { "from": "23:00", "by": "door-smith" } ] }
```
and name it in `manifest.json`, beside the others:
```json
{"id": "schedule.peddler", "path": "schedules/peddler.schedule.json", "type": "json", "group": "global"},
```
From 23:00 she is indoors: `by` without a `place` is a door she goes through until the next entry.

**Put her into the map.**
```powershell
.\gradlew.bat editor "-Pgame=demo-rpg3d"
```
1. Open `hollow`, choose `farmer` and press **Shift + D**. Name the copy `peddler` and move it to the well.
2. In the Object panel set `Schedule.id` to `peddler`, `Talker.knot` to `peddler` and `Talker.name` to `Vera`.
3. Look into the **Map** panel. It names a knot, place or schedule that does not exist.
4. Save, and press **F5**.

![Vera at the well](../specs/G3-7c-vera.png)

She wears the farmer's clothes until she gets a prefab of her own. No line of Java was needed: the quest starts, the
marker points to the well, the arrows come into the bag, and all of it is saved.

> **The demo's tests object now,** and rightly: `VillageTest` and `QuestRunTest` count eight people, and `StoryTest` has
> a list of the knots that it walks through. Change the numbers, and add `peddler` to the list. `StoryTest` then finds a
> line that nobody can ever hear.

## 4. Conversations on the screen
`Talks` runs the story, `TalkView` shows it, and `TalkCamera` looks at whoever speaks:
```java
context.events().on(Interacted.class, i -> talks.start(i.actor(), i.target()));
new TalkView(ui(), talks, context.events());
TalkCamera shots = new TalkCamera(world(), talks, context.renderer().camera(), context.time(), probe)
        .free(() -> camera.enabled = false, () -> camera.enabled = true);
world().addSystem(shots);                    // after the game's camera system
```
- **The keys belong to the input context `ui`.** Push it when a conversation or a menu opens and pop it afterwards, or
  choices cannot be chosen.
- **`Busy`** is on both while they talk. Systems of your own should leave such people alone.
- **Someone behind a counter** needs a longer `Interactable.range`. Hedda has 3.2 m, the others 2.4 m.

Tags for shots and clips, and other languages: [People to talk to](editor/people.md).

## 5. Quests that remember
A stage ends by itself when its objectives are met. Three kinds cover most of them: `have` asks the game, `flag` waits
for a flag, `count` waits to be told:
```java
quests.tell("bones", 1);        // whenever one has fallen
```
**Two ends** are one stage with a `choice`. The lantern's second stage waits for the flag `lantern.back`; the other end
is only reached when the story says `advance("lantern", "keep")`.

**People notice** when their knots and days ask for the same flags. After the lantern quest several people say something
else, and the miller spends his noon on the square: one more entry with `"if": "lantern.back"`. See
[Quests](editor/quests.md) and [People with a day](editor/schedules.md).

## 6. Things in the hand
`gear.json` says where an item goes, what it changes and how it looks:
```json
{ "item": "sword", "slot": "hand", "stats": [ { "attribute": "damage", "add": 4 } ],
  "prefab": "prefab.held-sword", "bone": "handslot.r" }
```
`EquipmentSystem.equip` takes it from the bag, changes the stats and hangs the prefab on the bone. An item with
`"also": ["off-hand"]` needs both hands.

**In the bag's screen** `gear.compare(player, item, "damage")` says what the value would be. Ask
`stats.preview(...)` for the value now as well: `stats.value(...)` only follows when the game goes on, and it stands
still behind a screen.

`BoneAttachment` works without equipment too. Hats, aprons and tools make eight people out of one figure.

## 7. Close combat
![The Warden and its bones](../specs/G3-7c-crypt.png)

There is no kit for swords yet; the demo's
[`FightSystem`](../../demos/demo-rpg3d/core/src/main/java/dev/ember3d/demo/rpg/FightSystem.java) is made to be copied.
**The clip says when a blow hurts.** Its events are in `animations/dummy.clips.json`, from 0 to 1:
```json
"1H_Melee_Attack_Slice_Diagonal": {
  "events": [ { "at": 0.35, "name": "swing" }, { "at": 0.6, "name": "swung" } ] }
```
At `swing` a `Hitbox` before the fighter becomes active, at `swung` it stops. It hurts each target once until
`restart()`.

- **Dodge:** `Health.invulnerableLeft` for as long as the roll takes.
- **Shield:** `Health.damageMultiplier` is 0, unless somebody strikes from behind.
- **Armour** takes something off each blow, but never all of it.
- **A fair fight:** only two strike at once; the others wait their turn. The Warden's blows cannot be stopped by
  hitting him, so one has to dodge.

Change `damage`, `rest`, `reach` and `clipSpeed` of `Fighter` in an enemy's prefab, and `Health.max`.

## 8. Saving, and doors between maps
One tree holds everything. Each part writes its own branch:
```java
SaveData out = new SaveData();
out.set("map", map);
clock.save(out.child("clock"));
flags.save(out.child("flags"));
quests.save(out.child("quests"));
talks.save(out.child("talks"));
context.saves().save(0, new SlotMeta(map, 0f, ""), out);
```
- **Where people are is not saved.** It follows from the hour and the flags: load both, then call
  `schedules.settle()`.
- **A door hands the same tree** to the next map's scene, without the player's place, and the game is saved there.
- **Chests, herbs and fallen enemies** are flags: `used.<map>.<name>`, `fell.<map>.<name>`. So names have to stay.
- **Test it:** `SaveAnywhereTest` saves twelve times along the quest, and a script finishes the game from each.

## 9. Let a script play it
```powershell
.\gradlew.bat :demos:demo-rpg3d:desktop:run "-Drun=quest"
```
`quest` plays the lantern quest to its end, which takes some minutes; `"-Dspeed=4"` makes it faster. `walk`, `talk`,
`fight` and `day` take half a minute each. All write their frame times to the log.

**Without a window it takes seconds.** The class `Place` holds a map with its people, story and fights, and knows
nothing of pictures, so a test plays the real game:
```powershell
.\gradlew.bat :demos:demo-rpg3d:core:test
```
Make this cut early in your own game: a story with choices has more ways through it than one can try by hand.

For a phone that is attached and unlocked:
```powershell
.\gradlew.bat :demos:demo-rpg3d:android:assembleDebug
```
```powershell
bash tools/dev-scripts/phone-rpg.sh fight
```

## 10. If something does not work

| What you see | Why |
|---|---|
| Nobody answers to E | No `Interactable`, or too far away; `Talks` needs `start` when `Interacted` comes |
| A new line is not said | The story was not compiled, or the line is behind a condition: `StoryTest` names it |
| Choices cannot be chosen | The input context `ui` was not pushed |
| Somebody is not there | They are away: is there a spawn point with the tag of `place`, in this map? |
| Somebody never arrives | Nobody can walk there: bake the navmesh again; a gap needs 2.4 m |
| A quest does not go on | An objective's flag has another name, or the game never calls `tell` |
| Blows do not hurt | The clip has no events, both have the same `Team`, or there is no `Hurtbox` |
| A gate is open and still stops you | Its body is `STATIC`. A thing that the game moves needs `KINEMATIC` |

## 11. Known limits
- **Fighting is simple:** no combos and no aiming at one enemy. The balance was only tried by a script.
- **No experience and levels.** Better things are the only way to get stronger.
- **Quests and schedules have no panel** in the editor; it only checks their files.
- **The Warden's fight has little to spare on the test phone:** it holds 60 frames a second, but with more enemies at
  once it may not.
