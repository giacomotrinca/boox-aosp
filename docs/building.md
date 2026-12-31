# Building

## What you need

- A Linux PC with about 300 GB free on a case-sensitive file system. Sources and output take around 170 GB.
- `adb`, `git`, `rsync`, `zip`, `debugfs` and `e2fsck` (e2fsprogs), and Google's [`repo`](https://source.android.com/docs/setup/download).
- A dump of the `super` partition of your tablet. See [safety.md](safety.md).

## Android 17

The current version. The sources take about 300 GB with the output, and reading them takes about 60 GB of memory (RAM and swap together).

```bash
mkdir aosp17 && cd aosp17
repo init -u https://android.googlesource.com/platform/manifest -b android17-qpr2-release --depth=1
repo sync -c -j8 --no-tags
export AOSP_ROOT=$PWD
```

From this repository:

```bash
android17/tools/webview.sh       # only the arm64 WebView: the whole project weighs 34 GB
android17/tools/apply.sh         # one patch per project, on branches called lumi2
android17/tools/fonts.sh         # the fonts to choose from in Settings
```

Carta, Manga and Voice are built apart and can be in the image from the first start. It is optional, and is done before `apply.sh`:

```bash
carta/build.sh                   # needs a JDK and the Android SDK; signed with the key of the tree
mihon/build.sh                   # Manga
android17/tools/apps.sh          # puts them, and Voice from the tablet that has it, among the files of the device
```

Put the waveform of your own panel in `device/onyx/maxlumi2/private/eink_waveform.wbf` of the tree. It comes out of your own dump, as explained [below](#waveform): `tools/extract-waveform.sh` writes it there when `AOSP_ROOT` is this tree.

```bash
android17/tools/build.sh                     # the image; hours the first time
android17/tools/check-image.sh               # what the boot needs is there
android17/tools/check-policy.sh VENDOR       # the SELinux policy joins with that of your vendor partition
```

`VENDOR` is a folder with the content of `vendor_a.img`, from the same dump.

The image goes to the tablet without touching the installed system. With the tablet on the stock system and USB debugging on:

```bash
android17/tools/prepare.sh                                    # checks, copies, prints SIZE
USERDATA_SIZE=34359738368 tools/dsu-install.sh SIZE           # replaces a previous trial AND ITS DATA
tools/dsu-boot.sh logs/first                                  # one boot, with logs
tools/dsu-keep.sh on                                          # once it has started well: at every boot
```

The home, the dock and Settings can be updated alone, without a new image: `android17/tools/build.sh Settings`, then `adb install -r` of the APK in `out`.

The Android 11 version, below, is no longer developed.

## Android 11: sources

```bash
mkdir aosp11 && cd aosp11
repo init -u https://android.googlesource.com/platform/manifest -b android-11.0.0_r48 --depth=1
repo sync -c -j8 --no-tags
export AOSP_ROOT=$PWD
```

From this repository:

```bash
tools/apply.sh
```

It checks every patch first, and changes nothing if one does not apply.

## Waveform

Extract `system_a` from your dump with `lpunpack` (build it with `tools/aosp-env.sh m lpunpack`, or take it from your distribution), then:

```bash
tools/extract-waveform.sh system_a.img
```

The build stops with a message if the file is missing. The same private folder can hold your adb key and your local defaults, see [its README](../device/onyx/maxlumi2/private/README.md).

## Build

```bash
tools/aosp-env.sh m -j12 systemimage
tools/check-image.sh
```

`aosp-env.sh` works around two problems of current distributions: a host `mke2fs.conf` that is too new for the bundled `mke2fs`, and the missing ncurses 5.

## Temporary boot

With the tablet on the stock system and USB debugging on:

```bash
tools/dsu-prepare.sh          # verifies the image and the copy, prints SIZE
tools/dsu-install.sh SIZE     # replaces a previous trial and its data
tools/dsu-boot.sh logs/first
```

The trial gets 8 GB for its own data. For more, set `USERDATA_SIZE` in bytes before `dsu-install.sh`, for example `USERDATA_SIZE=34359738368` for 32 GB. The space is taken from the data partition of the stock system until you discard the trial.

To use the build for days instead of once:

```bash
tools/dsu-keep.sh on      # with the build running: it starts at every boot
tools/dsu-keep.sh off     # the stock system starts at the next boot, the trial stays
```

If the stock system does not offer DSU, enable its flag first:

```bash
adb shell setprop persist.sys.fflag.override.settings_dynamic_system true
```

## Faster tries

These need the build running on the tablet. The first change is gone at the next reboot.

```bash
adb root
tools/hot-lib.sh libsurfaceflinger    # a native library, restarts the Android UI
tools/hot-ui.sh                       # SystemUI and resource overlays; goes back by itself if they crash
tools/app-apk.sh BooxHome             # the home app alone, in seconds
tools/keyboard.sh                      # the keyboard, after "m LatinIME"
```

## Voice, the recorder that writes

`packages/apps/BooxVoice` is built apart: with its two speech models it weighs 350 MB. `apps.sh` puts it in the image, if a tablet already has it. It needs an Android NDK (r27 or later), CMake and Ninja:

```bash
NDK=/path/to/android-ndk packages/apps/BooxVoice/build.sh   # whisper.cpp and its models, a few minutes the first time
tools/app-apk.sh BooxVoice                                  # the APK, installed on the tablet
```

The image is a `userdebug` build signed with the public AOSP test keys, so it is for development, not for a tablet you carry around with private data on it.
