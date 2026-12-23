# F3-137 — `demo-rpg3d`: a village, a crypt, a quest

- Status: Draft 2026-12-23, at template depth, for the developer's review ("Write 7c specs")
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
