# Voice

Records a lesson, a meeting or a conversation and writes it down while it happens, on the tablet and without the network: the app does not even ask for the Internet permission.

- `Scribe` records and writes, in a foreground service. One thread listens, `Cutter` divides the sound where one takes a breath (5 to 13 seconds), another thread writes the pieces in order.
- `Whisper` holds the models, 8-bit versions of [whisper.cpp](https://github.com/ggml-org/whisper.cpp)'s: `small` for the text, `base` when more than 45 seconds of sound are waiting. What `base` wrote is written again by `small` when the recording ends.
- `Take` is a recording. The text is an ordinary file in `Voce/`, with the time of each paragraph; the sound (AAC, 14 MB an hour) and the rest are in `Voce/.data/`.
- `Pages` shows whole pages instead of scrolling, `Wave` adds a bar a second: the panel redraws only what is new.

Measured on the Max Lumi 2, four Cortex-A73 cores at 2 GHz, for 10 seconds of speech:

| Model | Time | Italian |
|---|---|---|
| `base`, 5 bits | 5.4 s for any length up to 30 s | names and joined words often wrong |
| `base`, 8 bits | 2.2 s | the same |
| `small`, 8 bits | 5 s | good |

Short pieces get a shorter audio context (`audio_ctx`), which is where most of the time is saved.

See [building.md](../../../docs/building.md) to build it.
