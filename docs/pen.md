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
- strokes go to a transparent layer above the page, named `BooxInk`, drawn without antialiasing;
- SurfaceFlinger recognizes frames where only that layer changed and sends them with the DU waveform;
- 450 ms after the pen rests, the layer is cleared: by then the app has drawn its own stroke.
