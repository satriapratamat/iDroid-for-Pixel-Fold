# Building & Staging

How to build iDroid from source, package the Android APK, deploy from a computer with
`scripts/demo.sh`, and organize host-side firmware files under `work/`.

## Build requirements

- **macOS with Xcode:** the iOS SDK builds the components that run inside iOS
  (`guest/airdrop`, `guest/airplay`, `guest/audio`, `guest/camera`, `guest/cellular`, `guest/clipboard`, `guest/dns`, `guest/gamepad`, `guest/installer`, `guest/location`, `guest/maps`, `guest/panel`, `guest/share`, `guest/stopwatch`, `tests/guest`, and the Metal bundle).
- **Android SDK & NDK:** Android SDK (platform 37, build-tools) and NDK 29.
- **Build tools:** CMake, Ninja, a JDK (17 or newer), Go (see `tools/fwprep/go.mod`), and Python 3
  ([`uv`](https://github.com/astral-sh/uv) for `fw/isa_census.py`).
- **Firmware preparation:** `patch` and zlib headers (`patch zlib1g-dev` on Debian
  and Ubuntu). Xcode and the Android NDK ship zlib for their respective targets.
- **Device communication:** `adb`.
- **Hardware rendering (optional):** Rust via `rustup` (nightly toolchain pinned by
  `reims-vgpu` with target `aarch64-linux-android`). See [gpu/README.md](../gpu/README.md)
  for full GPU build prerequisites.

Environment variables used by the scripts:

| Variable | Purpose |
| --- | --- |
| `ANDROID_HOME` | Path to the Android SDK |
| `ANDROID_NDK` | Path to Android NDK 29 |
| `ANDROID_SERIAL` | Target `adb` device serial (default: `emulator-5554`) |

## Checking out on Windows

The repository carries a `.gitattributes` that keeps shell scripts, Python scripts, patches
(`gpu/patches/`) and the ABI test records in LF, so a Windows checkout with the default
`core.autocrlf=true` does not put a CR in a shebang line or a patch hunk.

A clone made before that file existed may still have CRLF in those files, and
`git add --renormalize .` does not fix that: it only re-applies the conversion to the index and
leaves the working-tree files as they are. After pulling the attributes, save any local work,
then make a fresh clone or add a new worktree (`git worktree add --detach ../idroid-lf HEAD`,
which works even when the branch is already checked out), and check with `git ls-files --eol`
that the covered files show `w/lf`. No configuration change or
normalization commit is needed.

## Building the APK

Build each component and pack the APK:

```sh
scripts/build.sh            # ikernel                   -> build/android/ikernel
scripts/build-camera.sh     # Camera2 guest provider  -> build/camera
scripts/build-airplay.sh    # AirPlay HEVC + CarPlay ftvc encoder -> build/guest-airplay
scripts/build-audio.sh      # the speaker's driver      -> build/guest-audio
scripts/build-gamepad.sh    # controller feedback      -> build/guest-gamepad
scripts/build-dns.sh        # DNS for Network.framework -> build/guest-dns
scripts/build-installer.sh  # IPA installer, Maps/share/sensors, stopwatch pair and Mac input agent -> build/guest-installer
scripts/build-location.sh   # the location daemon       -> build/guest-location
scripts/build-cellular.sh   # the mobile signal daemon  -> build/guest-cellular
scripts/build-apk.sh        # the Android app           -> build/apk/idroid.apk
```

`scripts/build-apk.sh` also compiles `tools/fwprep` for Android (with Go) and packs whatever
has been built of the other components; if a piece is missing, it prints what the APK will
lack.

The app's own code and resources are built by Gradle (`app/build.gradle.kts`), which the script
runs through `./gradlew`. The first run downloads Gradle and the Android Gradle plugin, some
700 MB in `~/.gradle`, and any part of the Android SDK that is missing and whose license you
have accepted.

You can open the repository in Android Studio. Run `scripts/build-apk.sh` once before: it puts
the native libraries, iOS's files and the version into `build/apk/`, and Studio's builds pack
what is there. Run it again after changing anything outside `app/src` and `app/res`. The
"release" variant is the one the script builds and CI publishes; "debug" is quicker to pack and
some 3 MB larger. Both are debuggable, for `run-as`, and signed with `build/debug.keystore`.

The "release" build runs one lint check: a call of one of Java's own classes that Android 8 does
not have (`InputStream.readAllBytes()`) fails it, as it would fail on a phone (`app/lint.xml`).

It also runs R8, which leaves out what the app does not use of its libraries (Compose is ten times
the app's own code without it) and keeps every class and name of the app's own
(`app/proguard.pro`), so a stack trace reads as the source does. Code that finds a class by its
name in a library needs a rule there.

The app's Java stays at the level of Java 8, which the tests that compile single files of it take.
Kotlin and Java are both compiled to the class files of Java 11.

The APK carries `ikernel` without its debug information. The symbols left in it name the
functions of the host frames in a log (`host frame 0 0x…`); for their source lines, run
`llvm-addr2line -Cfe` on the full file of the same build: `build/android/ikernel`, or for an
APK built by CI the `ikernel-…` artifact of its workflow run.

To build the APK **with GPU hardware rendering**, fetch and build the GPU stack before
`scripts/build-apk.sh` (details in [gpu/README.md](../gpu/README.md)):

```sh
scripts/gpu-sources.sh      # clones & patches the pinned GPU sources under work/src
scripts/build-gpu.sh        # builds library, Metal bundle, and gpu-host -> build/gpu/
scripts/build.sh
scripts/build-audio.sh
scripts/build-gamepad.sh
scripts/build-dns.sh
scripts/build-installer.sh
scripts/build-apk.sh
```

> **Signing note:** The project's release signing key is private (`KNOWN-ISSUES.md`). Local
> builds use your local keystore; if you distribute a modified build, change the app name,
> package name, and icon as required by [TRADEMARKS.md](../TRADEMARKS.md).

## Signing a fork's builds

Android only installs an APK over an installed app when both are signed with the
**same key** (and the new build's version code is not lower). The workflow
(`.github/workflows/apk.yml`, "Signing key") restores the repository secret
`ANDROID_KEYSTORE` — a base64-encoded `build/debug.keystore` — before
`scripts/build-apk.sh` runs, so a build signed with it installs over the last one.
Secrets are **not** copied when a repository is forked, so a fork has no such secret
until its owner adds one. Without it, `scripts/build-apk.sh` makes a fresh keystore
for the run (`keytool -genkeypair`, a new random keypair every CI run), and that APK
cannot be installed over the previous build: Android rejects it
(`INSTALL_FAILED_UPDATE_INCOMPATIBLE`), and the only way forward is uninstalling
first — which wipes `/data/data/dev.idroid.panel/files/`, including the installed
firmware and the downloaded firmware members, so the next install downloads ~12 GB
again. `adb install -r` does not help: it keeps data on a reinstall, but the
signature check still applies. The version code is not the cause here: it is
`git rev-list --count HEAD`, which only grows on `main`.

To make a fork's builds install over each other, do this once:

1. Make one keystore, on a computer (or in Termux — the same command
   `scripts/build-apk.sh` uses, so the passwords and alias already match it):

   ```sh
   keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
     -alias debug -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=iDroid debug"
   ```

   Keep a backup of this file somewhere safe (a password manager, an encrypted
   backup). If it is lost or the secret is deleted, no future build can be signed
   with the same key, and the app has to be uninstalled once more. Never commit
   the keystore itself to the repository, and never post its contents anywhere
   public: anyone with it can sign an app as yours.

2. Encode it and add it as a repository secret in the fork: GitHub →
   **Settings → Secrets and variables → Actions → New repository secret**,
   name `ANDROID_KEYSTORE`, value the base64 of the file, on one line:

   ```sh
   base64 -w0 debug.keystore    # Linux / Termux; on macOS: base64 debug.keystore | tr -d '\n'
   ```

3. Re-run the APK workflow on `main`. The "Signing key" step now restores the
   secret, `signed=true`, and the beta job publishes again.

One last uninstall is still unavoidable: the app already on the phone was signed
with an ephemeral key made for a past CI run, and that private key is gone with
the runner — no future build can be signed with it. So uninstall once, install
the first build signed with the new key, and from then on every build installs
over the last one. Before that uninstall, save the full IPSWs locally (below):
after it, the firmware can be installed from the saved files instead of being
downloaded again.

## Installing from a local IPSW

The app normally downloads only the firmware members it needs, by HTTP range
(`Device.java`: iPhone 14 downloads 10,813,543,753 bytes, iPhone Duo 11,945,452,258),
and keeps them in `files/firmware/` / `files/duo/firmware/` after install. Those
are wiped by an uninstall, because they live in the app's private directory.
A full IPSW kept in shared storage (Downloads) survives an uninstall, and the
setup guide can install from it — that is the insurance against the download
happening again:

| Device | IPSW | Size |
| --- | --- | --- |
| iPhone 14 (`iPhone14,7`), iOS 27.2.1 build 24B156 | `https://updates.cdn-apple.com/2026FallFCS/c88fcdd7-5c0b-4f57-81f3-42fc081327fc/iPhone14,7_27.2.1_24B156_Restore.ipsw` | 11,435,790,353 bytes (~11.4 GB) |
| iPhone Duo (`iPhone19,4`), iOS 27.2.1 build 24B91034 | `https://updates.cdn-apple.com/2026FallFCS/a553d457-a2b6-4b9d-86f9-2f9d67631fd6/iPhone19,4_27.2.1_24B91034_Restore.ipsw` | 13,445,557,143 bytes (~13.4 GB) |

Together that is 24,881,347,496 bytes (~24.9 GB). Download them to Downloads
— in a browser, or in Termux after `termux-setup-storage`:

```sh
curl -L -C - -o ~/storage/downloads/iPhone14,7_27.2.1_24B156_Restore.ipsw \
  "https://updates.cdn-apple.com/2026FallFCS/c88fcdd7-5c0b-4f57-81f3-42fc081327fc/iPhone14,7_27.2.1_24B156_Restore.ipsw"
curl -L -C - -o ~/storage/downloads/iPhone19,4_27.2.1_24B91034_Restore.ipsw \
  "https://updates.cdn-apple.com/2026FallFCS/a553d457-a2b6-4b9d-86f9-2f9d67631fd6/iPhone19,4_27.2.1_24B91034_Restore.ipsw"
ls -l ~/storage/downloads/*.ipsw   # sizes must match the table above, exactly
```

`-C -` resumes an interrupted download. Check there is room first: the two
files take ~24.9 GB, and installing from one still needs free storage on top
(`Setup.storageNeededLocal`: ~39.2 GB free for iPhone 14, ~43.1 GB for Duo,
because the root is unpacked beside the IPSW, which is read in place and never
copied in).

To use one, on a fresh install — no firmware installed, nothing downloaded,
nothing partially downloaded (that is when the guide offers it; if a download
is already there, delete it first) — in the setup guide's firmware step tap
**Open local IPSW**, pick the file, and the install runs from it
(`SetupActivity.java`, `FirmwareInstall.java` `-local-ipsw`: the file must be
seekable, and small Apple key requests may still be needed). A new firmware
version needs that version's IPSW instead; the saved 27.2.1 files cannot
install 27.3.1.

## Deploying from a computer (`scripts/demo.sh`)

```sh
scripts/demo.sh             # install APK, stage firmware if needed, and open the app
scripts/demo.sh stop        # stop iOS and the app
```

What `scripts/demo.sh` does:

- Installs `build/apk/idroid.apk` over `adb` and launches `dev.idroid.panel`.
- If the app does not have a root yet, stages one into the app's data directory (the debug
  build is debuggable, so `run-as` can write there): copies the System volume from
  `/data/local/tmp/idroid/root` and creates a fresh Data volume from
  `work/rootfs/private/var`.
- On every run, regenerates the IOKit registry from `work/fw/dt/d27ap.dtree` and brings Data
  volume preparation (`fwprep data`) up to date.
- Lifts Android's child-process ("phantom process") limit with `device_config` (this is a
  device-wide setting and persists).

Marker files in the app's `files/` directory (useful during development):

| File | Effect |
| --- | --- |
| `files/setup-by-script` | Written by `demo.sh`; skips the first-run setup guide and boots directly |
| `files/setup-ignore-space` | Allows the first-run guide to proceed without the required free storage check |
| `files/no-gpu` | Forces CPU rendering even on a GPU-capable build/device |

## Host-side firmware files (`work/`)

Some host scripts expect the firmware (`iOS 27.2.1` / `24B156` for `iPhone14,7`) under the
git-ignored `work/` directory:

| Path | What | Used by |
| --- | --- | --- |
| `work/fw/24B156-iPhone14,7/…/dyld_shared_cache_arm64e*` | The shared cache as shipped in the IPSW | `scripts/sym.sh` |
| `work/cache/24B156/` | The prepared shared cache: `build/host/fwprep cache -from CACHE_DIR work/cache/24B156` (build host `fwprep` via `scripts/build-fwprep.sh host`) | `fwprep cache -patch-only` |
| `work/fw/dt/d27ap.dtree` | The phone's device tree | `scripts/boot.sh`, `scripts/demo.sh` |
| `work/rootfs/` | The unpacked root filesystem | `scripts/demo.sh` (when staging a root) |

### Inspecting IPSW images with `fwprep`

Use `scripts/build-fwprep.sh` for the host and Android builds. Both builds and the
Docker image use `tools/fwprep/with-apfs.sh` to apply `go-apfs.patch` to a temporary
copy of the module pinned in `go.mod`. This keeps the Go module cache intact.
Plain `go build` uses the upstream reader. To test the optimized reader locally,
run these commands in `tools/fwprep`.

```sh
./with-apfs.sh test ./...
./with-apfs.sh test -run '^TestReader' github.com/blacktop/go-apfs
```

`build/host/fwprep` (built by `scripts/build-fwprep.sh host`) can inspect and unpack AEA
archives, plain APFS images, and APFS-backed UDIF disk images (`.dmg`) directly on
macOS ([`ipsw`](https://github.com/blacktop/ipsw) works too):

```sh
build/host/fwprep ls IMAGE.aea [PATH]
build/host/fwprep extract IMAGE.aea DEST [PATH]
build/host/fwprep decrypt IMAGE.aea OUT
build/host/fwprep ota OTA.aea DEST [DEVICETREE]   # the System volume of a full OTA update
```

For a Mac download, **Settings → Apps and files → Extract apps from a DMG**
uses a separate command. Its first argument is the Mac instance directory,
the parent of `root`. The second is a filename in `root/Users/darwin/Downloads`.

```sh
build/host/fwprep mac-apps MAC_HOME Example.dmg
```

This creates `Downloads/Example/` containing the top-level application bundles.
Open that folder in Finder and double-click the app. The image is left in
place. An existing destination is never replaced. No app is launched by
extraction. The Mac instance reserves `mac-apps.new` for incomplete output.
The next extraction or deleting the Mac removes an interrupted copy.

The reader accepts unencrypted, single-file UDIF images with XML block tables,
HFS+/HFSX or one supported APFS volume. The input and extracted files are each
limited to 4 GiB in total. HFS+ files needing resource forks (other than those
of filesystem compression) or overflow extents and links leaving the bundle are
unsupported.
This does not mount the volume or run package installers. The firmware commands
above still require APFS for disk images.
