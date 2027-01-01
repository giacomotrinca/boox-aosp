package org.booxaosp.carta.page

import android.graphics.Color
import android.graphics.Matrix
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.View
import java.io.File
import java.lang.reflect.Method

/**
 * The ink that the system draws while the pen is still moving, only in our Android. On the Onsager kernel the engine of the
 * panel reads the pen by itself: it only has to know where one writes, and how wide. Elsewhere it is android.onyx.PenInk.
 */
object LiveInk {
    private const val FOUNTAIN = 1
    private const val STOP = 0
    private const val DRAWING = 2
    private const val ENGINE = "boox.ink"
    private const val LONG = 2200f // the panel, that lies on its long side
    private const val SHORT = 1650f

    private val methods: Map<String, Method> = runCatching {
        Class.forName("android.onyx.ViewUpdateHelper").methods.associateBy { it.name }
    }.getOrDefault(emptyMap())

    /** Without it, or without the right to read the pen, the page draws the line by itself, later. */
    val available: Boolean by lazy { engine || "setScreenHandWritingPenState" in methods && File("/dev/input/event3").canRead() }

    private var socket: LocalSocket? = null
    private val engine: Boolean by lazy { "mapFromRawTouchPoint" in methods && connect() }
    private val teller by lazy { Handler(HandlerThread("LiveInk").apply { start() }.looper) }

    private fun connect(): Boolean {
        socket = runCatching { LocalSocket().apply { connect(LocalSocketAddress(ENGINE, LocalSocketAddress.Namespace.ABSTRACT)) } }.getOrNull()
        return socket != null
    }

    /** In order, and never from the thread of the page. If the composer has restarted it is a new engine: once more. */
    private fun tell(line: String) = teller.post {
        val bytes = (line + "\n").toByteArray()
        fun send() = runCatching { socket!!.outputStream.write(bytes) }.isSuccess
        if (!send()) {
            runCatching { socket?.close() }
            if (connect()) send()
        }
    }

    private fun call(name: String, vararg args: Any?) {
        runCatching { methods[name]?.invoke(null, *args) }
    }

    /** From the screen, as it is turned now, to the panel. */
    private fun toPanel(view: View) = Matrix().apply {
        when (view.display?.rotation) {
            Surface.ROTATION_90 -> Unit
            Surface.ROTATION_180 -> setValues(floatArrayOf(0f, -1f, LONG, 1f, 0f, 0f, 0f, 0f, 1f))
            Surface.ROTATION_270 -> setValues(floatArrayOf(-1f, 0f, LONG, 0f, -1f, SHORT, 0f, 0f, 1f))
            else -> setValues(floatArrayOf(0f, 1f, 0f, -1f, 0f, SHORT, 0f, 0f, 1f))
        }
    }

    /** The engine wants the map from the numbers of the pen to the panel, with the calibration: three points give it. */
    private fun penToPanel(panel: Matrix): FloatArray {
        val step = 10000f
        val at = floatArrayOf(0f, 0f, step, 0f, 0f, step)
        for (i in 0 until 6 step 2) {
            val to = FloatArray(2)
            call("mapFromRawTouchPoint", null, floatArrayOf(at[i], at[i + 1]), to)
            to.copyInto(at, i)
        }
        panel.mapPoints(at)
        return floatArrayOf((at[2] - at[0]) / step, (at[4] - at[0]) / step, at[0], (at[3] - at[1]) / step, (at[5] - at[1]) / step, at[1])
    }

    fun start(view: View, areas: IntArray, width: Float, even: Boolean) {
        if (!available) return
        if (engine) {
            val panel = toPanel(view)
            val at = IntArray(2).also(view::getLocationOnScreen)
            val rects = FloatArray(areas.size) { areas[it].toFloat() + at[it and 1] }
            panel.mapPoints(rects)
            for (i in rects.indices step 4) for (k in i..i + 1) if (rects[k] > rects[k + 2]) {
                rects[k] = rects[k + 2].also { rects[k + 2] = rects[k] }
            }
            val n = areas.size / 4
            tell((listOf("on") + penToPanel(panel).toList() + listOf(width, if (even) 1 else 0, n) + rects.toList()).joinToString(" "))
            return
        }
        call("setScreenHandWritingRegionLimit", view, areas)
        call("setScreenHandWritingRegionExclude", view, IntArray(0))
        call("setEnablePenSideButton", true)
        call("setStrokeColor", Color.BLACK)
        call("setStrokeStyle", if (even) 0 else FOUNTAIN)
        call("setStrokeWidth", width)
        call("setScreenHandWritingPenState", DRAWING)
    }

    /** For the rubber: no line, but the panel is ready when the pen comes near, as when one writes. */
    fun wake(view: View) {
        if (available && engine) start(view, IntArray(4), 1f, true) else stop()
    }

    fun stop() {
        if (!available) return
        if (engine) tell("off") else call("setScreenHandWritingPenState", STOP)
    }
}
