# Roadmap

Since 28 December 2026 the project is on Android 17. What was made for Android 11 has been brought over, except the taskbar, now that of Android 17, and the Gasometer, whose place has been taken by the Ising model.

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
- [x] The same for manga: our Mihon leaves the last chapter and its cover where the home can read them, so the home needs no root
- [x] Comics: while a page of Mihon scrolls the panel waits, then draws it once; a full refresh every five times (`persist.boox.epdc.still`)
- [ ] Screenshots come out sideways and squeezed
- [x] A library with covers, the last book as a strip above them, and a section for the PDFs of Telegram, changes included
- [x] Comics of Telegram in Manga, as they arrive; files renamed and deleted from both libraries
- [x] Shade with commands of use on paper: new note, last book, recorder, screenshot
- [ ] A blinking cursor sends the whole page to the panel twice a second
- [x] Waking up and unlocking draw the page once each, with no flashes in between
- [x] Light and warmth are the same after a lock and after a restart of the system
- [x] The dock of Android 17, always on the home: apps, panel cleaning, rotation; light and warmth above it
- [x] The screen reacts to touch again after sleep (tried with the charger in, to be confirmed on battery)

## 2. E-ink Center

One page for everything that concerns the screen. It is in Settings, under Ink.

**For the whole tablet**

- [x] Light and warmth
- [ ] Warmth that follows the sunset
- [x] Ghost cleaning: every N pages, on waking up, or now, also from the dock
- [x] Pen: delay before the page is redrawn
- [x] The font of the whole system, chosen in Settings
- [ ] Physical button: what a long press does, for example a blank sheet
- [ ] Root: which apps have it

**For each app**

- [x] Only still pages, for apps that smear while they scroll
- [ ] Screen mode: quality, balanced, fast (now one for the whole tablet)
- [ ] Contrast: light grays made black, thicker text
- [ ] Pages instead of scrolling (step 3)
- [ ] Allowed to run in the background or not

## 3. Pages, not scrolling

- [ ] In any app, a flick moves by one screen with a single redraw
- [ ] A line that marks where the previous screen ended
- [ ] Off for maps, drawing and games, chosen in the E-ink Center

## 4. Two pages at once

- [ ] Book on one side and notebook on the other, in landscape, from one touch on the home
- [ ] Writing over anything: the current screen becomes a sheet, saved as PDF next to the notes

## 5. Reading and writing app

- [x] One app for books, PDF, comics and notebooks, made for this screen and this pen: [Carta](carta)
- [x] A PDF signed by hand and shared with the signature in the page
- [x] Files stay ordinary files, in ordinary folders

## 6. Manga

- [x] Mihon with an interface made for this tablet, in [mihon/](mihon), only to find and download: black and white with no animations, lists that turn a page at a time
- [x] Comics are read in Carta: strips laid in columns and cut between the panels, chapters one after the other
- [x] The Manga word of the home opens it, if it is installed
- [x] Direction of reading kept for each title
- [ ] The number of columns chosen by hand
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

- [x] What keeps the tablet awake at night, measured: the Wi-Fi woke it 280 times an hour. Locked with the key, Wi-Fi and Bluetooth now go off
- [ ] The same night with the Wi-Fi off, measured
- [ ] Screen on and nothing moving: a thread of the display driver (`crtc_event`) takes a tenth of a processor core. It needs a kernel of ours
- [ ] Notes and books synchronized with a computer, without a cloud
- [ ] Audio, Wi-Fi and Bluetooth tested in depth
- [x] A keyboard for paper: the one of Android with keys drawn by a line, black icons, no pop-ups at each touch, accents first when an Italian vowel is held

## Test round

Repeated on every image before it is called good, most of it by a script. Last one: 28 December 2026, Android 17, connected by USB.

| What | Result |
|---|---|
| Start after a restart, SELinux enforcing, services, Wi-Fi | pass, about a minute |
| Sleep, lock screen, unlock, a new drawing each time | pass |
| Light and warmth dragged from the shade, read from the lamp | pass, the shade stays open |
| Shade opened with a finger from both sides | pass |
| Swipes of six lengths and speeds from the lower edge | pass |
| The same swipes inside a comic that fills the screen | pass, the page does not turn |
| Every icon of the dock, just after a restart, with the recent apps never opened | pass |
| Cleaning from the dock, on the home and in an app | pass, one flash |
| Turning the screen from the dock | pass |
| Last note, book and comic from the home | pass |
| Live ink against the panel updates | pass, 0 lost of 371, 5 ms typical, 10 ms at worst |
| Keyboard in a search field | pass |
| Speaker | pass, by ear |
| Ink settings kept after a restart | pass |
| Apps, files, permissions and settings brought over from the previous trial | pass, except the list of the dock, which had to be made again |

Still to do:

- [ ] A night on battery: touch, light and level in the morning
- [ ] Bluetooth and wired headset, recording from an app
- [ ] The whole system in each of the fonts to choose from
- [ ] The three kinds of image, compared by eye
