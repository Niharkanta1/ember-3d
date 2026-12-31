# Development scripts

Scripts for measuring demos and spikes on desktop, the API 23 emulator and a phone, and for reading screenshots
cheaply. Used during development and by coding agents; not part of any build or game. The user-facing launch
scripts are `run-desktop.bat`, `run-emulator.bat` and `run-phone.bat` at the repository root (F3-034).

| Script | What it does |
|---|---|
| `run-desktop.sh` | Runs a desktop module's dev build, waits for its window, screenshots it and closes it |
| `run-android.sh` | Installs a debug APK on the phone (`$ANDROID_SERIAL` or a serial) or a fresh `ember-api23` emulator, starts it, screenshots it |
| `desktop-budgets.sh` | Plays the scripted runs of `demo-tps` or `demo-fps-hd` in a window on this PC, by default at 2560x1440 and `HIGH`, and prints the times of frames, processor and graphics card |
| `phone-budgets.sh` | Plays `demo-editor`'s three levels on a phone by a script and holds the times at which pictures reached the display against F3-117's limits (`phone_budgets.py` does the sums) |
| `phone-fps.sh` | The same for `demo-fps`: one scripted run, `range`, `fight` (default) or `walk`, against F3-131's limits |
| `phone-rpg.sh` | The same for `demo-rpg3d`: `walk`, `talk`, `fight` (default), `day`, or `quest`, which plays the main quest to its end and says how long each door took |
| `phone-world.sh` | Walks through `demo-world` on a phone, three times 15 rooms by default, and holds the pictures on the display against F3-176's limits (`phone_world.py` does the sums) |
| `phone-racing.sh` | The same for `demo-racing`: `harbour` or `pass`, three laps with six cars, or `crowd` (default), the start |
| `phone-coop.sh` | The same for `demo-coop`, in its release build: `measure-2` (default), two scripted people and 30 enemies in one picture, `split-2`, or `play-2`, a whole game |
| `phone-wilds.sh` | The same for `demo-wilds`, in its release build, with what loading costs and the memory: `drive` (default), twice round the road, `walk`, to all beacons, or `far`, to and fro over the same edges |
| `phone-strategy.sh` | The same for `demo-strategy`, in its release build: `crowd` (default), 200 units at war, `match`, a whole match, or `build`, a script that uses only touches |
| `phone-sim.sh` | The same for `demo-sim`, in its release build: `village` (default), 60 people and 60 buildings, saved meanwhile, `speed`, the same three times as fast, or `season`, a script that builds from the start to the first summer |
| `phone-mood.sh` | Measures on a phone what each part of the dark mood costs (F3-167, step 1), with spike S3-14 in its release build |
| `phone-mood-engine.sh` | The finished parts of the dark mood on a phone (F3-167): what each costs, each at the display's pace (`-1`), or all of them for some minutes against the budget |
| `unit_levels.py` | In Blender without a window: makes the whole, middle and far model of an animated unit for `DetailLevels` (F3-143) |
| `capture-window.ps1` | Screenshots a window by title (works behind other windows) and closes it unless `-KeepOpen` |
| `make_window_masks.py` | Writes the two see-through window masks into `ember-core`'s resources (F3-081) |
| `crop.ps1` | Cuts rectangles from a screenshot into one small image (for example the debug overlay and the caption's last lines) |

Run the `.sh` scripts from Git Bash. The Android SDK comes from `ANDROID_HOME` or `local.properties`. Phones show
no app lines in logcat, so results are read from the on-screen caption: crop it first, for example
`powershell -File tools/dev-scripts/crop.ps1 -In shot.png -Out numbers.png -Regions "0,0,1200,230;0,-150,2300,150"`.
