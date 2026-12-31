# Carta, the look of Boox AOSP

One look for home, shade, settings, keyboard, Carta, Manga, PaperHub, Voice and Web. It is drawn for a 13.3" e-ink panel:
1650 × 2200, sixteen greys, no colour, a redraw that is slow and leaves ghosts.

## Rules

1. **One gesture, one redraw.** No animations, ripples or scrolling: pages. What follows the finger is only a number or the notch.
2. **Lines, not fills.** Nothing turns black because it was touched or chosen: a black block takes long to draw and leaves
   its ghost when it goes. Black areas are only content (the sky of the home, covers, drawings).
3. **The notch says "here".** A black triangle, the only sign of choice in the system: under the chosen word of a row,
   at the left edge of the chosen line of a list, below a ruler where the value is.
4. **Rulers, not sliders.** Light, warmth, volume, pages: a line with ticks and the notch, the name on the left and the
   number on the right. Dragging changes the number; the page changes when the finger is lifted.
5. **The edges turn the page.** 14 % of the width on each side, 170 dp at most. All the rest is for the hands and for the menu.
   A comic read to the left exchanges the two sides; one read downwards goes on a screen at a time, also from top and bottom. A strip made for a telephone is laid in columns, two upright and three on the side, cut in the blank between two panels; it is recognised by itself.
6. **Nothing asks after a mark.** Pen, colour, kind of underlining are chosen once and stay.

## Measures

| What | Value |
|---|---|
| Lines and frames | 1.5 dp, black, square corners |
| Main key or field | 3 dp frame |
| Grid | multiples of 4 dp; 48 dp at the sides of a page |
| Notch | 22–24 dp wide, 11–22 dp high |
| Touch targets | 64 dp, never less than 48 |

## Greys

The panel driver keeps the four high bits. Use 0, 255, or `k·16 + 4` with k from 1 to 14, so that a grey stays the one
that was chosen: disabled text `#B4B4B4`, hints `#747474`, pressed `#C4C4C4`. Text is black. Never use alpha to make a grey.

## Type

Atkinson Hyperlegible Next everywhere (OFL), 400 and 600 only; size makes the order, not weight. Who chooses another font
in Settings gets it in our apps too: wider fonts are made smaller so that they take the same room. Titles begin with a
capital and have no full stop at the end.

## Where it lives

`packages/apps/BooxUi` (Java views: `Type`, `Menu`, `Bar`, `Notch`), `carta/…/ui/Look.kt` and `Kit.kt`,
`paperhub/…/ui/ink`, `presentation-core/…/ink` in the patch of Mihon, `EinkSliders.kt` in SystemUI,
`paper_*.xml` in LatinIME.
