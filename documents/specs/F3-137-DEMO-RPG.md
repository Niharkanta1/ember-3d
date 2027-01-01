# F3-137 — `demo-rpg3d`: a village, a crypt, a quest

- Status: Implemented 2026-12-23 on the desktop and on the phone. Approved 2026-12-23 with its defaults
  ("Approve, start")
- Phase: 7c
- Module / package: `demos/demo-rpg3d`
- Depends on: F3-132 to F3-136, F3-109 and F3-111 (tiles, dungeons), F3-113 (terrain), F3-117 (level scenes), F3-126
  (exits), F3-083 (graphics levels)
- Tasks: I3-1400

## Goal
The exit gate's demo: half an hour of a small role-playing game in third person that uses every part of the phase
together, on desktop and phone.

## Scope
- **Brook Hollow,** a village on a small terrain: five houses, a forge, an inn one can walk into, a mill, a well. Eight
  people with names, a schedule and something to say. Day and night.
- **The crypt** below the hill: a dungeon from the dungeon builder with a fixed seed, three kinds of enemies, chests, a
  locked door and one strong enemy at the end. One goes there and back by map exits.
- **The quest "The Miller's Lantern":** asked for by the miller, found in the crypt, with two ends: give it back or
  keep it. The village speaks and behaves differently afterwards. A second, small quest: herbs for the innkeeper.
- **Fighting** with sword, axe and bow: swings are `Hitbox`es switched by the clips' events, arrows are `Weapon`
  projectiles, both there already. Dodge, and a block with a shield.
- **Screens:** bag with equipment and comparison, quest log with a marker for the followed quest, trade with the smith,
  pause and settings. They belong to the demo and are made to be copied.
- **Saving:** one slot, by hand and when changing the map: place, hour, items, equipment, quests, stories, chests.
- **Two languages,** English and German, for all texts and the story.
- **Models:** KayKit's figure (CC0, in the repository) with hats, hair, aprons and tools made by script on its bones,
  so that people can be told apart. Houses and things by script as in the other demos. No Synty.
- **Runs** `--run walk|talk|fight|day` with frame times, and a phone script beside the others.

## Non-goals
Levels and experience, magic, companions, a big world, voices, choosing or making one's own figure.

## Budgets
60 frames a second on the phone at *Medium*: median 16.7 ms and at most 1% over 20 ms by display times, in the village
at noon with all eight outside, and in the crypt's largest fight. From the village into the crypt: at most
4 s on the phone.

## Acceptance criteria
1. A script plays the main quest to both ends on the desktop, and to one on the phone.
2. Saved at ten places of the way and loaded, the script finishes from each.
3. After the quest, at least three people say something else, and one spends the day elsewhere.
4. Village and crypt open in the editor without problems, and F5 plays each.
5. Every line of the story can be reached: a test walks all choices of all knots in both languages.
6. The budgets, or the misses written down.

## Tests
`QuestRunTest` (1, headless), `SaveAnywhereTest` (2), `VillageTest` (3), `StoryTest` (5), editor check part `rpg` (4),
the runs (6).

## Risks
- **The largest demo so far.** If it does not fit one session, it is made in this order, each part playable: village and
  schedules, quest and conversations, crypt and fighting, screens and saving, languages and phone.
- **Phone:** `demo-fps` uses 14 of 16.7 ms already, and a village has more figures. Far people get fewer animation
  steps; a second measure is fewer outlines.
- **Fighting by hand-made code:** if three games need the same, it becomes a feature of `kit.combat` with its own spec.

## Questions
1. Is a sword fight written in the demo enough, or do you want close combat (combos, block, stagger) as a kit feature
   now? Default: in the demo; the roadmap does not name it.
2. No experience and levels: right? Default: yes, equipment is the only way to get stronger.

## Implementation notes (I3-1400, 2026-12-23)
- **How it is made:** `make_village.py` and `make_crypt.py` write everything but the stories, items, quests and texts;
  the first one's head lists the steps. The crypt comes from the editor's dungeon builder with seed 5
  (`runChecks -Ppart=make-rpg`): nine rooms, fifteen of the bones and the Warden, two chests. The script then adds what
  only this story has: the way out, the lantern, and what is in the chests.
- **Stories** are in `assets-src/demo-rpg3d/ink`, compiled with `:demos:demo-rpg3d:core:compileInk`.
- **A schedule's entry may be a door alone** (`by` without `place`): indoors. Added to `DayPlan` and its guide page.
- **Fighting is the demo's own** (question 1): `Fighter` says how somebody strikes, `FightSystem` switches a `Hitbox`
  by the events `swing` and `swung` of `dummy.clips.json` (`release` for the bow), `Foes` are the brains, of which two
  strike at once. The shield is `Health.damageMultiplier` 0 while whoever strikes is in front. Armour takes from each
  blow, but never all of it.
- **`Place` has no picture:** the map, its people, story and fights run without a window, so the tests play the game
  itself. `Pilot` walks, talks and fights for the tests and for the runs alike. Without a window no animation runs, so
  the tests' `ClipEvents` tells the clips' events in their time.
- **The game stands still behind a screen,** so what is put on there counts at once only through `Stats.preview`;
  `Stats.value` follows when the game goes on.
- **Saving:** by hand in the pause menu, and at each door. The game goes on from the save when it is started; a damaged
  one falls back to the backup. Enemies that fell stay away; the others stand at their places again. Who falls wakes up
  in the village with all they had; this is not saved by itself.
- **A thing moved by the game needs a `KINEMATIC` body.** The gate's was `STATIC` and stayed where it was.
- **One run more than planned,** `quest`: the main quest from the first word to the end in the real game, with the time
  each door takes.

**Measured on the desktop** (180 Hz display, *High*, 30 s each):

| Run | Median | 99% below | Over 20 ms | Own work, median |
|---|---|---|---|---|
| `walk`, at noon, all eight out | 5.6 ms | 5.8 ms | 0% | 0.4 ms |
| `fight`, the Warden and three more | 5.6 ms | 5.9 ms | 0% | 0.6 ms |
| `talk` | 5.6 ms | 5.8 ms | 0.02% (one of 28.1 ms) | 0.4 ms |
| `day`, in half a minute | 5.6 ms | 6.0 ms | 0% | 0.5 ms |

From the village into the crypt: 0.4 s after the door, in a run at four times the speed.

**Criteria:** 1 on the desktop: both ends without a window (`QuestRunTest`), giving it back in the real game too
(`--run quest`). 2: twelve saves (`SaveAnywhereTest`). 3: `QuestRunTest`. 4: editor check part `rpg`. 5: `StoryTest`.
**On the phone** (RMX3461, the graphics level it chose itself, 2026-12-23), 30 s each, by display times; the limits
are 16.7 ms and 1%:

| Run | Median | Over 20 ms | Longest | Own work, median |
|---|---|---|---|---|
| `walk` | 16.7 ms | 0.00% | 17.5 ms | 14.3 ms |
| `fight` | 16.7 ms | 0.84% | 33.6 ms | 14.7 ms |
| `talk` | 16.7 ms | 0.06% | 49.9 ms | 14.4 ms |
| `quest` | 16.7 ms | 0.06% | 33.7 ms | 14.2 ms |

Doors: 1.4 s into the crypt, 3.5 s back into the village. The first start took 6.5 s to the village. The quest was
played to the end where the miller gets his lantern (criterion 1). **All budgets are met (criterion 6);** the fight has
little to spare. Conversations, choices and the smith's wares were seen on the phone's screen, played by the script,
not with a finger.

**Two mistakes in the runs, not in the game:** `talk` asked the guard and the baker for a choice they do not have, and
stopped there; and it skipped every line in one frame, so that it measured walking. Lines now stay 1.5 s, and both
tables have the new numbers for `talk`. `phone-fps.sh` could take a game that had just finished for one that stopped.

**Seen on the phone:** the engine's touch buttons had nearly black labels, hard to read in the crypt,
and "Jump" was wider than its button; both mended the same day (`TouchControlsOverlay`). Left as it is: somebody who
stands between the camera and the two who talk hides them.

**Checked:** 3,181 tests, 0 failed, 6 skipped; the module and release checks; five Android debug builds; the editor's window
checks and the part `rpg`. The window checks failed once from the moment their window no longer got the keys, and passed
when run again without a change.

**Mended 2027-01-01, not reviewed:** a skeleton that was wounded when the game was saved had its whole health again
after loading, while the player had not. Its health is now kept with the flags (`FightTest.whoWasWoundedIsSoAfterLoading`).
Where it stood is not kept: it begins at its post.
