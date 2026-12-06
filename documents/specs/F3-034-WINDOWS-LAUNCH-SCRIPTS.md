# F3-034 — Windows launch scripts

- Status: Implemented (I3-225, 2026-12-06)
- Phase: 1
- Module / package: repository-root development scripts
- Depends on: F3-009 (`demo-empty`), F3-017 (`demo-shaders`), F3-022 (`demo-viewer`)
- Tasks: I3-225

## Goal
Provide three Windows batch scripts to start any of the three completed demos on desktop, the documented Android
emulator, or a connected Android phone.

## Scope
- Add `run-desktop.bat`, `run-emulator.bat` and `run-phone.bat` at the repository root.
- Each script accepts an optional demo name: `demo-empty`, `demo-shaders` or `demo-viewer`. The default is
  `demo-viewer`.
- The desktop script invokes `:demos:<demo>:desktop:run` through `gradlew.bat`.
- The emulator script starts the `ember-api23` AVD with `-gpu host -feature GLESDynamicVersion`, waits until Android
  has booted, builds/installs the selected debug app and launches its Android activity.
- The phone script builds/installs the selected debug app and launches it through `adb`. It accepts an optional
  device serial; without one, exactly one connected Android device must be available.
- All scripts resolve the repository root from their own location, validate arguments and prerequisites, and return a
  non-zero exit code with a useful message when a command fails.
- Document prerequisites and example invocations in the repository-root `README.md`.

## Non-goals
- Release packaging, signing, or publishing.
- Supporting the spikes or future games/demos.
- Installing or configuring the Android SDK, emulator, Java, or Gradle.
- Changing any Gradle project, launcher, package ID or Android activity.

## User-facing behaviour
- Running `run-desktop.bat` starts `demo-viewer` on desktop.
- Running `run-desktop.bat demo-empty` or `run-desktop.bat demo-shaders` starts that demo instead.
- Running `run-emulator.bat [demo]` starts `ember-api23` with the GLES 3-compatible flags, installs the debug build,
  and opens the selected demo after emulator boot.
- Running `run-phone.bat [demo] [serial]` installs and opens the selected demo on a connected phone. If more than one
  device is available and no serial is supplied, the script explains how to pass one rather than choosing a device
  silently.
- A failed Gradle, emulator or `adb` command is reported and stops the script.

## API sketch
These scripts are command-line entry points; there is no Java API.

```text
run-desktop.bat [demo-empty|demo-shaders|demo-viewer]
run-emulator.bat [demo-empty|demo-shaders|demo-viewer]
run-phone.bat [demo-empty|demo-shaders|demo-viewer] [adb-device-serial]
```

The Android package IDs are `dev.ember3d.demo.empty`, `dev.ember3d.demo.shaders` and
`dev.ember3d.demo.viewer`; each launcher activity is `<package>.android.AndroidLauncher`.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** run one root script; all default to `demo-viewer`.
- **Names:** script names state the target platform; demo names match Gradle project names.
- **Units and conventions:** not applicable.
- **Per-frame calls:** not applicable; scripts only run at launch.
- **Cost:** emulator startup and Gradle builds are explicitly long-running setup work.
- **Internal state:** scripts use process-local environment variables only.
- **Misuse:** unsupported demos, missing tools and unavailable/ambiguous devices produce actionable errors.

## Data model
No persistent data is added. Scripts map the three supported Gradle project names to their Android application IDs
and launcher activity names.

## Dependencies
No new libraries. Requires the existing Gradle wrapper, JDK, Android SDK tools (`adb` and `emulator`) available on
`PATH` or beneath `ANDROID_HOME` / `ANDROID_SDK_ROOT`, and the `ember-api23` AVD for the emulator script.

## Lifecycle/resource ownership
- Gradle runs the desktop application or builds/installs the Android debug application.
- The emulator script starts the named AVD and leaves it running after the demo starts.
- The phone script does not start or stop the connected device.

## Error handling
- Validate the demo argument before invoking Gradle.
- Stop immediately when Gradle, `adb`, `emulator` or the boot wait fails; preserve a non-zero exit code.
- The phone script must not choose arbitrarily when multiple devices are connected.

## Performance considerations
No runtime or frame-time impact. Android scripts wait for emulator boot before building/installing or launching.

## Worked example
```bat
run-desktop.bat
run-emulator.bat demo-shaders
run-phone.bat demo-viewer R58M123456A
```

## Acceptance criteria
1. All three scripts exist at the repository root and accept the supported demo names.
2. No-argument use selects `demo-viewer`; unsupported names fail before any Gradle or device command runs.
3. Desktop dispatches to the correct demo's `desktop:run` task.
4. Emulator launch uses `ember-api23`, `-gpu host` and `-feature GLESDynamicVersion`, waits for boot, installs and
   starts the selected Android app.
5. Phone launch installs and starts the selected Android app on the requested serial, or clearly rejects an
   ambiguous device selection.
6. The root README documents prerequisites, defaults, supported demos and examples.

## Tests
- Run each script's argument validation using `cmd.exe` without starting a GUI or device.
- Gradle dry-run validates the desktop run and all three Android install task paths.
- Build all three Android debug APKs and compile the viewer desktop module.
- End-to-end desktop, emulator and phone launches remain manual checks; report unavailable hardware separately, not
  as a passing check.
- Inspect the final diff and confirm the scripts do not modify Gradle or launcher code.

## Risks/open questions
- End-to-end app launches still need a graphical desktop or a running emulator/connected phone for manual verification.
- The emulator script requires an AVD named `ember-api23`, matching the existing guide.
