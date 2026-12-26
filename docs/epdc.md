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
| 5 | AUTO | Default |
| 6 | REGAL | |
| 98 | GC | Full refresh, used for the first frame |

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

## Properties

They are read at every frame and can be changed from `adb shell`:

| Property | Default | Meaning |
| --- | --- | --- |
| `debug.boox.epdc.mode` | 5 | Normal waveform, -1 for no updates |
| `debug.boox.epdc.ink` | 1 | Waveform for live ink, -1 for the normal one |
| `debug.boox.epdc.partial` | 1 | 0 sends the whole screen every time |
| `debug.boox.epdc.gc` | 0 | Full refresh every N frames |
| `debug.boox.epdc.fast` | -1 | Waveform for bursts of large updates |
| `debug.boox.epdc.log` | 0 | Logs the damage of each layer |
