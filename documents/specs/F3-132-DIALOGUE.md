# F3-132 — Conversations written in Ink

- Status: Implemented 2026-12-23; the phone waits for I3-1400. Approved 2026-12-23 with its defaults ("Approve, start")
- Phase: 7c
- Module / package: `kit.dialogue` (new), `kit.common`, `kit.ai`, `tools/asset-tools`, editor
- Depends on: F3-047 (interaction), F3-108 and F3-126 (editor, its checks), Ember2D's `DialogueRunner` (D-017 there)
- Tasks: I3-1350

## Goal
Walk up to somebody, press the button and talk: lines, choices, and consequences in the game. A writer changes the story
in Ink without touching Java.

## Scope
- **`DialogueRunner`,** ported from Ember2D with its tests: one Ink story with lines, speaker, tags, choices, knots,
  variables, bound game functions and saving. No type of blade-ink is in its API.
- **`Talker`** (component): the story, the knot to begin at, and the name shown. Many people can share one story, so
  what one is told, another can know.
- **`Talks`** (system): begins a conversation, holds both people still, turns them to each other, ends it. One at a
  time. It keeps one runner for each story, and saves them all.
- **`Busy`** (component, `kit.common`): who has it is left alone by `BrainSystem` and stands. A conversation sets it.
- **`TalkView`** joins a conversation to the `DialogueBox` there is: text, choices, keys, gamepad and touch.
- **Game functions that are there from the start:** `flag(name)`, `setFlag(name, value)` on `WorldFlags`. Items and
  quests are bound by the game, one line each (F3-134, F3-135).
- **Languages:** `ink.village` is looked up through `Strings.localised`, as other assets are.
- **Building stories:** `.ink` files in `assets-src/<game>/ink` are compiled to `assets/ink/*.ink.json`, which is
  committed. The Gradle task uses `inklecate` at the path of the property `ember.inklecate`; without the property it is
  left out and the committed files are used. A changed file is reloaded while the game runs, at the next conversation.
- **Editor:** `Talker` has a list of stories and of the knots in the one chosen. *Check* warns of a story or knot that
  does not exist, and of a `Talker` that has no `Interactable`. New guide page `editor/people.md`.

## Non-goals
An editor for Ink (Inky is one), recorded voices, conversations of three or more, lines over people's heads, text typed
by the player.

## User-facing behaviour
"Talk" appears near the smith. The smith turns round, the player's controls rest, and the box shows the first line. The
button shows the whole line, then the next. Choices are picked with keys, pad or finger. *Back* does not end a
conversation, unless the story allows it with the tag `#leave`.

## API sketch
```java
@PublicApi public final class Talker { public String story = ""; public String knot = ""; public String name = ""; }
@PublicApi public final class Busy { }                             // kit.common

@PublicApi public final class Talks extends EntitySystem {
    public Talks(World world, Assets assets, EventBus events, Input input);
    public Talks bind(String function, DialogueFunction body);     // for every story
    public DialogueRunner story(String id);
    public boolean start(int actor, int target);                   // false: no Talker, or somebody talks already
    public Talk current();                                         // null: nobody talks
    public void save(SaveData into);  public void load(SaveData from);
}
@PublicApi public final class Talk {
    public int actor(); public int other(); public int speaking(); // the entity whose line it is, or World.NONE
    public String speaker(); public String text(); public String tag(String key);
    public List<String> choices(); public void next(); public void choose(int index); public void end();
}
@PublicApi public record TalkStarted(int actor, int other) {}
@PublicApi public record TalkLine(int speaking, String text) {}
@PublicApi public record TalkEnded(int actor, int other) {}
@PublicApi public final class TalkView { public TalkView(Ui ui, Talks talks, EventBus events); }
```

## API review
- **Happy path:** a `Talker` in the prefab, `world.addSystem(talks)`, `new TalkView(...)`, and
  `events.on(Interacted.class, i -> talks.start(i.actor(), i.target()))`. The kits' packages do not know each other, so
  the game writes that line.
- **Names:** Ink's own words where there are any (story, knot, tag, choice).
- **Per-frame calls:** only the system, no garbage while nobody talks. A new line allocates, once a click.
- **Misuse:** an unknown knot, story or function: an exception that names the story and what it has. An Ink runtime
  error ends the conversation, is logged once with the story and line, and never leaves the player stuck.

## Data model
Component fields as above; no new file format. In saves: each story's state as Ink writes it, under its asset ID. A
state that no longer fits a changed story is dropped with a warning, and the story begins anew.

## Dependencies
**blade-ink 1.2.1** (Apache 2.0, pure Java, 0.4 MB): in the register since the plan, used in Ember2D, and in this
computer's Gradle cache already. It **cannot compile** `.ink` files. For that, `inklecate` (MIT, by Inkle) is needed on
the writer's computer, as Blender is for models; it is no part of the build. It is not on this computer: see question 1.

## Lifecycle
`Talks` belongs to the scene. A person who dies or is taken away during a conversation ends it. The input context
`dialogue` is pushed at the start and popped at the end, also when the scene ends.

## Acceptance criteria
1. A story with a choice, a condition, a tag and a function plays to its end by keys, by gamepad and by touch.
2. While they talk neither walks, and a schedule or patrol goes on from where it was afterwards.
3. Saved in the middle of the story and loaded, a choice made before is remembered.
4. Destroying the other person, changing the scene, or a story error during a conversation gives the controls back.
5. The check finds a wrong knot; a story changed on disk is used by the next conversation.
6. Runs on the phone in the release build (R8).

## Tests
`DialogueRunnerTest` (ported), `TalksTest` (2 to 4), `TalkViewTest` (1), editor check part `people` (5), the demo (6).
The tests use Ember2D's compiled stories, so they do not need `inklecate`.

## Questions
1. **May `inklecate` be downloaded?** Default: yes, when the first story of ours is written (I3-1400), after telling
   you its size. Until then nothing waits for it. The other way is conversations in JSON of our own: no download,
   but no Inky, and a small language to invent and keep.
2. Does the world stand still during a conversation? Default: no, only the two who talk do.

## Implementation notes (I3-1350, 2026-12-23)
- **`Talks`** takes the `EngineContext`; a second constructor without an engine is for tests. The input context it
  pushes is `ui` (a field), not `dialogue`: an action belongs to one context, and `ui_confirm` and `ui_nav` are there.
- **A pushed context only takes the inputs that it binds,** so sticks and the mouse would still move the player.
  `CharacterControlsSystem` and `InteractionSystem` therefore rest for whoever is `Busy`, as brains and walkers do,
  kit-nav's crowd too. The free look of a camera goes on until I3-1360.
- **`Talker.turns`** was added, for notice boards. `DialogueRunner.knots()` was added, for messages and the editor.
- **Speakers** `player` and `other` were added, so that people can share a knot.
- **A saved state that blade-ink still reads but whose place is gone** is no problem: a conversation always begins at
  its knot, and only variables and visit counts are taken over.
- **Building stories** is `CompileInk` in `buildSrc` and `gradle/ink.gradle`, not `tools/asset-tools`, as it is a build
  step. Tried with a stand-in for `inklecate`, as the program is not on this computer.
- **Left for I3-1400,** the first game with conversations: the editor check part `people` in a window with pictures for
  the guide page, and criterion 6, the release build on the phone. blade-ink needed no R8 rules in Ember2D.
- **Checked:** 3,085 tests, 0 failed, 6 skipped; the build logic's 8; the module checks; four Android debug builds; R8 on
  demo-physics, which has the library but no conversation; all editor checks in a window.
