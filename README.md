# Ember 3D

## Run a demo on Windows

The launch scripts in the repository root default to `demo-viewer` and also support `demo-empty`, `demo-shaders`
and `demo-arena` (the Phase 2 exit demo). They build the selected demo as needed.

Prerequisites:
- JDK and Android SDK configured for this project.
- For Android, `adb` and (for the emulator script) `emulator` on `PATH`, or the SDK configured with
  `ANDROID_HOME` or `ANDROID_SDK_ROOT`.
- For the emulator, an AVD named `ember-api23` using an API 23 x86_64 image.
- For a phone, USB debugging enabled and the device authorized in `adb devices`.

Examples from the repository root:

```bat
run-editor.bat
run-editor.bat demo-editor
run-desktop.bat
run-desktop.bat demo-empty
run-emulator.bat demo-shaders
run-desktop.bat demo-arena
run-phone.bat demo-viewer
run-phone.bat demo-viewer R58M123456A
```

`run-editor.bat` starts the Ember3D editor, with the name of a game or demo that one opened at once.
`run-emulator.bat` starts `ember-api23` with host GPU rendering and GLES 3 support, then installs and opens the demo.
`run-phone.bat` installs and opens the demo on the only connected phone, or on the specified adb serial when more
than one device is connected.
