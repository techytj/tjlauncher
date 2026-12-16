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
  default launcher, Home order (custom or most used), clock format, usage access,
  "Rebuild Home" and **Updates**.
- **Updates** – Settings → Updates checks GitHub for a newer release. "Update now"
  downloads it, refuses it unless it matches the release's `SHA256SUMS-<version>.txt`,
  then opens Android's installer to confirm. The first time, Android asks you to allow
  TJLauncher to install apps (Settings → Apps → Special app access → Install unknown apps).

Plain Java, no third-party libraries, minSdk 28 (Android 9), tested on an NVIDIA
SHIELD TV Pro (Android 11) and a Chromecast with Google TV (Android 14).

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

## Release

```sh
tools/release.sh    # builds 0.1.<commit count>, signs it, publishes the APK + SHA256SUMS
```

Release builds are signed with the key in `~/opencode/tjlauncher-android-signing/`
(outside the repo). Every release must use that same key, or Settings → Updates can't
install over the copy on the TV. Releases up to 0.1.40 used the old package name and
debug key: uninstall that copy once, then install the new one.

## Install

```sh
adb connect <tv-ip>:5555
adb install -r build/tjlauncher.apk
# Optional: let TJLauncher rank apps by watch time (or allow it in TJLauncher → Settings → Usage access)
adb shell appops set io.github.techytj.tjlauncher GET_USAGE_STATS allow
```

TJLauncher appears as a normal app on the existing home screen.

The rest of TJLauncher's features need a few one-time grants. TVs have no screen for these,
so they're done over adb:

```sh
adb shell cmd notification allow_listener io.github.techytj.tjlauncher/io.github.techytj.tjlauncher.NowPlayingService   # Now playing
adb shell pm grant io.github.techytj.tjlauncher android.permission.DUMP                                   # Audio format
```

### Chromecast with Google TV, step by step

The Chromecast has no adb on port 5555; it uses Wireless debugging, which needs a one-time
pairing.

1. On the TV: Settings → System → About → press **Android TV OS build** 7 times to unlock
   Developer options, then Settings → System → Developer options → turn on **Wireless debugging**.
2. Wireless debugging → **Pair device with pairing code**. Keep that screen open, and on the computer:

   ```sh
   adb mdns services                         # shows _adb-tls-pairing and _adb-tls-connect ports
   adb pair <tv-ip>:<pairing-port>           # enter the 6-digit code
   adb connect <tv-ip>:<connect-port>
   ```

   Pairing is remembered. The connect port changes after a restart; `adb mdns services` shows
   the new one.
3. Install and grant, as above:

   ```sh
   adb install -r tjlauncher.apk
   adb shell appops set io.github.techytj.tjlauncher GET_USAGE_STATS allow
   adb shell cmd notification allow_listener io.github.techytj.tjlauncher/io.github.techytj.tjlauncher.NowPlayingService
   adb shell pm grant io.github.techytj.tjlauncher android.permission.DUMP
   ```

4. Make TJLauncher the Home screen. Google TV's launcher ignores the Home-app choice, and its
   setup wizard keeps a recovery screen on the Home button that shows a black screen once the
   launcher is off, so both are turned off ([undo](#turning-the-stock-launcher-off)):

   ```sh
   adb shell pm disable-user --user 0 com.google.android.tungsten.setupwraith
   adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
   adb shell cmd package set-home-activity io.github.techytj.tjlauncher/.HomeActivity
   ```

5. Optional: TJLauncher's keyboard for every app, kept for good by turning off Gboard and voice
   typing ([details and undo](#keyboard-for-every-app)):

   ```sh
   adb shell ime enable io.github.techytj.tjlauncher/.TJKeyboard
   adb shell ime set io.github.techytj.tjlauncher/.TJKeyboard
   adb shell ime disable com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME
   adb shell ime disable com.google.android.tts/com.google.android.apps.speech.tts.googletts.settings.asr.voiceime.VoiceInputMethodService
   ```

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
adb shell ime enable io.github.techytj.tjlauncher/.TJKeyboard
adb shell ime set io.github.techytj.tjlauncher/.TJKeyboard
```

Android can switch back to a built-in keyboard on its own (the SHIELD drifted back to
Gboard). To keep TJLauncher's keyboard for good, turn the other keyboards off. Nothing is
uninstalled; `ime list -s` shows what's on:

```sh
adb shell ime list -s                      # enabled keyboards
adb shell ime disable <id>                 # for each one that isn't io.github.techytj.tjlauncher/.TJKeyboard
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

