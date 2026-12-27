# Roadmap

Each step is one system image, tried on the tablet before the next one starts. Things that live in an app can be updated without a new image.

## 1. Solid base

- [x] Ink that follows the pen, with page redraws held back while writing
- [x] Sleeping page and lock screen on the power button
- [x] One home screen only, no warning at startup
- [x] Boot logo made of still frames
- [x] Root for apps, asked and granted on the tablet
- [x] Status bar and shade redrawn for a 13-inch page

## Next image

- [x] The last book read and its page on the home and lock screens, wherever it was opened
- [ ] The same for manga: `booxsud` passes the home the last chapter and its cover from Mihon, and nothing else, so the home needs no root
- [x] Comics: while a page of Mihon scrolls the panel waits, then draws it once; a full refresh every five times (`persist.boox.epdc.still`)
- [ ] Screenshots come out sideways and squeezed
- [x] A library with covers, the last book as a strip above them, and a section for the PDFs of Telegram, changes included
- [x] Comics of Telegram in Manga, as they arrive; files renamed and deleted from both libraries
- [x] Shade with commands of use on paper: new note, last book, recorder, screenshot
- [ ] A blinking cursor sends the whole page to the panel twice a second
- [x] Waking up and unlocking draw the page once each, with no flashes in between
- [x] Light and warmth are the same after a lock and after a restart of the system
- [x] A black dock on the home: light, warmth, apps, rotation, Wi-Fi, settings, panel cleaning
- [x] The screen reacts to touch again after sleep (tried with the charger in, to be confirmed on battery)

## 2. E-ink Center

One page of our own for everything that concerns the screen, in the style of the home screen. Reached from the home, from quick settings, and by holding an app's name for the settings of that app.

**For the whole tablet**

- [ ] Light and warmth, with warmth that follows the sunset
- [ ] Ghost cleaning: every N pages, on waking up, or now
- [ ] Pen: delay before the page is redrawn
- [ ] Sleeping page: book cover, last note, or the day's appointments
- [ ] Physical button: what a long press does, for example a blank sheet
- [ ] Root: which apps have it

**For each app**

- [ ] Screen mode: quality, balanced, fast
- [ ] Contrast: light grays made black, thicker text
- [ ] Pages instead of scrolling (step 3)
- [ ] Allowed to run in the background or not

It needs a small service in the system that knows which app is in front and tells SurfaceFlinger what to do. The page itself is part of `BooxHome`.

## 3. Pages, not scrolling

- [ ] In any app, a flick moves by one screen with a single redraw
- [ ] A line that marks where the previous screen ended
- [ ] Off for maps, drawing and games, chosen in the E-ink Center

## 4. Two pages at once

- [ ] Book on one side and notebook on the other, in landscape, from one touch on the home
- [ ] Writing over anything: the current screen becomes a sheet, saved as PDF next to the notes

## 5. Reading and writing app

- [ ] One app for books, PDF and notebooks, made for this screen and this pen
- [ ] Files stay ordinary files, in ordinary folders

## 6. Manga

- [x] Mihon with an interface made for this tablet, in [mihon/](mihon): strips laid in columns and cut between the panels, two pages in landscape, black and white with no animations, lists that turn a page at a time
- [x] The Manga word of the home opens it, if it is installed
- [ ] Settings of the reader kept for each title: columns, contrast
- [x] Next chapter, zoom, facing pages shifted by one, rotation and downloading a chapter, tried on the tablet
- [ ] Long chapters and other sources, for longer

## 7. Voice

A recorder for lessons, meetings and conversations that writes what it hears, in Italian and English, with nothing sent anywhere. It uses [whisper.cpp](https://github.com/ggml-org/whisper.cpp).

- [x] Text on the page while one speaks, also with the screen off: ten seconds of speech are written in five by the `small` model
- [x] The sound is kept, a touch on a paragraph plays it from there
- [x] A recording cut short by a dead battery is saved and its text completed at the next start
- [x] Moments marked while recording, paragraphs corrected by hand, search in all recordings
- [ ] Who is speaking
- [ ] One hour on battery, measured

## 8. Daily use

- [ ] Battery life in sleep, measured, then improved
- [ ] Notes and books synchronized with a computer, without a cloud
- [ ] Audio, Wi-Fi and Bluetooth tested in depth
- [x] A keyboard for paper: the one of Android with keys drawn by a line, black icons, no pop-ups at each touch, accents first when an Italian vowel is held

## Test round

Repeated on every image before it is called good. Last one: 27 December 2026, on a new image, connected by USB.

| What | Result |
|---|---|
| Lock and unlock six times in a row, light and warmth read from the kernel each time | pass |
| Panel updates counted from wake to home: one on waking, one on unlocking | pass |
| Light and warmth restored after a restart of the Android side, starting from wrong values | pass |
| Every app with an icon opens; no crash, no "not responding" | pass, 12 of 12 |
| Keyboard: letters, capitals, numbers, held accents, suggestions, emoji | pass |
| Full image with all of the above | installed; first start in 54 s, then two ordinary reboots |
| Light and warmth after a cold start, touch, home | pass |
| Apps, files, permissions and Wi-Fi brought over from the previous trial | pass |
| Rotation, shade, quick settings | pass |
| Each command of the shade | pass |
| A PDF of Telegram: opened, underlined, closed | pass, its file is up to date 3 s later |
| The same file changed on both sides | pass, both are kept |
| Files that arrive, are renamed or deleted, in both libraries | pass, seen within 5 s |
| Wi-Fi and Bluetooth off and on, also while locking | pass, network back in 5 s |
| Kernel logs of the previous boots | no panics |
| Microphone | works as speech recognition source; still to be tried from an ordinary app |
| Boot animation | crashes only when libraries are tried with `hot-lib.sh`, not on a real boot |

Still to do, they need the tablet in hand or a new image:

- [ ] Sleep on battery for an hour, then touch, light and battery level
- [ ] Speaker, headset and recording from an app
- [ ] Pen: pressure, eraser, palm
