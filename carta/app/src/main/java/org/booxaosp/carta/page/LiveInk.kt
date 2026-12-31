package org.booxaosp.carta.page

import android.graphics.Color
import android.view.View
import java.io.File
import java.lang.reflect.Method

/** The ink that the system draws while the pen is still moving (android.onyx, only in our Android). */
object LiveInk {
    private const val FOUNTAIN = 1
    private const val STOP = 0
    private const val DRAWING = 2

    private val methods: Map<String, Method> = runCatching {
        Class.forName("android.onyx.ViewUpdateHelper").methods.associateBy { it.name }
    }.getOrDefault(emptyMap())

    /** Without it, or without the right to read the pen, the page draws the line by itself, later. */
    val available: Boolean by lazy { "setScreenHandWritingPenState" in methods && File("/dev/input/event3").canRead() }

    private fun call(name: String, vararg args: Any?) {
        runCatching { methods[name]?.invoke(null, *args) }
    }

    fun start(view: View, areas: IntArray, width: Float, even: Boolean) {
        if (!available) return
        call("setScreenHandWritingRegionLimit", view, areas)
        call("setScreenHandWritingRegionExclude", view, IntArray(0))
        call("setEnablePenSideButton", true)
        call("setStrokeColor", Color.BLACK)
        call("setStrokeStyle", if (even) 0 else FOUNTAIN)
        call("setStrokeWidth", width)
        call("setScreenHandWritingPenState", DRAWING)
    }

    fun stop() {
        if (available) call("setScreenHandWritingPenState", STOP)
    }
}
