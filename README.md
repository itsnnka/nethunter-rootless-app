<div align="center">

# Kali NetHunter Rootless

A lightweight, rootless **Kali Linux (ARM64)** container app for Android.
<div align="center">
  <img src="idk.jpg" width="260" alt="Preview" />
</div>

Made with ❤️ by [**@itsnnka**](https://github.com/itsnnka)

</div>

> [!IMPORTANT]
> This is an **independent rootless Android project** and is not affiliated with Offensive Security. Full credit and respect belong to the upstream open-source projects that make this possible:
> - **Termux (`termux-app`)** — [`terminal-view`](https://github.com/termux/termux-app) & `terminal-emulator`
> - **PRoot** — [proot-me/proot](https://github.com/proot-me/proot)
> - **Kali Linux** — [Kali NetHunter](https://www.kali.org/) ARM64 minimal rootfs

---

## Introduction

On **Android 10+ (API > 9 / API 29+)**, strict W^X and SELinux policies enforce `noexec` restrictions on app-private data directories (`/data/data/...`), preventing Linux binaries from being executed directly. Because this app is built specifically for **API > 9**. It seamlessly runs executables via `nativeLibraryDir` and a dedicated **libloader.so** out of the box.

**Kali NetHunter Rootless** lets you download, extract, and run a full **Kali Linux Rolling** environment inside Android app-private storage without root access. Native extraction, environment abstraction, and DNS/APT setup for the rootfs are handled automatically.

---

## Features

- **One-Tap Rootfs Manager:** Download, extract with real-time terminal logs, reinstall, or uninstall the Kali ARM64 rootfs cleanly.
- **Full Interactive Terminal:** Powered by `TerminalView` with ANSI colors, pinch-to-zoom font sizing, persistent session across tabs, and an extra-keys bar (`ESC`, `TAB`, `CTRL`, `ALT`, `-`, `/`, arrows).
- **Rust JNI Core (`libnethunter.so`):**
    - Runs `tar.xz` extraction via `libtar.so` + `libxz.so`.
    - Auto-configures `/etc/resolv.conf`, `/etc/hosts`, and `apt` sandbox settings so `apt update` works out of the box.
- **Edge-to-Edge Material 3 UI:** Floating bottom navigation that auto-hides when the keyboard opens, plus dynamic status cards.

---

## Build From Source

1. **Install Rust Android target & `cargo-ndk`:**
   ```bash
   rustup target add aarch64-linux-android
   cargo install cargo-ndk
   ```

2. **Place required native binaries** in `app/src/main/jniLibs/arm64-v8a/`:
    - `libpruntime.so` & `libloader.so` (fs loader)
    - `libtar.so` & `libxz.so` (rootfs extraction)

3. **Build & Run:**
   Open in **Android Studio** and run on an `arm64-v8a` device. Gradle's `buildRust` task automatically compiles `app/src/main/rust` into `libnethunter.so` before packaging the APK.