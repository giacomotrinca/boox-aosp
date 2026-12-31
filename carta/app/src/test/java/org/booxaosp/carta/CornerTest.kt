package org.booxaosp.carta

import org.booxaosp.carta.doc.Corner
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.DeflaterOutputStream

class CornerTest {
    private fun stream(text: String, packed: Boolean = true): ByteArray {
        val body = if (packed) ByteArrayOutputStream().also { o -> DeflaterOutputStream(o).use { it.write(text.toByteArray()) } }.toByteArray() else text.toByteArray()
        return "7 0 obj\r\n<</Length ${body.size}${if (packed) "/Filter/FlateDecode" else ""}>>stream\r\n".toByteArray() + body + "\r\nendstream\r\nendobj\r\n".toByteArray()
    }

    private fun shape(f: String, points: String) = "q\n0 0 0 rg\n/FXE1 gs q 0 0 0 rg 0 w .5 0 0 .5 0 $f cm $points l f Q\nQ\n"
    private fun read(vararg parts: ByteArray) = Corner.read(ByteBuffer.wrap(parts.fold(ByteArray(0)) { a, b -> a + b }))

    @Test fun `a page as usual needs no moving, a turned or a cut one does`() {
        val found = read(
            stream("BT (some text) Tj ET"),
            stream(shape("420.945", "0 841.89 m 20009.277 841.89 l 1.0004639 841.89 l 0 -19155.497")),
            stream(shape("297.638", "0 0 m 0 20009.277 l 0 2.0009277 l 19997.387 0")),
            stream(shape("350", "60 780 m 20060 780 l 63 780 l 60 -19220"), packed = false),
        )
        assertEquals(setOf(0, 1, 2), found.keys)
        val moves = (0..2).map { found.getValue(it).run { listOf(right(.5f), down(.5f)) } }
        listOf(listOf(0f, 0f), listOf(0f, 297.638f), listOf(30f, -40f)).flatten().zip(moves.flatten()).forEach { (a, b) -> assertEquals(a, b, .001f) }
    }

    @Test fun `a file without the shape, or cut short, says nothing`() {
        assertEquals(emptyMap<Int, Corner>(), read())
        assertEquals(emptyMap<Int, Corner>(), read(stream("0 0 m 1 1 l S")))
        assertEquals(emptyMap<Int, Corner>(), read("<</Length 90>>stream".toByteArray()))
        assertEquals(emptyMap<Int, Corner>(), read("<</Length 0>>stream\r\n".toByteArray()))
    }
}
