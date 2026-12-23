# People to talk to

Somebody in a map to whom the player can talk. What they say is written in **Ink**, a language for branching stories,
with its own free editor, Inky. In the map you only choose the story and the place in it.

**To try it:** open the project `demo-rpg3d` and its map `hollow`, click the smith, and look at **Talker** and
**Interactable** in the Object panel. **F5** plays the map; his forge is right of the square.

![The smith in the Object panel, with Talker and Interactable at the end](img/people-object.png)

![A conversation in the inn](img/people-talk.png)

## Make somebody talk
1. Put the person into the map: a prefab, or any object.
2. In the Object panel, **Add component > Talker**, and choose:

   | Field | Means |
   |---|---|
   | `story` | The compiled story; the field offers the project's stories |
   | `knot` | Where in the story it begins: a knot (`smith`) or a stitch in one (`smith.shop`). The field offers those of the story. Empty: the story goes on from where it stands, once |
   | `name` | The name shown over the text, or a string ID for several languages. Lines of a speaker of this name are theirs |
   | `eyeHeight` | How high its eyes are, metres, for the camera; 0 for the height that the game uses for all |
   | `turns` | They turn to whoever talks to them. Turn it off for a notice board |

3. **Add component > Interactable**, with a `prompt` such as `Talk` and a `range` in metres. Without it only the game's
   code can begin the conversation.
4. **F5**, walk up and press the button.

For somebody who is in several maps, add both to their prefab: the same fields are offered there.

## Warnings
The **Map** panel lists them under *warning(s)*, beside those about [exits](exits.md).

| The warning says | Do this |
|---|---|
| the Talker has no story | Choose `story` |
| the story "..." does not exist | It was renamed or deleted, or has not been compiled: choose another, or compile it |
| "..." is no compiled Ink story | Choose the `.ink.json`, not another JSON file |
| the story "..." has no knot "..." | Choose another `knot`, or write it in the story |
| ... has no Interactable | Add the component, unless your code begins this conversation |

**Take the knot and story warnings seriously:** in the game such a conversation is an error when it begins.

## Write a story
Stories are in `assets-src/<game>/ink`, one `.ink` file each. A person is a knot:

```ink
EXTERNAL flag(name)
EXTERNAL setFlag(name, value)
-> END

=== smith ===
{ flag("lantern.found"):
    Smith: So it was in the crypt after all!
- else:
    Smith: Mind the coals. #leave
}
+ [What do you sell?]  -> shop
+ [Goodbye.]           -> END

= shop
Smith: Swords, mostly.
-> END

=== function flag(name) ===
~ return false
=== function setFlag(name, value) ===
~ return false
```

- **Who speaks:** `Name: text`, or the tag `#speaker:name`. `player` and `other` are the one who began and the one
  spoken to, so several people can share a knot. A line without a speaker is a narrator's.
- **`#shot:close`** on a line asks for a camera shot: `shoulder`, `close`, `both` or `wide`. Without it the first line
  is seen from the side, the others past the listener at the speaker.
- **`#anim:Cheer`** plays a clip of the speaker once.
- **`#leave`** on a line: the player may walk away there with *Back*.
- **`flag` and `setFlag`** read and write the game's world flags. The two functions at the end let the story run in
  Inky; the game puts its own in their place. A game can add more, such as `give(item)`.
- **Other languages:** `village.de.ink` beside `village.ink`, with the same knots. Its asset ID is that of the story
  with the language after it, `ink.village.de`.

**Compile** after a change. This needs the program `inklecate`, which comes with Ink; put its path into
`~/.gradle/gradle.properties` once (`ember.inklecate=C:/tools/inklecate/inklecate.exe`), then:

```powershell
.\gradlew -q :demos:<game>:core:compileInk
```

A mistake in the story stops it with file and line. The result, `assets/ink/<story>.ink.json`, belongs in the
manifest as type `json` and in git: whoever has no `inklecate` uses these files. In a game that runs, the next
conversation uses the new text and still knows what was said before.

## In your game
```java
DialogueKit.register(registry);                                            // with the other components

Talks talks = new Talks(world(), context)                                  // in the scene
        .bind("give", args -> bag.add(items, (String) args[0], 1));
world().addSystem(talks);
new TalkView(context.ui(), talks, context.events());                       // after the scene's other widgets
context.events().on(Interacted.class, i -> talks.start(i.actor(), i.target()));
```

- The keys come from the input context `ui` with `ui_confirm`, `ui_nav` and `ui_back`, which menus use too.
- **The camera:** `TalkCamera`, added after the game's camera system, shows whoever speaks and comes back afterwards:
  ```java
  world().addSystem(new TalkCamera(world(), talks, context.renderer().camera(), context.time(), probe)
          .free(() -> rig.enabled = false, () -> rig.enabled = true));
  ```
  `probe` is the one of the follow camera. Set `eyeHeight` to that of your figures, and leave characters out of
  `probeMask`.
- **The player's name** is shown when the player has a `Talker` with a `name` and no story.
- `talks.save(data)` and `talks.load(data)` keep what was said, for all stories together.
- While they talk both have the component `Busy`: brains, walkers and the player's controls rest. Your own systems can
  ask for it as well.
- Give people an `Intent` if a character controller moves them, or they will not turn to each other.
