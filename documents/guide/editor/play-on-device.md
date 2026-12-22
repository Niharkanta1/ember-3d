# Playing on a phone or emulator

![A map of the Physics demo on a phone, started from the editor](img/device-phone.png)

One click saves your files, builds the debug app, installs it and starts it with the map you are editing. The scene
stays open meanwhile.

## Once for each phone: allow the computer
1. On the phone: *Settings > About phone*, tap **Build number** seven times. The phone says you are a developer.
   (On some phones it is under *About phone > Version*.)
2. *Settings > System > Developer options*: switch on **USB debugging**. Some makers have a second switch for
   installing over USB; switch that on too.
3. Connect the phone with a cable. It asks whether to allow this computer: tick *Always allow* and accept.

The phone needs Android 10 or newer. An **emulator** needs none of this; start it yourself, the editor does not.

## Play
![The button beside Play with its list of devices](img/device-list.png)

1. Press the **arrow** beside **On device...** in the Scene's toolbar, and choose the phone. The project remembers it,
   and the button has its name from then on.
2. Press the button. It starts the same map as F5 does ([which one](play.md#which-map-f5-plays)).
3. Watch the steps in the **Build** panel: *Build, Install, Start, Running*. **Cancel** stops on the way.
4. Look at the phone. **Stop on device** ends the app there.

![The steps in the Build panel](img/device-steps.png)

| Command, in the list and in the *Game* menu | Does |
|---|---|
| **Play map on device** | The app starts in the map |
| **Play game on device** | The app starts from its first scene |
| **Stop on device** | Ends the app, or cancels what is on the way |

**All open files are saved first**, unlike with F5: the app gets the files on disk. The button's text at the mouse says
how many. The first build of a project can take minutes; after a change to a map it took about ten seconds in Physics.

## The phone's log
What the game writes on the phone comes into the **Log** panel with the phone's name in front. Type the name into the
filter to see only that. Lines of Android itself show only with **All**, but errors always do.

## Good to know
- **Saves on the phone stay.** The new app goes over the old one, and the editor never uninstalls anything.
- It also never starts or wipes an emulator, unlocks a phone or changes its settings.
- The phone plays what it was given. After a change, press the button again; the running app is replaced.
- Closing the project or the editor leaves the app running on the phone; only its log ends.
- These are debug builds: slower than what players get.
- **Your own game** needs an `android` folder, as every new game has, and for maps this in its `AndroidLauncher`:
  ```java
  @Override
  protected Scene mapScene(String map) {
      return new MapScene(map);     // the same as in the GameProject
  }
  ```

## If something does not work
| You see | Reason and remedy |
|---|---|
| There is no **On device** button | The project has no `android` folder |
| "adb was not found" | The Android SDK is looked for in the variable `ANDROID_HOME`, then in `sdk.dir` of `local.properties`. Set one and start the editor again |
| "No phone or running emulator is connected" | Try another cable or USB mode; some cables only charge |
| "Allow USB debugging on the phone" | Unlock the phone and accept the question. The list notices it by itself |
| "It does not answer" | Unlock the phone or plug it in again; an emulator may still be starting |
| "Android ... is too old" | Android 10 is the oldest |
| "not connected" | The phone of the last time is missing; plug it in, or choose another in the list |
| "Not saved: ..." | A file could not be saved, for example because something else changed it: answer the question in the Scene, then press again |
| "... has problems" and a list | Repair the map; the **Map** panel lists them too |
| "The build failed" | The Build panel shows why |
| "signed by another computer" | The app on the phone came from elsewhere. Only you can uninstall it, on the phone; **its saves are lost then** |
| "The device refused" | Allow installing over USB in the developer options, and look for a question on the phone's screen |
| "The device was unplugged" | Plug it in and press again; nothing is tried again by itself |
| The game starts from its beginning, not in the map | The launcher has no `mapScene`; the log says so |
| "The app has ended" right after the start | It crashed or was closed; the red lines above in the Log say more |
