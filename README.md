<p align="center">
  <img src="./assets/readme/hero.png" width="100%" alt="Boox AOSP: Android 17, rebuilt for e-ink. The words stand in a white corner of a black and white contour drawing.">
</p>

Plain Android 17 from Google's sources, running on a 13.3-inch e-ink tablet, the Onyx Boox Max Lumi 2, that left the factory with Android 11. It adds the parts a generic image lacks: panel updates, front light, pen, and an interface drawn for black and white.

<table>
  <tr>
    <td width="33%"><img src="./assets/screenshots/home.png" alt="Home screen: a large clock with a black shape growing beside it, then the last note, the last book and the last manga as three sheets, light and warmth, and the dock"></td>
    <td width="33%"><img src="./assets/screenshots/lock.png" alt="Lock screen: the time, the date and the battery in a white box, over a drawing of nested gray islands that fills the page"></td>
    <td width="33%"><img src="./assets/screenshots/ink.png" alt="Settings: two columns, the chosen entry is a solid black block, the page of the ink on the right"></td>
  </tr>
  <tr>
    <td>Home: go back to the last note, book or comic.</td>
    <td>Lock screen: the sky of the home page, or one of 14 drawings.</td>
    <td>Settings, with a page for the ink.</td>
  </tr>
</table>

<sub>Screenshots taken on the tablet.</sub>

> [!WARNING]
> This is an experiment on one tablet, a Max Lumi 2 on firmware 4.2. Read [docs/safety.md](docs/safety.md) before you try it. There are no prebuilt images: each build needs a file from your own tablet that cannot be shared.

## Why a generic image is not enough

E-ink has to be told which pixels changed and how to move them. Onyx does that in a modified SurfaceFlinger, and a generic image replaces it with one that knows nothing about the panel. This project rebuilds that half in AOSP and leaves the vendor half, and its Linux 4.19 kernel, alone.

<p align="center">
  <img src="./assets/readme/frame-path.svg" width="100%" alt="App frames become damage rectangles, SurfaceFlinger composes them on the GPU and sends vendor command 0x802 to the composer, which drives the panel. Pen points become strokes in a transparent layer and use the fast DU waveform, while pages use AUTO.">
</p>

- **Partial updates.** The damage each app reports is carried to the panel as rectangles. When nothing changes, no update is sent.
- **One step instead of an animation.** The shade opens as a white page, a gesture redraws once, and dialogs have a black edge instead of a page turned gray behind them.
- **Still pages.** For the apps you choose, a page is shown only when it stops moving. Comics stop smearing.
- **Front light.** Android's brightness setting drives the panel light. A second control sets its warmth.
- **Pen.** Apps written with the Onyx SDK find the digitizer and the coordinate mapping they expect. While you write, the system draws the ink itself and holds back every other update until the pen rests.

How it was worked out, with formats and pitfalls: [docs/epdc.md](docs/epdc.md) and [docs/pen.md](docs/pen.md).

## An interface for paper

The layout, the gestures and the dock are those of Android 17. What changes is what paper asks for: black and white instead of tints, edges instead of shadows, straight sheets, nothing that follows the finger.

**A dock with the ink in it.** A swipe from the bottom brings it up, and one more goes home. A swipe over a third of the screen goes home at once, and holding at the end of it opens the recent apps. What counts is how far you go, not how fast. The drop button cleans the ghosts from the page, the one beside it turns the screen.

**A page for the ink.** In Settings, after Display: light and warmth, the kind of refresh, how often to clean, how soon the page is redrawn after writing, and which apps show only still pages.

**The font you want.** In Settings, Display: Google Sans, Atkinson Hyperlegible, Sofia Sans, Literata or JetBrains Mono Nerd, for the whole system.

**Swipe to unlock, the way you hold it.** The tablet has no motion sensor, so the direction of the swipe sets the rotation. The bottom button wakes it up.

<p align="center">
  <img src="./assets/screenshots/shade.png" width="60%" alt="The shade: light, warmth and black and white tiles">
</p>

**The drawings are physics.** They are the two-dimensional [Ising model](https://en.wikipedia.org/wiki/Ising_model) near its critical point, simulated on the tablet. On the home you see the spins, with a magnetic field that keeps the clock clear. The ink is laid in washes, darker where the black is wider. The lock screen is the same picture, to the dot, or one of [14 drawings](tools/drawings) from other models, in the 16 grays of the panel: branched flow, the standard map, spins with 16 states, the Hofstadter butterfly. The app *Lock screen* chooses. Each picture goes on from the one before. At boot the same model cools from noise to order.

**Books, wherever they come from.** The library shows covers in pages, with the last book read one touch away. Its second section holds the PDFs that Telegram has downloaded: they are read and written on in a copy, and each change goes back to the file of Telegram, unless both have changed. In Manga the same section holds comics, which are read in Carta too. In both, hold a cover to rename or delete the file.

The interface speaks English and Italian.

## What works

| | State |
| --- | --- |
| Start, sleep, waking, lock screen | Works, starts in about a minute |
| Touch, gestures, dock, rotation by hand | Works |
| Panel: partial updates, cleaning, still pages | Works |
| Front light and its warmth | Works |
| Pen, in the Notes app of the tablet | Works. 371 updates of live ink recorded, none lost |
| Wi-Fi | Works |
| Speaker | Works |
| Keyboard | Works |
| SELinux | Enforcing |
| Bluetooth | Turns on; no headset or keyboard tried yet |
| Microphone, headset | Not tried on Android 17 |
| Battery in sleep | Not measured |
| Automatic rotation | The tablet has no motion sensor |

Onyx's apps are not part of this repository, and neither is any other Onyx file.

## Try it

You need a Max Lumi 2, a Linux PC with about 300 GB free and 64 GB of memory, and a full backup of your tablet.

```bash
export AOSP_ROOT=/path/to/aosp17            # a clean android17-qpr2-release checkout

android17/tools/webview.sh                  # only the WebView that is needed
android17/tools/apply.sh                    # patches, device folder, home app
android17/tools/fonts.sh                    # the fonts to choose from
tools/extract-waveform.sh system_a.img      # from a dump of your own tablet
android17/tools/build.sh
android17/tools/check-image.sh
```

Then run it once, without touching the installed system:

```bash
android17/tools/prepare.sh                  # checks the image, copies it, prints SIZE
tools/dsu-install.sh SIZE                   # temporary slot (Dynamic System Updates)
tools/dsu-boot.sh logs/first                # one boot, with logs on the PC
```

The next reboot returns to the stock system. Once a build has started well, `tools/dsu-keep.sh on` makes it start at every boot, and `tools/dsu-keep.sh off` gives the turn back to the stock system. Every step is explained in [docs/building.md](docs/building.md).

## What is where

| Path | Content |
| --- | --- |
| [`android17/`](android17) | The current version: one patch per AOSP project, device folder, tools |
| [`packages/apps/BooxHome/`](packages/apps/BooxHome) | Home screen, library, lock screen, buttons of the shade |
| [`packages/apps/BooxWeb/`](packages/apps/BooxWeb) | A browser that turns the pages, with a view of only the text; PDFs open in Carta |
| [`packages/apps/BooxVoice/`](packages/apps/BooxVoice) | A recorder that writes what it hears while one speaks, Italian and English, without the network. Installed apart from the image |
| [`mihon/`](mihon) | Mihon only to find and download comics, which are read in Carta. Installed apart from the image |
| [`packages/apps/BooxUi/`](packages/apps/BooxUi) | Type, menus and icons shared by the apps |
| [`tools/`](tools) | Temporary boot, waveform, quick reload |
| [`docs/`](docs) | [Hardware](docs/hardware.md) · [Panel](docs/epdc.md) · [Pen](docs/pen.md) · [Building](docs/building.md) · [Root](docs/root.md) · [Safety](docs/safety.md) |
| [`patches/`](patches), [`device/`](device/onyx/maxlumi2) | The first version, on Android 11. No longer developed |

## Next

A kernel of our own, pages instead of scrolling, a book and a notebook side by side, and in the end a reading and writing app made for this screen. The steps are in the [roadmap](ROADMAP.md).

If you have another Boox, notes on how its panel differs are welcome in the issues.

## Thanks

To [Mihon](https://github.com/mihonapp/mihon) and the people who write it. It finds the manga of this tablet. We took out its reader and changed how it looks in black and white; all that finds, downloads and keeps the comics is their work (Apache 2.0). Please do not take problems with our version to them.

To [Paranoid Android](https://github.com/AOSPA), from which the Android 17 build takes the "keep awake" tile, the quieter screenshots and a few small fixes (Apache 2.0; the tile comes from CyanogenMod and LineageOS before that).

## License

[Apache 2.0](LICENSE), like the Android sources it patches. The [Sofia Sans](https://github.com/lettersoup/Sofia-Sans) fonts are under the [SIL Open Font License](packages/apps/BooxUi/OFL.txt). So is [Google Sans Flex](https://fonts.google.com/specimen/Google+Sans+Flex), used by the Android 17 build ([license](android17/device/onyx/maxlumi2/fonts/OFL.txt)), and so are the fonts that `fonts.sh` downloads.

This is an independent project, not affiliated with Onyx International or Google. Boox and Android are trademarks of their owners.
