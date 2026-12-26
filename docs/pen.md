# The pen

## Standard apps

The digitizer works as an ordinary Android stylus. The patch in `TouchInputMapper` rotates its axes together with the screen.

## Apps written with the Onyx SDK

They ignore the standard events for drawing, and expect three things from the system:

1. **The device node.** They open `/dev/input/event3` themselves. `ueventd.rc` gives it to the group `oem_2970`, and `ProcessList` adds that group to the Onyx note and reader apps only. The node has the pen alone, no touch and no keys. Groups 2901 to 2909 are already taken by the vendor.
2. **The class `android.onyx.ViewUpdateHelper`.** They look it up by name to turn digitizer points into view coordinates. Ours is written from scratch, with the part of the interface they use.
3. **Ink while the pen moves.** They draw a stroke only when the pen is lifted, because they count on the system to show it in the meantime.

## Live ink

> Not yet tested on the tablet.

`android.onyx.PenInk` runs inside the app that is being written in:

- a thread reads the digitizer while the app says it is ready to draw, and only inside the area it declares;
- strokes go to transparent layers above the page, named `BooxInk`, drawn without antialiasing;
- SurfaceFlinger sends what those layers changed with the DU waveform, and holds back everything else: the app redraws the whole page at every stroke, and the panel cannot do that and follow the pen;
- 400 ms after the pen rests, the layers are hidden, and 600 ms after the last ink the page is sent once, already complete.

## Two things that made it slow

Both were found by tracing a stroke with `atrace`:

- **One layer as large as the screen.** Before and after drawing, the CPU caches are cleaned for the whole buffer, six times per frame: 35 ms, more than a frame of the panel. The layers are now tiles of 448 pixels, created where the pen goes.
- **The page redrawn at every stroke**, often several times. In the first test there were 363 full-screen updates for 160 updates of ink. Hence the rule above.
