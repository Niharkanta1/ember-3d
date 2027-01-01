# Export: your game for players

The editor makes a Windows program or an Android app of the open project. Neither has the editor or the developer tools in it.

![The panel after an export](img/export.png)

## A Windows program
1. Open your project and choose *Project > Export...*
2. Press **Export** under *Windows program (.exe)*. Changes are saved first. It takes about a minute; the *Build* panel shows how it
   goes.
3. Press **Start it** to try the game, or **Show the folder**.

You get a folder with `My Game.exe` and a zip file of it. **Send the zip.** Players unpack it and start the .exe; they need no Java.
The .exe alone does not run without the folder round it.

Windows may say that the publisher is unknown. That goes away only with a certificate that you buy. Players choose *More info > Run anyway*.

## An Android app
1. Press **Export** under *Android app (.apk)*. The first time takes a few minutes.
2. Copy the `.apk` to a phone and open it, or send it to testers. The phone asks once whether it may install apps from there.

For the shop press **Export** under *Android bundle*. Google Play wants the `.aab` file, signed with **your own upload key**:
1. Make a key once, in a folder outside the project. Keep the file and the password safe; without them you cannot update your game.
   ```powershell
   keytool -genkeypair -keystore C:/keys/upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Write it into `.gradle/gradle.properties` in your user folder, never into the project:
   ```properties
   ember.signing.storeFile=C:/keys/upload.jks
   ember.signing.storePassword=...
   ember.signing.keyAlias=upload
   ember.signing.keyPassword=...
   ```
3. Export again. The file's name no longer has `test-key` in it.

## Before you publish
| What | Where |
|---|---|
| Name | `"name"` in the game's `project.json`; for phones also `app_name` in `android/src/main/res/values/strings.xml` |
| Version | `version = '1.0.0'` above the line `apply from:` in `desktop/build.gradle` and `android/build.gradle`. Raise it for every update |
| Icon | `icon.png` in the game's folder, square, 512 pixels or more |
| Android ID | `applicationId` in `android/build.gradle`. It can never change once the game is in the shop |

## Where the files are
In `exports/<game>/windows` and `exports/<game>/android`. Git ignores the folder, and *Disk space* never cleans it: delete old exports yourself.
From the command line:
```powershell
./gradlew :games:my-game:desktop:exportDesktop
```
The other two are `:games:my-game:android:exportApk` and `exportBundle`.

## When it does not work
| You see | Do |
|---|---|
| *The project has no android module* | It was made without one; only *Windows program* works |
| *It needs the Android SDK* | Write `sdk.dir=D:/Android/Sdk`, with your folder, into `local.properties` in the repository |
| *Is the game of the last export still running?* | Close it, then export again |
| *jpackage is missing* | `JAVA_HOME` must name a whole JDK 21 |

On macOS and Linux the same button makes a program for that system. Those two were not tried yet.
