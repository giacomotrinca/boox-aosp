# Building

## What you need

- A Linux PC with about 300 GB free on a case-sensitive file system. Sources and output take around 170 GB.
- `adb`, `git`, `rsync`, `zip`, `debugfs` and `e2fsck` (e2fsprogs), and Google's [`repo`](https://source.android.com/docs/setup/download).
- A dump of the `super` partition of your tablet. See [safety.md](safety.md).

## Sources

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

If the stock system does not offer DSU, enable its flag first:

```bash
adb shell setprop persist.sys.fflag.override.settings_dynamic_system true
```

## Faster tries

These need the build running on the tablet. The first change is gone at the next reboot.

```bash
adb root
tools/hot-lib.sh libsurfaceflinger    # a native library, restarts the Android UI
tools/home-apk.sh                     # the home app alone, in seconds
```

The image is a `userdebug` build signed with the public AOSP test keys, so it is for development, not for a tablet you carry around with private data on it.
