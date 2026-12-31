# F3-182 — `demo-coop`: the arena for up to four

- Status: Implemented 2027-01-01, not reviewed; approved by the developer 2026-12-28 with the proposed answers
- Phase: 11, part B
- Module / package: new `demos/demo-coop` (core, desktop, android); rules that prove themselves go to
  `kits/kit-gameplay`
- Depends on: F3-180, F3-181; gains from F3-177 and F3-178
- Tasks: I3-1870

## Goal
A small whole game that shows and checks playing together, and gives the guide its example.

## Scope
1. **Lobby:** *press Start to join*, a colour for each seat, begin when all are ready. One person may play alone.
2. **Play:** three waves in a yard with cover, then a boss, about 8 minutes. More people mean more enemies (question
   1).
3. **Going down:** at no health a figure lies for 20 s; a friend kneels beside it for 3 s and it stands up with a
   third of its health. All down is lost.
4. **Joining and leaving while playing:** who joins comes in beside the others at the next wave; who leaves is taken
   out.
5. **Enemies choose whom to chase:** the nearest who stands, and change only for somebody clearly nearer (2 m).
6. **Things on the floor** (health, ammunition) belong to who takes them. Bullets do not hurt friends.
7. **Camera:** shared, or split, in the settings (F3-181).
8. **Script:** `--players n --auto` lets n scripted people play it through, for tests and phone rounds.

The figures, weapons and enemies are those of `demo-arena` and the kits; the yard is a map from the editor.

## Non-goals
Network play, progress that is saved, characters with different abilities, playing against each other.

## User-facing behaviour
As the scope says. On a phone one person may play by touch and others with gamepads.

## API sketch
No engine API. The one rule that other games will want goes to the kit, with a component and a system as usual:
```java
world.add(hero, new Downed.Rules());          // 20 s, 3 s, a third of the health
world.addSystem(new DownedSystem(world, events));
events.on(WentDown.class, ...); events.on(StoodUp.class, ...);   // e.entity(), e.helper()
```

## API review
- **Happy path:** a component. **Units:** seconds, shares of the health. **Per-frame calls:** none. **Misuse:**
  without a `Health` the entity is named in an error, as other kit systems do.

## Data model
The map `map.yard`, prefabs, the waves as data. Settings: camera and volume. No saves.

## Dependencies
None new. No physics module, so it runs from Android 6 as `demo-arena` does.

## Lifecycle/resource ownership, error handling
As in the other demos.

## Performance considerations
| | Limit |
|---|---|
| Desktop, four people, split in four, 40 enemies | 60 frames a second |
| Phone, two people, shared camera, 30 enemies | at most 2% of frames over 20 ms |

## Worked example
```powershell
.\gradlew.bat :demos:demo-coop:desktop:run --args="--players 2 --auto"
```

## Acceptance criteria
1. The script with 1, 2, 3 and 4 people plays to the end; with nobody helping up, a run can be lost.
2. Two people with two devices play it through by hand (the developer).
3. Joining, leaving and pulling a gamepad during a wave does no harm (tests with made up gamepads).
4. The limits above.

## Tests
`CoopRunTest` (scripts; it asks for an end, not for luck, as F3-175 says), `DownedSystemTest`, `CoopLobbyTest`, the
phone runs.

## Risks and open questions
1. **Question: how much harder with more people?** *Proposed:* enemies × 1, 1.6, 2.2 and 2.8; their strength stays.
2. **Question: a demo of its own, or co-op in `ember-shooter`?** *Proposed:* a demo. The game's rooms, saves and
   locked doors are all made for one, and its own full run by hand is still open.

## Implementation notes (2027-01-01)
**Built**
- `demos/demo-coop`: `CoopGame` has the rules without picture and input, so tests, script and people play the same
  game; `CoopScene` the picture, `Lobby` and `LobbyScene` the seats, `CoopBot` the scripted people, `CoopWaves` reads
  `data/waves.json`, `Yard` reads `map.yard`, an ordinary map that the editor opens.
- **Kit:** `Downed`, `DownedSystem`, `WentDown`, `StoodUp`, and `HelpTooLate` for when the 20 s are over;
  `Senses.steady`, the metres that somebody else must be nearer before an enemy changes whom it is after (0 as before).
- **Engine:** `SplitScreen.setPeople(n)` shows parts for figures that a script plays.
- `tools/dev-scripts/phone-coop.sh`.

**Deviations**
- `new Downed()` instead of `new Downed.Rules()`: it holds the rules and the state, as `Health` does.
- Time does not pass for who lies while somebody helps. Who was not helped in time stands up with the next wave, with
  half the health: nobody has to watch for minutes.
- More people also bring the groups faster, so that a game is about as long for four as for one: 6½ to 7 minutes
  by script, not 8.
- Who joins while nobody else is in comes in at once.
- Choosing the camera and the volume is in the lobby; the camera also with C while playing. They are not saved.

**Measured** (limits in brackets)
| | Median | Over 20 ms | Longest |
|---|---|---|---|
| Desktop, four people in four parts, 40 enemies (60 frames a second) | 5.5 ms | 0% | 7.8 ms |
| Phone, two people, one picture, 30 enemies, *Medium* (2%) | 16.7 ms | 0 of 2,401 pictures | 17.4 ms |
| Phone, two people in two parts, the same (none) | 16.7 ms | 2 of 2,398 | 33.4 ms |

The phone's are display times, 40 s each. The engine's own work was 14.8 ms in the median: there is little room left.

**Checked:** `CoopRunTest` (one to four people to the end; lost with nobody helping; coming and leaving during a wave),
`CoopLobbyTest`, `DownedSystemTest`, `PerceptionSystemTest`; pictures `F3-182-one-picture.jpg` and `F3-182-split.jpg`; lobby
and first wave on the phone by touch. `gradlew -q check assembleDebug --continue`: 3,781 tests, 0 failed, 6 skipped.

**Found by it:** `GroupCameraSystem` warned of several cameras although each had its own seat; fixed.

**Not checked:** criterion 2, two people with two devices (the developer), and real gamepads at all.
