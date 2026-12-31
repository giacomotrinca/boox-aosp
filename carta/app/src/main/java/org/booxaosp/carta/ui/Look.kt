package org.booxaosp.carta.ui

import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.booxaosp.carta.R
import org.booxaosp.carta.page.Grays

/** The measures of the whole system, see DESIGN.md. Black, white, one gray for the second line of a text. */
object Look {
    val Ink = Color.Black
    val Paper = Color.White

    // Grays that the panel shows whole, without dots, see Grays
    private fun gray(level: Int) = Grays.code(level).let { Color(it, it, it) }
    val Soft = gray(3)
    val Unread = gray(9)
    val Marker = gray(12)

    /** What an A4 page leaves free on a panel of 3:4, and as much as a finger needs: 11.5 mm. */
    val Strip = 71.dp
    val Line = 1.5.dp
    val Icon = 35.dp
    val Edge = 48.dp

    /** The font chosen in the Settings of our system, or the one it comes with. */
    private const val CHOSEN = "ink-chosen"
    private val chosen = Typeface.create(CHOSEN, Typeface.NORMAL) != Typeface.DEFAULT

    @OptIn(ExperimentalTextApi::class)
    private val family = FontFamily(listOf(400, 500, 600).map {
        if (chosen) Font(DeviceFontFamilyName(CHOSEN), FontWeight(it))
        else Font(R.font.atkinson, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    })

    private fun style(size: Int, weight: Int = 400, line: Float = 1.3f, color: Color = Ink) = TextStyle(
        fontFamily = family, fontSize = size.sp, fontWeight = FontWeight(weight), lineHeight = (size * line).sp, color = color,
        platformStyle = PlatformTextStyle(includeFontPadding = false), fontFeatureSettings = "tnum",
    )

    val Title = style(34, 600, 1.15f)
    val Tab = style(30)
    val TabOn = style(30, 600)
    val Body = style(23)
    val Strong = style(23, 600)
    val Note = style(20, color = Soft)
    val Number = style(24, 600)
}

/** One stroke, on a grid of 24. From Lucide (ISC). */
object Icons {
    private fun of(d: String, width: Float = 1.7f) = ImageVector.Builder(defaultWidth = Look.Icon, defaultHeight = Look.Icon, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(addPathNodes(d), stroke = SolidColor(Color.Black), strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()

    val Back = of("m15 18-6-6 6-6")
    val Right = of("M5 12h14M12 5l7 7-7 7")
    val Left = of("M19 12H5M12 19l-7-7 7-7")
    val Down = of("M12 5v14M19 12l-7 7-7-7")
    val Return = of("M9 14 4 9l5-5M20 20v-7a4 4 0 0 0-4-4H4")
    val Erase = of("M21 21H8a2 2 0 0 1-1.4-.6l-4-4a2 2 0 0 1 0-2.8l10-10a2 2 0 0 1 2.8 0l6 6a2 2 0 0 1 0 2.8L13 21M5.1 11.1l8.8 8.8")
    val Lasso = of("M7 22a5 5 0 0 1-2-4M3.3 14A6.8 6.8 0 0 1 2 10c0-4.4 4.5-8 10-8s10 3.6 10 8-4.5 8-10 8a12 12 0 0 1-5-1M5 18a2 2 0 1 0 0-4 2 2 0 0 0 0 4z")
    val Undo = of("M9 14 4 9l5-5M4 9h10.5a5.5 5.5 0 0 1 0 11H11")
    val Redo = of("m15 14 5-5-5-5M20 9H9.5a5.5 5.5 0 0 0 0 11H13")
    val More = of("M5 12h.01M12 12h.01M19 12h.01", 2.6f)
    val Plus = of("M5 12h14M12 5v14")
    val Search = of("M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16zM21 21l-4.3-4.3")
    val Close = of("M18 6 6 18M6 6l12 12")
}
