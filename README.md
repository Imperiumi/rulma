# Rulma

A Wilma client built for android with a Rust backend.

## Installation

Before downloading: This app currently only works on 64-bit ARM-devices and requires android 8+. Support might be added in the  future.

Download the latest `.apk` file from the [Releases page](https://github.com/Imperiumi/rulma/releases/latest) and install it on your device.

## Why did you make this?

In my experience the Wilma app can be extremely slow and have reeeeeaaaally long boot times, especially on older/budget devices. It can be annoying when you just want to peek at your schedule and have to wait half a minute just to see where your next class is. Rulma is a stripped down client for Wilma that dramatically increases loading times. Beware not all of Wilmas features are part of the client; currently only schedule, homework, class notes, messages, and exams are accessible. Will be adding more features in the future.

## Is it AI slop?

Yes, parts of the code were generated and fixed with deepseek. I have not yet looked trough all the code myself, so bugs are possible

## Features

As of 0.7 the app opens on a Today dashboard: the current school day as a readable timeline, plus previews of messages, homework and upcoming exams. The Schedule, Messages and More tabs hold the full lists; More also contains exams, account and settings. Homework and lesson notes are available from each lesson. You can also add an optional school lunch menu URL in Settings (JAMIX JSON, RSS/Atom or a plain HTML menu page); the matching day's meals appear on the schedule as a small "Lounas" card during the next sync. Only HTTPS menu links are used. On the phone that i compared Rulma and Wilma on, Wilma took around 9 seconds to show the mainpage, while Rulma took about **0.2** seconds. That is **~45X** faster than the normal Wilma. The login page currently has 19 schools/districts as quick picks, but if yours isnt on there you can just change the URL in the text field, for example change 'https://tampere.inschool.fi' to 'https://helsinki.inschool.fi'.
(Add Today dashboard and rust-toned Material 3 UI)

## Roadmap

Planned features that ARE going to be in the app: 1. Offline mode: App currently DOES work in offline, but offline message bodies are planned. 2. Nightly builds (maybe)

## How does it work? 

So, you put all your credentials in the app, then kotlin passes those to WilmaBridge, which calls native Rust functions via JNI. The credentials are encrypted with an Android Keystore AES-GCM key and stored in the app's private SharedPreferences (`wilma_prefs`); they are passed to the Rust backend, which manages session cookies in memory via a reqwest cookie jar. After you're logged in Rust requests all the data needed, and returns the result back to Kotlin trough JNI.

Cold start paints a static launch frame first, then reads the pre-formatted schedule cache in Kotlin on a background thread. The Rust library is only loaded when a sync (or an old cache migration) actually needs it. Lunch menus are fetched during that same sync and cached as a small date-keyed map, so a missing or broken menu feed never blocks the schedule. Backups and cleartext traffic are disabled.

## Building

The `.apk` is signed with the maintainer key, so you cant build an update compatible one if you don't have it. 
also installDebug installs as fi.sakky.wilmafast.debug

1. Build the Rust native library (`wilma-cache`) for the packaged ABIs:
   ```sh
   cd rust
   cargo ndk -t arm64-v8a -t x86_64 -o ../app/src/main/jniLibs build --release
   ```
2. Open the project in Android Studio or build with `./gradlew assembleDebug` / `./gradlew installDebug`. Release APKs are produced unsigned by `./gradlew assembleRelease`.

*Unofficial client that is not affiliated with Visma or Wilma.*
