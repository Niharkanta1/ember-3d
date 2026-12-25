# F3-173 — Export: a Windows program and an Android app from the editor

- Status: Ordered by the developer on 2026-12-26 to be built without waiting for approval; implemented 2026-12-26, not reviewed yet
- Phase: 7, later
- Module / package: build (`buildSrc`, `gradle/`), `ember-editor`
- Depends on: F3-009 (launchers), F3-054 (icons), F3-102 (Gradle from the editor)
- Tasks: I3-1262
- Requirements: ED-307 to ED-309

## What there was
- **Android:** `assembleRelease` and `bundleRelease` made a shrunk release build, signed with the upload key if one is set. Only from the
  command line, as `android-release.apk` deep in a build folder.
- **Windows:** nothing. The register had foreseen Construo, which downloads JDKs; it was never added.

## Scope
1. **`exportDesktop`,** a task of every desktop module: the game as a program with its own Java. On Windows a folder with `<name>.exe` and
   the same as a zip. Uses `jpackage` of the JDK that builds the game, so there is **no new dependency and no download**.
2. **`exportApk` and `exportBundle`,** tasks of every Android module: the release build under the game's name.
3. All in `exports/<game>/<system>/` of the repository, which git ignores and *Disk space* never cleans.
4. **The panel *Export*** (*Project > Export...*): the three with a button each, what is missing, saving first, the lines of the build in the
   panel *Build*, then where the files are, how large, *Show the folder* and *Start it*, and a warning about the test key.

## Non-goals
An installer (.msi), signing the .exe, a macOS or Linux program made on Windows (`jpackage` cannot), uploading to stores.

## API sketch
```
gradlew :games:my-game:desktop:exportDesktop
gradlew :games:my-game:android:exportApk
gradlew :games:my-game:android:exportBundle
```

## Acceptance criteria
| # | Criterion | How |
|---|---|---|
| 1 | The .exe runs from another folder without Java on the computer's path | run by hand, see below |
| 2 | A release has no dev tools | `verifyReleaseClasspath` runs before each export |
| 3 | The APK installs and runs on a phone | run by hand, see below |
| 4 | The panel makes both, and names what they are, also when nothing changed since the last time | `runChecks -Ppart=export` |
| 5 | What is missing is said before a build starts | `ExportTest` |

## Implementation notes (2026-12-26)
**Measured on this PC and the phone RMX3461 (Android 13)**
| Game | Zip | Folder | APK |
|---|---|---|---|
| Tumble Valley | 59 MB | 112 MB | 20 MB |
| Ember Shooter | 53 MB | | 6.6 MB |
| Demo Physics | 57 MB | 110 MB | 19 MB |

- All three .exe were unpacked into another folder and started without `JAVA_HOME` and with only Windows' own folder on the path. The window was
  there after 1.4 to 1.7 s. The physics demo ran with 201 bodies. All closed without a rest.
- The exported APK of the physics demo was installed, ran, and was removed again.
- About 45 MB of each zip are Java. The list of its parts is fixed in `ExportDesktop.MODULES`; a game that needs another one
  fails with a missing class, and the list grows then.
- The version in the names is Gradle's `version` of the module: that of Ember3D until the game sets its own.
- Windows may warn about an unknown publisher (SmartScreen): the .exe is not signed.
- Two tasks make one export: `packageDesktop` works only if something has changed, `exportDesktop` always says where it is. As one task it
  said nothing the second time, which the editor check found.
