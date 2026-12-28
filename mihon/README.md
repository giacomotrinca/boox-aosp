# Mihon, for paper

[Mihon](https://github.com/mihonapp/mihon) v0.21.3 with a new reader and a new face for this screen. It installs as **Manga** (`app.mihon.boox`) next to the ordinary Mihon and leaves it alone. This is not an official version: please do not report its faults to the Mihon project.

**The reader** never scrolls. It lays out a whole sheet, and the panel draws it once.

- A long strip is laid in columns as wide as a phone, two upright and three on the side (one to four, as you like). It is cut in the blank between two panels, so that a panel stays whole; long blanks are shortened.
- Pages are shown one at a time, two with the tablet on its side, from the right or from the left, with the cover alone. A wide page takes the sheet for itself, and pairs can be shifted by one.
- The page and the length of the chapter are always along the bottom edge.
- The next sheet is ready before it is asked for.
- Three levels of contrast, for pale scans.
- Touch the sides to turn, the middle for the commands. Two fingers or a double touch to enlarge.

**Comics from a chat.** Choose the folder in *Settings, Comics from Telegram*, and what is downloaded there enters the library by itself while one looks. Each file has its own cover. Hold it to rename or delete it: title and number come from its name, and how far one has read goes along. On our build the home app offers that folder, with only the comics in it (`ChatComics` in [`BooxHome`](../packages/apps/BooxHome)), since Telegram's own is closed to other apps.

**The rest** is black on white with no shades, waves or animations. The five sections are words along the bottom edge, the last manga read is at the top of the library, and every list turns a page at each stroke of the finger. The settings are one page, with what is of use here.

**A manga** has its cover and its story on one side and its chapters on the other, on whole pages. It opens where one has stopped, with the next chapter in black; a slider goes through the pages of a long series, and one touch turns the order around.

**The sources** have one search for all of them at the top. Their catalogues turn page by page like everything else, with as many covers as fit on the sheet.

| File | Content |
| --- | --- |
| `mihon.patch` | Our changes, on top of tag `v0.21.3` |
| `build.sh` | Takes the sources, applies the patch, builds |

In the patched tree the reader is in `app/…/ui/reader/viewer/sheet/` and what draws the interface is in `presentation-core/…/ink/`.

To bring a library over, use Mihon's own backup: *More, Data and storage, Create backup* in one, *Restore* in the other.

Mihon is under the Apache 2.0 license, and so are these changes.
