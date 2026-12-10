# Rulma

A Wilma client built for android with a Rust backend.

## Why did you make this?

In my experience the wilma app can be extremely slow and have reeeeeaaaaally long boot times, especially on older/budget devices. It can be annoying when you just want to peek at your schedule and have to wait half a minute just to see where your next class is. Rulma is a stripped down client for wilma that dramatically increases loading times. Beware not all of wilmas features are part of the client; currently only schedule, messages, and exams are accessible. I might add features in the future, but the main goal is to not replace wilma, and instead use it as a quick alternative for the most important thing like the schedule and messages while not having to wait too long. 

## Is it ai slop?

Yes, ai was used to build this. I made this app to make my own life easier. I am not forcing anybody else to use this. I only published it if anybody else has been having the same issue and wanted a fix for it without going trough all the same hassle as i.

## Features

As of right now you can check your schedule, messages, and exams in Rulma. On the phone that i compared Rulma and Wilma on, Wilma took around 9 seconds to load the main page UI, while Rulma took about 1.3 seconds. I'm not sure if the splash screen is somehow bypassable, because without it i assume it would load much faster. The login page currently has 19 schools/districts as quick picks, but if yours isnt on there you can just change the url in the text field, for example change 'https://tampere.inschool.fi' to 'https://helsinki.inschool.fi'. 

## How does it work? 

So, you put all your credentials in the app, then kotlin passes those to WilmaBridge, which calls native Rust functions via JNI. The login credentials are saved locally on the device in androids private SharedPreferences (wilma_prefs) that are passed to the Rust backend, which manages session cookies in memory via a reqwest cookie jar. After you're logged in Rust requests all the data needed, and returns the result back to Kotlin trough JNI. 

## Building

1. Build the Rust native library (`wilma-cache`) with `cargo ndk` for your target ABIs and copy the `.so` files into `app/src/main/jniLibs/`.
2. Open the project in Android Studio or build with `./gradlew assembleDebug` / `./gradlew installDebug`.

*Unofficial client that is not affiliated with Visma or Wilma.*
