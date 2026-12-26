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
- [ ] A blinking cursor sends the whole page to the panel twice a second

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

## 6. Daily use

- [ ] Battery life in sleep, measured, then improved
- [ ] Notes and books synchronized with a computer, without a cloud
- [ ] Audio, Wi-Fi and Bluetooth tested in depth
