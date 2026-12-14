# F3-051 — Menus, settings and sound mix

- Status: Outline (2026-12-15); expanded to template depth when I3-580 starts
- Phase: 4
- Module / package: `games/ember-shooter`; `ember.ui` / `ember.audio` only for gaps found (with their own change
  proposal)
- Depends on: F3-044 (the game module), F3-031 (`ember.ui`: `MenuList`, `ConfirmDialog`, `RebindMenu`,
  `TouchLayoutEditor`), the engine's audio (`Audio.playMusic` with fades, `AudioCategory` volumes) and settings
  storage, GD3-001 ("Menus, settings and sound")
- Task: I3-580

## Goal
Give the game the screens and sound a player expects — title, pause, settings, victory — usable with mouse,
gamepad and touch, and a music and sound mix that follows play.

## Proposed scope
- **Screens:** the title with the three slots (F3-044) and Settings and Quit; pause (Resume, Settings, Quit to
  title); settings; the victory screen (F3-050); the upgrade choice (F3-048) uses the same look.
- **Settings**, kept in the save store's settings:
  - sound: music, effects and UI volume (`AudioCategory`), a mute;
  - controls: `RebindMenu` for keyboard and gamepad; aim snapping on or off (GD3-001);
  - touch: `TouchLayoutEditor` (move and size the sticks and buttons), stick opacity;
  - graphics: shadows on or off, shadow map size, the debug overlay in dev builds;
  - applied at once and on start.
- **Music:** an exploration track and a fight track, crossfaded (`playMusic` with a fade) when a fight starts and
  ends, a boss track for the Warden, silence on the title or a title track.
- **Sound mix:** category volumes, a few key effects louder (player hit, boss phase), limits on repeated effects
  (`setLimit`) so a fight does not clip.
- **Assets:** music and new effects from CC0 sources or made for the game; any new source is asked first and recorded
  in `ART-CREDITS.txt`.

## Owns / uses
- **Owns:** the game's screens and their navigation, its settings and their defaults, its music cues.
- **Uses:** `ember.ui` widgets, the save store's settings, `ember.audio`, the input rebinding and touch layout editor.
- **Used by:** F3-053.

## Non-goals
- Languages beyond English (the UI goes through i18n keys so they can be added).
- Accessibility options beyond volume, rebinding and touch layout (colour-blind palettes later).
- An options screen for every engine setting.

## Open questions
1. Music: which tracks? The repository has none yet; candidates from CC0 libraries are proposed to the developer
   before anything is downloaded.
2. Graphics quality: shadows and shadow map size only (proposed), or a render scale for phones (an engine task, linked
   to F3-052)?
3. Settings menu reachable from pause during a fight: yes (proposed; the game is paused).
