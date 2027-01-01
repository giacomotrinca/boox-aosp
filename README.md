<p align="center">
  <img src="./assets/readme/hero.png" width="100%" alt="Boox AOSP, Onsager kernel 7.4: the words and the spiral of Android 17 are domains of spins, in the grays of the panel">
</p>

Plain Android 17 from Google's sources, running on a 13.3-inch e-ink tablet, the Onyx Boox Max Lumi 2, that left the factory with Android 11. It adds the parts a generic image lacks: panel updates, front light, pen, an interface drawn for black and white, and an app of its own for reading and writing. Under it there is now a kernel of ours too: [Onsager](#onsager-a-kernel-of-our-own), Linux 7.4, where Onyx stops at 4.19.

<table>
  <tr>
    <td width="33%"><img src="./assets/screenshots/home.png" alt="Home screen: a large clock with a dark shape growing beside it, then the last three things opened as sheets, a notebook, a comic and a paper, light and warmth on two rulers, and the dock"></td>
    <td width="33%"><img src="./assets/screenshots/carta-page.png" alt="A page of a paper in Carta: a sentence underlined, a signature written by hand on the dotted line, the pens along the left edge"></td>
    <td width="33%"><img src="./assets/screenshots/lock.png" alt="Lock screen: the time, the date and the battery in a white box, over a drawing of nested gray islands that fills the page"></td>
  </tr>
  <tr>
    <td>Home: take up again what you were reading or writing.</td>
    <td>Carta: read, underline, sign, and share the signed PDF.</td>
    <td>Lock screen: the sky of the home page, or one of 14 drawings.</td>
  </tr>
</table>

<sub>Screenshots taken on the tablet.</sub>

> [!WARNING]
> This is an experiment on one tablet, a Max Lumi 2 on firmware 4.2. Read [docs/safety.md](docs/safety.md) before you try it. There are no prebuilt images: each build needs a file from your own tablet that cannot be shared.

## Why a generic image is not enough

E-ink has to be told which pixels changed and how to move them. Onyx does that in a modified SurfaceFlinger, and a generic image replaces it with one that knows nothing about the panel. The system for every day rebuilds that half in AOSP and leaves the vendor half, and its Linux 4.19 kernel, alone. Onsager replaces those as well.

<p align="center">
  <img src="./assets/readme/frame-path.svg" width="100%" alt="App frames become damage rectangles, SurfaceFlinger composes them on the GPU and sends vendor command 0x802 to the composer, which drives the panel. Pen points become strokes in a transparent layer and use the fast DU waveform, while pages use AUTO.">
</p>

- **Partial updates.** The damage each app reports is carried to the panel as rectangles. When nothing changes, no update is sent.
- **One step instead of an animation.** The shade opens as a white page, a gesture redraws once, and dialogs have a black edge instead of a page turned gray behind them.
- **Still pages.** For the apps you choose, a page is shown only when it stops moving. Comics stop smearing.
- **Front light.** Android's brightness setting drives the panel light. A second control sets its warmth.
- **Pen.** Apps written with the Onyx SDK find the digitizer and the coordinate mapping they expect. While you write, the system draws the ink itself and holds back every other update until the pen rests.

How it was worked out, with formats and pitfalls: [docs/epdc.md](docs/epdc.md) and [docs/pen.md](docs/pen.md).

## Onsager, a kernel of our own

<table>
  <tr>
    <td width="36%"><img src="./assets/readme/boot.gif" alt="The tablet starts: the word Onsager melts into noise, then the noise cools and the spins form the word again, the spiral of Android 17 and the words powered by Android 17, Cinnamon Bun"></td>
    <td valign="top">
      <p>In 1944 Lars Onsager solved the two-dimensional Ising model: he found the exact temperature where noise becomes order. This tablet draws that model on its home, and now starts with it. The kernel has his name.</p>
      <p>Onyx builds its tablets on Linux 4.19, a version of 2018. Onsager is <b>Linux 7.4</b>, with drivers written here for what mainline does not know: the e-ink panel and its voltages, the live pen, the battery. Android 17 starts on it with our own vendor partition and <b>without any program of Onyx</b>. Only the tables that say how the ink moves are theirs, read from one's own tablet.</p>
      <p>The film is the same physics: each frame is a real simulation, in the 16 grays of the panel.</p>
    </td>
  </tr>
</table>

<p align="center"><img src="./assets/readme/speed.svg" width="100%" alt="Times as fast as the kernel of Onyx. New memory, 4 KB: 2.59 times, 1.7 μs with Onyx, 656 ns with Onsager; Waking up, tablet at rest: 2.54 times, 799 μs with Onyx, 315 μs with Onsager; Waking up, all cores busy: 1.93 times, 10.6 μs with Onyx, 5.5 μs with Onsager; Waking up for the pen, all cores busy: 1.92 times, 10.2 μs with Onyx, 5.3 μs with Onsager; Message and answer, one core: 1.75 times, 12 μs with Onyx, 6.89 μs with Onsager; New process, 16 MB: 1.36 times, 608 μs with Onyx, 446 μs with Onsager; Copying memory: 1.07 times, 5.3 GB/s with Onyx, 5.6 GB/s with Onsager; Reaching the memory: 1.05 times, 168 ns with Onyx, 161 ns with Onsager; Reading 4 KB of a file: 0.88 times, 1.17 μs with Onyx, 1.33 μs with Onsager; Message and answer, two cores: 0.79 times, 12.1 μs with Onyx, 15.2 μs with Onsager; Calling the kernel: 0.64 times, 189 ns with Onyx, 297 ns with Onsager"></p>

<p align="center"><img src="./assets/readme/start.svg" width="100%" alt="To the first program: 4.9 s with Onyx, 1.4 s with Onsager; On the disk: 41 MB with Onyx, 13 MB with Onsager; In memory: 72 MB with Onyx, 35 MB with Onsager"></p>

| What was done | Before | Now |
| --- | --- | --- |
| The grays of a page, by the GPU and no longer by the processor | 12 ms with Onyx | 5.7 ms |
| One frame of the panel, by the GPU too; one is due every 11.8 ms | 7.8 ms with Onyx | 1.6 ms |
| The line of the pen goes from the digitizer to the panel, without waiting for the app | 32.5 ms | 29 ms |
| Memory speeds up with the cores, and does not wait for traffic | 543 ns to reach it | 161 ns |
| The protection from Spectre v4 stays on, instead of two calls to the firmware at each system call. Onyx has none | 29.8 μs a call | 0.30 μs |
| Memory is given in blocks of 64 KB | 2.4 μs for 4 KB | 0.66 μs |
| The charge stops at 4.35 V: the bootloader left it free to go over | 4.42 V | 4.35 V |

<sub>Where it does not say Onyx, "before" is Onsager itself, at its first trials.</sub>

**Where it is now.** Onsager is under trial, started from the recovery slot. Panel, touch, pen, GPU, buttons, battery and charging work. Wi-Fi, Bluetooth, sound and front light do not yet, so the system for every day still runs on 4.19. Part of its smaller size and quicker start comes from the drivers that are still missing. How the numbers were taken, with the runs: [bench](bench).

## Carta, one app to read and write

Notebooks, PDF, EPUB and comics (CBZ) in one library. Books stay in the folders they are in, and notebooks are files in *Documents*. Nothing is sent anywhere.

<table>
  <tr>
    <td width="50%"><img src="./assets/screenshots/carta-note.png" alt="A notebook with squared paper: the magnetization of a magnet against temperature, drawn by hand"></td>
    <td width="50%"><img src="./assets/screenshots/carta-strip.png" alt="A vertical strip laid on the page in two columns, each cut between two panels"></td>
  </tr>
  <tr>
    <td>A notebook: blank, dots, squares, lines, music or guitar paper.</td>
    <td>A strip made for a phone, laid in columns.</td>
  </tr>
</table>

- **Sign and send.** Write on a PDF, then share it with signature and notes inside the page. The original is not touched. It is a signature made by hand, not a certified digital one.
- **The pen marks text.** Pass it over a line to underline or highlight it. All the marked passages are in one list.
- **Comics your way.** From left to right, from right to left, or downwards. Long vertical strips are recognised and laid in columns, two upright and three on the side, cut in the blank between two panels.
- **Chapters together.** The chapters of a series are one entry in the library, and at the end of one comes the next.
- **Neat shapes.** Hold the pen still at the end of a line, a circle, an ellipse or a rectangle, and it becomes a neat one. Undo gives back the one drawn by hand.
- **The way back.** After a link or a search, one touch returns to the page you left.

**Where the comics come from.** Manga is [Mihon](https://github.com/mihonapp/mihon) without its reader: it finds chapters and downloads them, and Carta opens them. PDFs downloaded by Telegram have their own page on the home. They are read and written on in a copy, and each change goes back to Telegram's file, unless both have changed.

## An interface for paper

The layout, the gestures and the dock are those of Android 17. What changes is what paper asks for: black and white instead of tints, lines instead of fills, rulers instead of sliders, pages instead of scrolling. A small black triangle marks what is chosen. The rules are in [DESIGN.md](DESIGN.md).

**A dock with the ink in it.** A swipe from the bottom brings it up, and one more goes home. A swipe over a third of the screen goes home at once, and holding at the end of it opens the recent apps. What counts is how far you go, not how fast. The drop button cleans the ghosts from the page, the one beside it turns the screen.

**A page for the ink.** In Settings, after Display, there is every knob of the engine: light and warmth, how dark the grays are, what is seen of something that moves and when it counts as still, when to clean the ghosts, the live line of the pen and its calibration, which apps show only still pages. One touch brings back the values made for e-ink. Six of them need Onsager, and show only there.

**The font you want.** In Settings, Display: Google Sans, Atkinson Hyperlegible, Sofia Sans, Literata or JetBrains Mono Nerd, for the whole system.

**Swipe to unlock, the way you hold it.** The tablet has no motion sensor, so the direction of the swipe sets the rotation. The bottom button wakes it up.

**Locked with the key, it is alone.** Wi-Fi and Bluetooth go off with the screen and come back when you wake the tablet, if they were on. When the screen goes off by itself they stay as they are, so a download can finish.

<table>
  <tr>
    <td width="50%" valign="top"><img src="./assets/screenshots/shade.png" alt="The shade: rulers for light, warmth and volume, and a table of commands drawn with thin lines"></td>
    <td width="50%"><img src="./assets/screenshots/ink.png" alt="Settings: the list on the left, the page of the ink on the right, a triangle beside the chosen entry"></td>
  </tr>
  <tr>
    <td>The shade, with commands of use on paper.</td>
    <td>Settings, with a page for the ink.</td>
  </tr>
</table>

**The drawings are physics.** They are the two-dimensional [Ising model](https://en.wikipedia.org/wiki/Ising_model) near its critical point, simulated on the tablet. On the home you see the spins, with a magnetic field that keeps the clock clear. The ink is laid in washes, darker where the black is wider. The lock screen is the same picture, to the dot, or one of [14 drawings](tools/drawings) from other models, in the 16 grays of the panel: branched flow, the standard map, spins with 16 states, the Hofstadter butterfly. The app *Lock screen* chooses. Each picture goes on from the one before. At boot the same model cools from noise to order, until the spins write the name of the kernel.

The interface speaks English and Italian.

## What works

| | State |
| --- | --- |
| Start, sleep, waking, lock screen | Works, starts in about a minute |
| Touch, gestures, dock, rotation by hand | Works |
| Panel: partial updates, cleaning, still pages | Works |
| Front light and its warmth | Works |
| Pen and live ink | Works. 371 updates recorded in a test, none lost |
| Carta: notebooks, PDF, EPUB, CBZ | Works |
| Wi-Fi | Works |
| Speaker | Works |
| Keyboard | Works |
| SELinux | Enforcing |
| Bluetooth | Turns on; no headset or keyboard tried yet |
| Microphone, headset | Not tried on Android 17 |
| Battery in sleep | About 1% an hour with the Wi-Fi on, one night. With the Wi-Fi off, not measured yet |
| Automatic rotation | The tablet has no motion sensor |

Onyx's apps are not part of this repository, and neither is any other Onyx file.

## Try it

You need a Max Lumi 2, a Linux PC with about 300 GB free and 64 GB of memory, and a full backup of your tablet.

```bash
export AOSP_ROOT=/path/to/aosp17            # a clean android17-qpr2-release checkout

android17/tools/webview.sh                  # only the WebView that is needed
carta/build.sh && mihon/build.sh            # Carta and Manga, optional
android17/tools/apps.sh                     # puts them in the image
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
| [`carta/`](carta) | Carta: notebooks, PDF, EPUB and comics |
| [`mihon/`](mihon) | Manga: Mihon only to find and download comics |
| [`packages/apps/BooxHome/`](packages/apps/BooxHome) | Home screen, lock screen, buttons of the shade |
| [`packages/apps/BooxWeb/`](packages/apps/BooxWeb) | A browser that turns the pages, with a view of only the text; PDFs open in Carta |
| [`packages/apps/BooxVoice/`](packages/apps/BooxVoice) | A recorder that writes what it hears while one speaks, Italian and English, without the network |
| [`packages/apps/BooxUi/`](packages/apps/BooxUi) | Type, menus and icons shared by the apps |
| [`tools/`](tools) | Temporary boot, waveform, quick reload |
| [`bench/`](bench) | The program that compares the two kernels, its runs and the charts |
| [`docs/`](docs) | [Hardware](docs/hardware.md) · [Panel](docs/epdc.md) · [Pen](docs/pen.md) · [Building](docs/building.md) · [Root](docs/root.md) · [Safety](docs/safety.md) |
| [`patches/`](patches), [`device/`](device/onyx/maxlumi2) | The first version, on Android 11. No longer developed |

## Next

Wi-Fi, sound and front light on Onsager, until it is the kernel of every day. Then pages instead of scrolling in every app, a book and a notebook side by side, and a longer life on battery. The steps are in the [roadmap](ROADMAP.md).

If you have another Boox, notes on how its panel differs are welcome in the issues.

## Thanks

To [Mihon](https://github.com/mihonapp/mihon) and the people who write it. It finds the manga of this tablet. We took out its reader and changed how it looks in black and white; all that finds, downloads and keeps the comics is their work (Apache 2.0). Please do not take problems with our version to them.

To [Paranoid Android](https://github.com/AOSPA), from which the Android 17 build takes the "keep awake" tile, the quieter screenshots and a few small fixes (Apache 2.0; the tile comes from CyanogenMod and LineageOS before that).

## License

[Apache 2.0](LICENSE), like the Android sources it patches. The [Sofia Sans](https://github.com/lettersoup/Sofia-Sans) fonts are under the [SIL Open Font License](packages/apps/BooxUi/OFL.txt). So is [Google Sans Flex](https://fonts.google.com/specimen/Google+Sans+Flex), used by the Android 17 build ([license](android17/device/onyx/maxlumi2/fonts/OFL.txt)), and so are the fonts that `fonts.sh` downloads.

The logo of Android 17 in the boot animation comes from the Android sources (Apache 2.0).

This is an independent project, not affiliated with Onyx International or Google. Boox and Android are trademarks of their owners.
