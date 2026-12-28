<p align="center">
  <img src="./assets/readme/hero.svg" width="100%" alt="Boox AOSP: Android 11, rebuilt for e-ink on the Onyx Boox Max Lumi 2. It boots once from a temporary image and the stock system stays put.">
</p>

Plain Android from Google's sources, running on a 13.3-inch e-ink tablet, with the parts a generic image lacks: panel updates, front light, pen, and an interface drawn for black and white.

<table>
  <tr>
    <td width="33%"><img src="./assets/screenshots/home-day.png" alt="Home screen by day: a large clock next to the Gasometer of Rome with the sun behind it, the words Write, Read, Manga, News, Web, and the cover of the current book"></td>
    <td width="33%"><img src="./assets/screenshots/home-night.png" alt="Home screen at night: the picture is inverted and the moon replaces the sun"></td>
    <td width="33%"><img src="./assets/screenshots/lock-asleep.png" alt="Sleeping screen: the cover of the current book stands in front of the Gasometer"></td>
  </tr>
  <tr>
    <td>The sun crosses the lattice from the real sunrise to sunset.</td>
    <td>After sunset the print inverts and the moon rises, in its actual phase.</td>
    <td>Asleep, the panel keeps the cover of the book you are reading.</td>
  </tr>
</table>

<sub>Screenshots taken on the tablet.</sub>

> [!WARNING]
> This is an experiment on one tablet, a Max Lumi 2 on firmware 4.2. Read [docs/safety.md](docs/safety.md) before you try it. There are no prebuilt images: each build needs a file from your own tablet that cannot be shared.

## Why a generic image is not enough

E-ink has to be told which pixels changed and how to move them. Onyx does that in a modified SurfaceFlinger, and a generic image replaces it with one that knows nothing about the panel. This project rebuilds that half in AOSP and leaves the vendor half alone.

<p align="center">
  <img src="./assets/readme/frame-path.svg" width="100%" alt="App frames become damage rectangles, SurfaceFlinger composes them on the GPU and sends vendor command 0x802 to the composer, which drives the panel. Pen points become strokes in a transparent layer and use the fast DU waveform, while pages use AUTO.">
</p>

- **Partial updates.** The damage each app reports is carried to the panel as rectangles. When nothing changes, no update is sent.
- **One step instead of an animation.** The shade opens as a white page, scrollbars disappear at once, and there is no fade to black.
- **Front light.** Android's brightness setting drives the panel light. A second control sets its warmth.
- **Pen.** Apps written with the Onyx SDK find the digitizer and the coordinate mapping they expect. While you write, the system draws the ink itself and holds back every other update until the pen rests.

How it was worked out, with formats and pitfalls: [docs/epdc.md](docs/epdc.md) and [docs/pen.md](docs/pen.md).

## An interface for paper

`BooxHome` is the home screen, the lock screen and the taskbar. It never scrolls and never animates: each gesture is one redraw.

<p align="center">
  <img src="./assets/screenshots/home-landscape.png" width="100%" alt="Home screen in landscape: picture and clock on the left, words and book cover on the right">
</p>

<table>
  <tr>
    <td width="50%"><img src="./assets/screenshots/lock-landscape.png" alt="Sleeping screen in landscape, with the book cover on the left and the Gasometer on the right"></td>
    <td width="50%"><img src="./assets/screenshots/taskbar.png" alt="Taskbar along the bottom edge with the open apps, a cross under each one, and Close all"></td>
  </tr>
  <tr>
    <td><b>Swipe to unlock, the way you hold it.</b> The tablet has no motion sensor, so the direction of the swipe sets the rotation.</td>
    <td><b>A taskbar, not a carousel.</b> Swipe up and hold. Only the bottom strip of the panel is redrawn.</td>
  </tr>
</table>

<table>
  <tr>
    <td width="50%"><img src="./assets/screenshots/shade.png" alt="Shade: a large clock, light and warmth as two wide capsules, a row of commands (new note, resume book, voice, screenshot, clean, rotate, settings), five switches that are black when on, then the notifications separated by black lines"></td>
    <td width="50%"><img src="./assets/screenshots/apps.png" alt="App list: names in large type under the status bar, with a menu for one app bordered in black"></td>
  </tr>
  <tr>
    <td><b>One shade, no second level.</b> Light, warmth, a new note, the last book, the recorder, a screenshot, and the switches on the same page as the notifications. Solid black or white, because a gray is a pattern of dots here.</td>
    <td><b>A status bar you can use.</b> Date, front light and rotation are always at hand. Tap the clock to open the shade.</td>
  </tr>
</table>

**Books, wherever they come from.** The library shows covers in pages, with the last book read one touch away. Its second section holds the PDFs that Telegram has downloaded: they are read and written on in a copy, and each change goes back to the file of Telegram, unless both have changed. In Manga the same section holds comics. In both, hold a cover to rename or delete the file.

The building is the [Gasometer of Rome](https://it.wikipedia.org/wiki/Gazometro_di_Roma), in the [Ostiense](https://en.wikipedia.org/wiki/Ostiense) district. It is drawn in code, in true perspective, so it stays sharp at any size. The interface speaks English and Italian.

## What works

| | State |
| --- | --- |
| Boot, display, partial updates | Works |
| Touch, gestures, rotation by hand | Works |
| Front light and warmth | Works |
| Home screen, library, taskbar, status bar, shade | Works |
| Ink that follows the pen | Works, with a new piece of the stroke about every 25 ms |
| Lock screen on the power button | Works |
| Keyboard drawn for paper | Works |
| Onyx Notes and NeoReader (your own copies) | Work. Notes can crash if it is interrupted while it opens |
| Root for apps, asked on the tablet | Works in debug builds. See [docs/root.md](docs/root.md) |
| Wi-Fi, Bluetooth | Wi-Fi connects and carries traffic. Bluetooth turns on, not tested further |
| Audio, battery life in sleep | Not tested |
| Fast scrolling | Heavy: every step redraws the page |

Onyx's apps are not part of this repository, and neither is any other Onyx file.

## Try it

You need a Max Lumi 2, a Linux PC with about 300 GB free, and a full backup of your tablet.

```bash
export AOSP_ROOT=/path/to/aosp11            # a clean android-11.0.0_r48 checkout

tools/apply.sh                              # patches, device folder, home app
tools/extract-waveform.sh system_a.img      # from a dump of your own tablet
tools/aosp-env.sh m -j12 systemimage
```

Then run it once, without touching the installed system:

```bash
tools/dsu-prepare.sh                        # checks the image, copies it, prints SIZE
tools/dsu-install.sh SIZE                   # temporary slot (Dynamic System Updates)
tools/dsu-boot.sh logs/first                # one boot, with logs on the PC
```

The next reboot returns to the stock system. Once a build has started well, `tools/dsu-keep.sh on` makes it start at every boot, and `tools/dsu-keep.sh off` gives the turn back to the stock system. Every step is explained in [docs/building.md](docs/building.md).

## What is where

| Path | Content |
| --- | --- |
| [`patches/`](patches) | One patch per AOSP project |
| [`device/onyx/maxlumi2/`](device/onyx/maxlumi2) | Product settings and resource overlays |
| [`packages/apps/BooxHome/`](packages/apps/BooxHome) | Home screen, library, lock screen, taskbar, light panel, buttons of the shade |
| [`packages/apps/BooxVoice/`](packages/apps/BooxVoice) | A recorder that writes what it hears while one speaks, Italian and English, without the network. Installed apart from the image |
| [`mihon/`](mihon) | Mihon with a reader that lays strips and pages on whole sheets. Installed apart from the image |
| [`packages/apps/BooxUi/`](packages/apps/BooxUi) | Type, menus and icons shared by the apps |
| [`tools/`](tools) | Build, check, temporary boot, quick reload |
| [`docs/`](docs) | [Hardware](docs/hardware.md) · [Panel](docs/epdc.md) · [Pen](docs/pen.md) · [Building](docs/building.md) · [Root](docs/root.md) · [Safety](docs/safety.md) |

## Next

An E-ink Center with every screen setting in one place, pages instead of scrolling, a book and a notebook side by side, and in the end a reading and writing app made for this screen. The steps are in the [roadmap](ROADMAP.md).

If you have another Boox, notes on how its panel differs are welcome in the issues.

## License

[Apache 2.0](LICENSE), like the Android sources it patches. The [Sofia Sans](https://github.com/lettersoup/Sofia-Sans) fonts are under the [SIL Open Font License](packages/apps/BooxUi/OFL.txt). So is [Google Sans Flex](https://fonts.google.com/specimen/Google+Sans+Flex), used by the Android 17 build ([license](android17/device/onyx/maxlumi2/fonts/OFL.txt)).

The Android 17 build takes the "keep awake" tile, the quieter screenshots and a few small fixes from [Paranoid Android](https://github.com/AOSPA) (Apache 2.0; the tile comes from CyanogenMod and LineageOS before that).

This is an independent project, not affiliated with Onyx International or Google. Boox and Android are trademarks of their owners.
