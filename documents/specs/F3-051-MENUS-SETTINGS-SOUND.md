# F3-051 — Menus, settings and sound mix

- Status: Implemented (2026-12-15; the music awaits the developer's ear); approved (2026-12-15, under the developer's approval for the session: "dont stop for my approval proceed
  with default approval for this session"); outline 2026-12-15, expanded when I3-580 started
- Phase: 4
- Module / package: `games/ember-shooter`
- Depends on: F3-044 (the game module), F3-031 (`ember.ui`), F3-049 and F3-050 (the Warden, the run), the engine's
  audio and settings, GD3-001 ("Menus, settings and sound")
- Task: I3-580

## Goal
Give the game the screens and sound a player expects, usable with mouse, gamepad and touch, and music that follows
play.

## Scope
- **Pause menu:** Resume, Settings, Quit to title. The game saves when it opens, and on quitting.
- **Title:** gains Settings.
- **Settings**, three short pages, so that each fits a phone without scrolling:
  - Sound: Volume, Music, Effects, each 0 to 100 (0 is mute);
  - Controls: Aim help on or off, Change keys (`RebindMenu`), and on touch devices Touch controls
    (`TouchLayoutEditor`, which also sets size and opacity);
  - Graphics: Shadows off, low or high; the debug overlay in dev builds.

  Changes apply at once and are written when the settings close. They are shared by all slots.
- **Music:** four loops: title, exploring, fight, the Warden, crossfaded.
- **Effects:** pickup, upgrade, room cleared, and the Warden's phase change, which is the loudest.
- **Assets:** the music and effects are made by a script in this repository (`assets-src/audio/shooter_sounds.py`), so
  nothing is downloaded and no licence applies.

## Non-goals
- Other languages. The game's text is English in code for now; moving it to string tables is a task of its own.
- A UI volume category (the engine has master, music and effects).
- A render scale (an engine task, if I3-590 needs it).

## User-facing behaviour
Esc, P, the pad's Start or the II button opens the pause menu; Esc, P or Resume closes it. Entering a fight crossfades
to the fight music in 0.6 s, and winning fades back to exploring in 2.5 s.

## API sketch (game code, package-private)
```java
final class GameSettings {                                  // game.shadows, game.aimHelp in the settings store
    int shadows; boolean aimHelp;                           // shadows 0 off, 1 low (512), 2 high (the tier's size)
    static GameSettings read(SaveData store); void write(SaveData store);
    void apply(Lighting lighting); void apply(TwinStickControl stick);
}
final class SettingsMenu {
    record Parts(Ui ui, Input input, Audio audio, SaveData store, boolean touch, DebugOverlay debug) { }
    static SettingsMenu open(Parts parts, Runnable changed, Runnable closed);
    static void open(EngineContext context, Ui ui, Runnable changed, Runnable closed);
}
final class RunMusic {
    static String track(boolean fighting, boolean warden);
    void update(Audio audio, boolean fighting, boolean warden);
}
```

## API review
Everything uses engine API that exists: `MenuList` values, `saveSettings()` for volumes, bindings and the touch layout,
`Lighting`, `playMusic` with a fade. No engine change.

## Data model
`settings.json` gains `game.shadows` (0 to 2, default 2) and `game.aimHelp` (default true). Values out of range take
the default.

## Dependencies
`ember.ui`, `ember.audio`, `ember.save`, `ember.input`, `kit.character`. No new library. ffmpeg is needed only to make
the music again.

## Lifecycle/resource ownership
The sounds are in the manifest's global group. A settings menu removes its panel when it closes.

## Error handling
As the engine's settings: a bad stored value is skipped.

## Performance considerations
Switching shadows compiles shaders once, in the menu. The run applies the settings before it warms the materials.
Music is streamed. The four tracks are about 0.6 MB together.

## Worked example
Pause, Settings, Graphics, Shadows: "Shadows: high" becomes "Shadows: low", then "off", and the shadows behind the
menu are gone.

## Acceptance criteria
1. The pause menu opens and closes with the pause action, the back action and Resume, and Quit to title saves.
2. Settings opens from the title and from pause, and returns to where it was opened.
3. Volumes, aim help, shadows, keys and the touch layout apply at once and survive a restart.
4. The music is `title` on the title, `explore` in the run, `fight` in a fight and `boss` while the Warden fights.
5. Every screen can be used with keys alone (`MenuList`), and fits the phone's screen.
6. On the phone: pause, the settings pages and the touch editor (screenshots).

## Tests
`SettingsMenuTest` (2, 3 and 5, with a headless stage), `RunMusicTest` (4), `ShooterGameTest` (the manifest's sounds
exist). Criterion 1 is checked in the running game.

## Risks/open questions
1. How the music sounds has to be judged by the developer; only its levels and lengths are measured.

Outline questions answered: the music is generated instead of downloaded; graphics has shadows only; Settings opens
from pause during a fight.

## Implementation notes (2026-12-15)
**What was built**
- `GameSettings`, `SettingsMenu`, `RunMusic`; the pause menu in `RunScene`; Settings on the title.
- `assets-src/audio/shooter_sounds.py`: the loops (title 25.3 s, explore 41.7 s, fight 29.1 s, boss 26.7 s) and the
  four new effects. The fight and Warden loops are written at higher peaks than the two calm ones.
- `input.json`: a `ui` context (`ui_nav`, `ui_confirm`, `ui_back`), pushed while a menu is open. Android's back button
  now pauses and goes back.

**Found while building**
- The game's bindings had no `ui` actions, so none of its menus (the title since F3-044, the upgrade choice since
  F3-048) answered keys or a gamepad, only mouse and touch. The demos' bindings have none either; not changed here.

**Checks run (2026-12-15)**
- `SettingsMenuTest` (5 tests, driven with the game's real bindings) and `RunMusicTest` (1 test).
- `gradlew -q check :games:ember-shooter:android:assembleDebug --continue` exited 0 (64 tests in the game module, 0
  failures).
- The phone (debug build): the pause menu, every settings page, the keys screen, dragging and resetting a touch control,
  quitting to the title, and the back button (`F3-051-phone-pause.png`, `F3-051-phone-touch.png`). Shadows switch off
  behind the menu. 60 FPS in the menus. The phone's audio service reports the game's music player as started.

**Not checked:** how the music and effects sound (no one has listened yet), a real gamepad, and rebinding a key on the
phone.

**Notes**
- The keys screen shows "Fire: -" for the keyboard, because the mouse button is not a key; a key can be added there.
- After keyboard or gamepad use the engine hides the touch controls, and the touch editor then shows none until the
  screen is touched in play.

**Deviations:** none.
