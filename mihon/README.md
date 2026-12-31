# Mihon, for paper

[Mihon](https://github.com/mihonapp/mihon) v0.21.3 with a new face for this screen, only to find and download comics. It installs as **Manga** (`app.mihon.boox`) next to the ordinary Mihon and leaves it alone. This is not an official version: please do not report its faults to the Mihon project.

**It has no reader.** Here one looks for comics and downloads them; they are read in [Carta](../carta), with the books. Touch a chapter: if it is on the tablet Carta opens it, if not it is downloaded. Below the chapters there is always the next one to take. History, the settings for reading and the last manga read have gone with the reader.

**Comics from a chat.** Choose the folder in *Settings, Comics from Telegram*, and what is downloaded there enters the library by itself while one looks. Each file has its own cover. Hold it to rename or delete it: title and number come from its name. Touch it to read it in Carta, which keeps a copy of its own and takes CBZ and EPUB. On our build the home app offers that folder, with only the comics in it (`ChatComics` in [`BooxHome`](../packages/apps/BooxHome)), since Telegram's own is closed to other apps.

**The rest** is black on white with no shades, waves or animations. The four sections are words along the bottom edge, and every list turns a page at each stroke of the finger. The settings are one page, with what is of use here.

**A manga** has its cover and its story on one side and its chapters on the other, on whole pages. It opens where one has stopped downloading, with the next chapter in black; a slider goes through the pages of a long series, and one touch turns the order around.

**The sources** have one search for all of them at the top. Their catalogues turn page by page like everything else, with as many covers as fit on the sheet.

| File | Content |
| --- | --- |
| `mihon.patch` | Our changes, on top of tag `v0.21.3` |
| `removed.txt` | The files of Mihon that we leave out: those of its reader |
| `build.sh` | Takes the sources, applies the patch, takes out those files, builds |

In the patched tree the way to Carta is `app/…/util/system/Carta.kt` and what draws the interface is in `presentation-core/…/ink/`.

To bring a library over, use Mihon's own backup: *More, Data and storage, Create backup* in one, *Restore* in the other.

Mihon is under the Apache 2.0 license, and so are these changes.
