# F3-172 — Disk space: old build files are cleaned

- Status: Ordered by the developer on 2026-12-26 (cleaning when the editor closes, or a button) to be built without waiting for
  approval; implemented 2026-12-26, not reviewed yet
- Phase: 7, later
- Module / package: `ember-editor`
- Tasks: I3-1261
- Requirements: ED-304 to ED-306

## What takes the space (measured 2026-12-26)
The build folders held 3.0 GB, and the editor's own files next to nothing. Nearly all of it comes from Android builds of the demos:
| What | Size |
|---|---|
| Steps of Android builds (`android/build/intermediates`) | 1.4 GB |
| Built phone apps (`android/build/outputs/apk`) | 674 MB |
| Reports and pictures of checks | 254 MB |
| Logs | 6 MB |
| Pictures of the asset browser | 0.2 MB |

## Scope
1. **The panel *Disk space*** (menu *Window*): each kind with its size and what it costs to lose it. Tick, and press *Clean*.
2. **When the editor closes,** what was not written for 3 days is removed, after the window is gone and for 20 seconds at most. The days
   can be changed and the cleaning switched off. Phone apps never go by themselves.
3. **Never touched:** sources, assets, maps, recovery copies, exports, `outputs/mapping` (needed to read crashes of a published app), and the
   classes and jars that the editor and the games run from. No link is followed, and nothing outside this repository is removed.

## Non-goals
Gradle's own folder (`~/.gradle`, 2.9 GB): it is shared with other projects and holds the downloaded libraries.

## Acceptance criteria
| # | Criterion | How |
|---|---|---|
| 1 | Only the kinds above are found and removed; everything else stays | `DiskSpaceTest`, in a repository made for it |
| 2 | A path outside a build or logs folder is refused | `DiskSpaceTest` |
| 3 | By itself only old files go, never an app; a build of today stays whole | `DiskSpaceTest` |
| 4 | The panel shows the sizes | `runChecks -Ppart=look` |

## Implementation notes (2026-12-26)
`DiskSpace` looks and removes, `DiskPanel` shows. No cleaning of the real repository was run by the checks: that is left to the developer.
