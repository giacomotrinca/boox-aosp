package org.booxaosp.carta.page

import kotlin.math.abs

/** How a comic goes on: to the right, to the left as in Japan, or down, in long strips made for a telephone. */
enum class Way {
    RIGHT, LEFT, DOWN;

    companion object {
        /** As long as nobody has chosen: down, if most pages are strips. [pages] are heights, for a width of one. */
        fun guess(pages: List<Float>) = if (pages.count { it > LONG } * 2 > pages.size) DOWN else RIGHT

        /** A page of paper is one and a half. */
        private const val LONG = 2.2f
    }
}

/** A page that goes down, and how much of it is above the screen. */
data class Spot(val page: Int, val top: Float)

/** Pages one below the other, as wide as the screen. [tall] is the height of each as it is drawn. */
class Column(private val screen: Float, private val count: Int, private val tall: (Int) -> Float) {
    fun limit(page: Int) = maxOf(0f, tall(page) - screen)

    /** A screen further, leaving a line of what was there, then the next page. Null where the comic ends. */
    fun step(from: Spot, forward: Boolean): Spot? {
        val limit = limit(from.page)
        val top = from.top.coerceIn(0f, limit)
        val to = (top + if (forward) screen * .9f else screen * -.9f).coerceIn(0f, limit)
        if (abs(to - top) >= NEAR) return Spot(from.page, to)
        val next = from.page + if (forward) 1 else -1
        return if (next !in 0 until count) null else Spot(next, if (forward) 0f else limit(next))
    }

    /** The part of the page that is still below the screen, from 0 to 1. The same on a screen of another width. */
    fun rest(at: Spot): Float {
        val limit = limit(at.page)
        val top = at.top.coerceIn(0f, limit)
        return if (limit - top < NEAR) 0f else 1 - (top + screen) / tall(at.page)
    }

    fun top(page: Int, rest: Float) = ((1 - rest) * tall(page) - screen).coerceIn(0f, limit(page))

    companion object {
        /** Not worth a redraw, and as good as arrived. */
        private const val NEAR = 8f

        /** A page only a little longer than the screen is better seen whole. */
        fun isStrip(w: Float, h: Float, width: Int, height: Int) = h * width > w * height * 1.3f
    }
}
