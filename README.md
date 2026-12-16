# TJLauncher

A sleek, remote-first launcher for Android TV and Google TV.

- **Home** – a big clock, then your apps in a vertically scrolling grid with the most
  used first. The focused app's artwork washes softly into the background. Hold OK on
  an app for options (☰ Menu works too, on remotes where the system doesn't claim it).
- **All apps** – every installed app. Add or remove apps from Home, reorder them with
  the arrow keys, open app info or uninstall.
- **Settings** – shortcuts straight to device settings pages (network, remotes, apps,
  power, developer options…). A shortcut only appears if it opens its own page on that
  device; everything else is under "All settings". Plus TJLauncher's own options:
  default launcher, Home order (custom or most used), clock format, usage access and
  "Rebuild Home".

Plain Java, no third-party libraries, minSdk 28 (Android 9), tested on an NVIDIA
SHIELD TV Pro (Android 11).

## Build

Needs a JDK 17 and the Android SDK (`platforms;android-34`, `build-tools;34.0.0`).
No Gradle.

```sh
./build.sh          # -> build/tjlauncher.apk
```

`ANDROID_HOME`, `JAVA_HOME`, `BUILD_TOOLS`, `COMPILE_SDK`, `KEYSTORE` and `KS_PASS`
override the defaults. Without a keystore, a debug key is created in `keystore/`
(git-ignored). Use the same key for every build, or updates won't install over
the old version.

## Install

```sh
adb connect <tv-ip>:5555
adb install -r build/tjlauncher.apk
# Optional: let TJLauncher rank apps by watch time (or allow it in TJLauncher → Settings → Usage access)
adb shell appops set io.lumen.tv GET_USAGE_STATS allow
```

TJLauncher appears as a normal app on the existing home screen.

## Making TJLauncher the launcher (and switching back)

TJLauncher → Settings → **Default launcher**:

- **Use TJLauncher as Home screen** opens Android's confirmation prompt. Nothing changes
  until you approve it.
- **Switch back to …** / **Choose Home app…** opens the system Home-app picker,
  where the original launcher is still listed.

Android doesn't let an app change the default launcher silently, so every
switch goes through the system prompt.

### Home button override

TJLauncher can take the Home button without any computer: TJLauncher → Settings → Default
launcher → **Use Home button override**, then turn on **TJLauncher Home button** in the
device's Accessibility settings. It's an accessibility service that catches the Home
button and covers the stock launcher if it comes to the front. It only checks which app
is in front; it never reads screen content. Turn it off in the same place to undo it.
Other launchers that do the same (Projectivy, for example) are detected and pointed out,
since two of them would fight over the button.

### Keyboard for every app

TJLauncher includes a D-pad keyboard that any app can use (Symfonium, Plex, a browser…)
in place of the TV's keyboard or "type on your phone". TJLauncher → Settings → **Keyboard**, or:

```sh
adb shell ime enable io.lumen.tv/.TJKeyboard
adb shell ime set io.lumen.tv/.TJKeyboard
```

Android can switch back to a built-in keyboard on its own (the SHIELD drifted back to
Gboard). To keep TJLauncher's keyboard for good, turn the other keyboards off. Nothing is
uninstalled; `ime list -s` shows what's on:

```sh
adb shell ime list -s                      # enabled keyboards
adb shell ime disable <id>                 # for each one that isn't io.lumen.tv/.TJKeyboard
```

On a SHIELD that's `com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME`
(Gboard), `com.google.android.leanback.ime/com.google.leanback.ime.LeanbackImeService` and
`com.google.android.tv.remote.service/.ImeBridgeService`; on a Chromecast with Google TV, Gboard
and `com.google.android.tts/com.google.android.apps.speech.tts.googletts.settings.asr.voiceime.VoiceInputMethodService`.
Turning off `ImeBridgeService` also turns off typing from the Google TV phone app. Voice search
on the remote still works.

Undo:

```sh
adb shell ime enable com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME
adb shell ime set com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME
adb shell ime enable com.google.android.tv.remote.service/.ImeBridgeService   # SHIELD: phone typing
```

### Turning the stock launcher off

Some devices send the Home button to their stock launcher whatever the default is:
the stock launcher declares a priority no installed app is allowed to match, so
Android ignores the user's choice. NVIDIA SHIELD (Android TV Home) and Google TV
devices do this. TJLauncher detects it and shows the commands below in Default launcher. On those, the only way to use another launcher is to
disable the stock one over adb. That's reversible:

```sh
# Google TV: the setup wizard's recovery screen must go too, or Home opens a black screen
adb shell pm disable-user --user 0 com.google.android.tungsten.setupwraith
adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
# Android TV:
adb shell pm disable-user --user 0 com.google.android.tvlauncher
# undo:
adb shell pm enable com.google.android.apps.tv.launcherx
adb shell pm enable com.google.android.tungsten.setupwraith
adb shell pm enable com.google.android.tvlauncher
```

Tested on an NVIDIA SHIELD TV Pro (Android 11) and a Chromecast with Google TV (Android 14).
On the Chromecast, adb goes over Wireless debugging: pair once with `adb pair <ip>:<pairing-port>`,
then `adb connect <ip>:<port>` (`adb mdns services` lists both ports).
