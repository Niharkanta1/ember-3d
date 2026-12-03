# F-XXX — Feature Name

- Status: Draft | Ready | Implemented
- Phase:
- Module / package:
- Depends on:
- Tasks:

## Goal
## Scope
## Non-goals
## User-facing behaviour
## API sketch
Key public types and method signatures. Mark public types `@PublicApi`. Show the happy path first.
## API review (`CODING_GUIDELINES.md`, "API design")
Answer each point in one line:
- **Happy path:** the common case in a few lines, with defaults; what is optional.
- **Names:** common 3D vocabulary and the standard verbs (`get`/`set`, `find`/`query`, `create`/`destroy`, `try`).
- **Units and conventions:** Y up, metres, seconds, degrees; anything else stated.
- **Per-frame calls:** which methods are called every frame; confirm no allocation (`out` parameters, no varargs,
  boxing, iterators or capturing lambdas).
- **Cost:** any method that is not constant time, and how its name or Javadoc says so.
- **Internal state:** nothing mutable is handed out that bypasses dirty flags or caches.
- **Misuse:** the most likely mistakes and the error messages they produce.
## Data model
## Dependencies
Engine packages and third-party libraries used (must be in the dependency register).
## Lifecycle/resource ownership
## Error handling
## Performance considerations
Budgets per quality tier where relevant, and the benchmark or allocation test that checks them.
## Worked example
A short code or data example showing typical use.
## Acceptance criteria
## Tests
## Risks/open questions
