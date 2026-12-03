# ADR3-002: Ember3D starts as a copy of Ember2D's reusable code

- Status: Accepted (the developer's choice, 2026-11-29)
- Date: 2026-11-29

## Context
Both engines share their loop, ECS, events, assets, input, saves, UI and tools. They could share a library or copy
the code.

## Decision
- **The copy:** Ember3D is a separate repository that starts with a copy of Ember2D's engine-generic code.
  - Packages are renamed `dev.ember2d` to `dev.ember3d`.
  - The tests come with the code.
- **Afterwards** the two evolve independently. A fix worth having in both is applied to both by hand.
- **What was copied, what was left out, and why** is in `TRANSFER.md`.

## Alternatives
1. **A shared common library:** no duplication, but Ember2D's structure changes and the two engines need
   coordinated releases.

## Consequences
- **Ember2D is not changed.**
- **Fixes drift:** duplicated code can drift; `TRANSFER.md` lists the shared origin, so a fix can be found in both.
