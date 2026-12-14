# F3-047 — Interaction

- Status: Outline (2026-12-15); expanded to template depth when I3-540 starts
- Phase: 4
- Module / package: `kit-gameplay` (`kit.interaction`, new; ARCHITECTURE.md lists it for Phase 4, depending on
  `kit.common`); `ember.input` touch layout for a context button, if it needs a new kind of button
- Depends on: F3-025 (input actions and the touch layout), F3-031 (`ember.ui`), GD3-001 (Interact: E, X, a context
  button)
- Task: I3-540

## Goal
Let the player use things in the world — a workbench, a weapon rack, a locker, a switch — with one rule for which
thing is in reach, a prompt that says what will happen, and the same action on keyboard, gamepad and touch.

## Proposed scope
- **`Interactable` component:** a prompt text (or i18n key), a range, an optional facing cone, enabled or not, a
  priority; `Interacted(actor, target)` event when used. What it does is the game's (or a kit's: a container opens).
- **`InteractionSystem`:** each frame, for the player, finds the best interactable in range (nearest within the
  facing cone, then priority), keeps it as the focus, and fires `Interacted` when the `interact` action is pressed.
  Focus changes publish `InteractionFocus(actor, target or none)`.
- **Prompt:** a small world-anchored label above the focused interactable ("E  Use workbench"), showing the binding
  for the last used input type (key, gamepad button or the touch button).
- **Touch:** a context button in the touch layout that appears only while something is in focus, labelled with the
  prompt's verb.
- **Hold to interact** (optional per interactable, a duration) for actions that should not happen by accident.

## Owns / uses
- **Owns:** focus selection, the prompt widget, the `interact` action's handling, the context button's visibility.
- **Uses:** input actions and the touch layout, `ember.ui` labels, transforms.
- **Used by:** F3-048 (workbench, weapon rack, weapon pickups), F3-046 (containers), F3-049/F3-050 if needed.

## Non-goals
- Dialogue (Phase 7) and menus opened by interacting (the game opens its own; F3-048's upgrade choice is a game UI).
- Interactions with other non-player actors (an AI opening doors).

## Open questions
1. The context button: `TouchLayout.setVisible(control, visible)` already hides a touch control, so the button is a
   normal touch button for the `interact` action, shown while something is in focus; its label changing with the
   prompt's verb may need a small addition (to check when the task starts).
2. Prompt text: plain text in the prefab or i18n keys only? Proposed: i18n keys with a plain-text fallback, as the
   rest of the UI.
3. Should weapon pickups need an interaction (so the held weapon is not swapped by walking over), while scrap and
   hearts are taken on touch? Proposed: yes (GD3-001: one weapon, swapped by picking up).
