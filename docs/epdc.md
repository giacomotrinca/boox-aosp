# The panel

The Onyx path to the panel is split in two. The vendor partition has a modified composer and `libsdmcore`. The system partition has a modified SurfaceFlinger, `libgui` and framework. A generic system image keeps the first half and loses the second.

## Waveform

The kernel loads the waveform from `/waveform/eink_waveform.wbf`, in the root of the system image. Without it the panel does not work. The file belongs to the panel of your tablet: `tools/extract-waveform.sh` copies it from your own dump. In the image it needs the SELinux label `rootfs`.

## Command 0x802

SurfaceFlinger adds one command to the standard `IComposerClient` queue, after `SELECT_DISPLAY` and before present:

```text
0x802 << 16 | length
n
n × { left, top, right, bottom, mode }
```

Coordinates are those of the panel. The vendor side takes at most eight rectangles and clips them to the panel, but the driver does not check them: ours are never empty and are aligned to 16 pixels.

| Mode | Waveform | Use |
| --- | --- | --- |
| 1 | DU | Black and white, fast: live ink |
| 2 | GU | |
| 4 | A2 | Animation. Works, but looks bad |
| 5 | AUTO | Default. In fact always the waveform with 16 grays |
| 6 | REGAL | |
| 8 | DU4 | Four grays, fast: what moves |
| 98 | GC | Full refresh, used for the first frame |

Measured on the tablet at 22 degrees, with `debug_level` of `/sys/class/sepdc/debug` (the driver then logs each drawing with its waveform):

| Mode | Waveform in the file | Frames at 75 Hz | Time | Grays |
| --- | --- | --- | --- | --- |
| 5, 2 | 2 | 33 | 0.44 s | 16 |
| 6, 9 | 4, always on the whole panel | 33 | 0.44 s | 16 |
| 8 | 7 | 21 | 0.28 s | 0, 5, 10, 15 |
| 1 | 1 | 19 | 0.25 s | 0, 15 |

It takes longer in the cold: below 18 degrees about twice as much.

**The driver cuts, it does not round.** It takes the luminance (77 R + 151 G + 28 B) and keeps the four high bits. A gray is safe in the middle of its step: `16 k + 4`.

**A waveform does nothing on a gray that it does not know.** With DU a pixel that should become gray stays as it was, but the driver takes it as drawn and skips it from then on: letters keep dirty edges until a full refresh. The frame must be rounded to the grays of the waveform before it is sent. `SkiaRenderEngine` does it when `DisplaySettings::grays` is set.

**Changes pile up.** A pixel that is being drawn cannot be drawn again. The driver puts the new frame in a queue and tries it again whenever something ends: 60 frames at 4 per second became 269 drawings with 16 grays, up to 14 at a time, and 60 with DU.

So what changes again within 0.4 seconds is moving, and gets a fast waveform and few grays. When it stops, it is composed again with all of them: where rounding had changed the gray the driver finds a difference, and draws only that. `plan()` in `Epdc.cpp` decides before the frame is composed.

## From damage to rectangles

1. Each app tells which part of its buffer changed. `BufferLayer::getScreenDamage()` maps it to the screen, including buffers that come already rotated.
2. The composition engine collects it into the dirty region of the display.
3. `Output::postFramebuffer()` turns it into panel coordinates.
4. `Composer::queueEpdcUpdate()` picks the waveform and queues the command. If the region is empty, it sends nothing.

Software-drawn surfaces used to report everything as changed. `Surface::queueBuffer()` now passes on the area that was locked for drawing.

## Always the GPU

The kernel driver copies a panel-sized image from any plane it is given. If a layer is smaller, it reads out of bounds and the kernel panics (`onyx_epdc_buf_put_queue`). Hardware composition therefore stays off and the only plane is the full-screen one.

## Sleep

The panel keeps its last image without power. Android 11 has a hook to delay the screen going off, but cancels the wait right after asking for it. The patch in `DisplayPowerController` makes it wait, and `EinkSleepScreen` uses that time (two seconds at most) to let the home app draw the page that stays on the panel. The fade to black is removed.

## Boot animation

The panel is mounted sideways, 2200x1650 for a 1650x2200 page. Until `system_server` sets a projection, `DisplayDevice` used the sides as they are on the panel, so the animation came out cut and changed size after two seconds. The defaults now follow the way the panel is mounted.

The film (`bootanimation/make.py`) lasts as long as a normal start, 9.4 seconds, at 3 frames per second, with the four grays of DU4; only the last frame has all of them. If Android is ready before its end, the player shows what is left in three frames instead of cutting it. Its last frame stays on the panel through `FallbackHome`, and the sky of the home page begins from it, dot for dot. The lock screen shows the same sky, with the time in the same place.

## Properties

They are read at every frame and can be changed from `adb shell`.

### Android 17

Those that begin with `persist` outlive a restart. Settings > Ink writes them.

| Property | Default | Meaning |
| --- | --- | --- |
| `persist.boox.epdc.motion` | 4 | What is seen of something that moves: 4 = four grays, 2 = black and white, 16 = every gray, 0 = nothing until it stops |
| `persist.boox.epdc.clean` | 0 | Full refresh every N pages; 0 = every 5, only for the apps shown a still page at a time; -1 = never |
| `persist.boox.epdc.clean_wake` | false | Full refresh with the first page after sleep |
| `persist.boox.epdc.pen_ms` | 600 | How long the rest is held back after the pen last drew |
| `persist.boox.epdc.still.PACKAGE` | false, true for Mihon | The pages of this app are shown only when they stop moving |
| `debug.boox.epdc.mode` | 5 | Waveform of what is still, -1 for no updates |
| `debug.boox.epdc.refine_ms` | 250 | How long after the last fast drawing the grays are put back |
| `debug.boox.epdc.ink` | 1 | Waveform for live ink, -1 for the normal one |
| `debug.boox.epdc.partial` | true | false sends the whole screen every time |
| `debug.boox.epdc.still_ms` | 140 | How long a page must stay still to be shown |
| `debug.boox.epdc.still_max` | 1500 | A page that never stops is shown anyway after this time |
| `debug.boox.epdc.calm_ms` | 800 | After waking up and unlocking, how long to wait for still pages |
| `debug.boox.epdc.log` | false | Logs every update |

A full refresh on request is transaction 1048 of SurfaceFlinger (`service call SurfaceFlinger 1048`). The button in the dock and the tile in the shade use it.

**There are two internal displays.** The vendor composer reports the panel, layer stack 0, and an empty one, layer stack 1. Both are composed when a repaint is asked for, and for a while the empty one could take the request meant for the panel: the page held back was not shown, the one drawn fast never got its grays back. It also cleared the note of what the pen had drawn. `isPanel()` in `Output.cpp` tells them apart. After it, 24 scrolls out of 24 end with all the grays.

**The container of the ink has no buffer.** While one writes, the stroke lives in a layer named `BooxInk` with a parent that holds nothing. SurfaceFlinger reports that parent as changed all over, without a buffer of its own. Counted as damage, it covers the whole screen, the update is taken for a page and is held back until the pen rests: the stroke breaks, then appears whole. `FrameDamage` therefore ignores an ink layer without a buffer. Before that, 35 updates out of 695 were lost; after it, none out of 371.

### Android 11

They are read at every frame and can be changed from `adb shell`:

| Property | Default | Meaning |
| --- | --- | --- |
| `debug.boox.epdc.mode` | 5 | Normal waveform, -1 for no updates |
| `debug.boox.epdc.ink` | 1 | Waveform for live ink, -1 for the normal one |
| `debug.boox.epdc.ink_ms` | 600 | How long the rest is held back after the pen last drew |
| `debug.boox.epdc.partial` | 1 | 0 sends the whole screen every time |
| `debug.boox.epdc.gc` | 0 | Full refresh every N frames |
| `debug.boox.epdc.fast` | -1 | Waveform for bursts of large updates |
| `debug.boox.epdc.log` | 0 | Logs the damage of each layer |
