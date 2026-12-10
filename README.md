# Rulma

A Wilma client built for android with a Rust backend.

## Building

1. Build the Rust native library (`wilma-cache`) with `cargo ndk` for your target ABIs and copy the `.so` files into `app/src/main/jniLibs/`.
2. Open the project in Android Studio or build with `./gradlew assembleDebug` / `./gradlew installDebug`.

*Unofficial client that is not affiliated with Visma or Wilma.*

## Backend
Rust source lives in `rust/` and compiles into `app/src/main/jniLibs/`.

- Rust backend source: `rust/`
