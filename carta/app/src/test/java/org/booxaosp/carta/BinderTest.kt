package org.booxaosp.carta

import org.booxaosp.carta.data.Binder
import org.booxaosp.carta.data.Mark
import org.booxaosp.carta.data.Paper
import org.booxaosp.carta.data.Stroke
import org.booxaosp.carta.data.Style
import org.booxaosp.carta.doc.ComicDoc
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BinderTest {
    @get:Rule val folder = TemporaryFolder()

    private val line = Stroke(1.15f, floatArrayOf(10f, 20f, .5f, 30.25f, 40f, .75f))

    @Test fun `a notebook comes back as it was written`() {
        val file = File(folder.root, "a.carta")
        Binder(file, "Prova").run {
            val first = add(0, Paper.GRID)
            add(1, Paper.STAFF)
            sheet(first.id).strokes = listOf(line)
            save()
        }
        val b = Binder(file, "")
        assertEquals("Prova", b.title)
        assertEquals(listOf(Paper.GRID, Paper.STAFF), b.leaves.map { it.paper })
        assertArrayEquals(line.points, b.sheet(b.leaves[0].id).strokes.single().points, .01f)
        assertEquals(listOf(b.leaves[0].id), b.written())
    }

    @Test fun `sheets that were not opened survive a save`() {
        val file = File(folder.root, "a.carta")
        Binder(file, "x").run { source = "f"; sheet("1").strokes = listOf(line); sheet("chapter/2 é").marks = listOf(Mark(Style.WAVE, 3, 9, "testo", emptyList())); touch(); save() }
        Binder(file, "x").run { sheet("3").strokes = listOf(line); touch(); save() }
        val b = Binder(file, "x")
        assertEquals(setOf("1", "chapter/2 é", "3"), b.written().toSet())
        b.sheet("chapter/2 é").marks.single().run { assertEquals(Style.WAVE, style); assertEquals("testo", text); assertEquals(3, start); assertEquals(9, end) }
    }

    @Test fun `an emptied sheet is forgotten and a removed page can return`() {
        val file = File(folder.root, "a.carta")
        val b = Binder(file, "x")
        val leaf = b.add(0, Paper.DOTS)
        b.add(1, Paper.DOTS)
        b.sheet(leaf.id).strokes = listOf(line)
        b.save()
        b.restore(1, b.remove(0))
        b.save()
        assertEquals(1, Binder(file, "").sheet(leaf.id).strokes.size)
        b.sheet(leaf.id).strokes = emptyList()
        b.touch()
        b.save()
        assertTrue(Binder(file, "").written().isEmpty())
    }

    @Test fun `a failed save is tried again and leaves the old file`() {
        val file = File(folder.root, "a.carta")
        Binder(file, "x").run { add(0, Paper.BLANK); save() }
        val before = file.readBytes()
        val b = Binder(file, "x")
        b.add(1, Paper.BLANK)
        val block = File(file.path + ".new").apply { mkdirs() }
        assertThrows(java.io.IOException::class.java) { b.save() }
        assertArrayEquals(before, file.readBytes())
        block.delete()
        b.save()
        assertEquals(2, Binder(file, "").leaves.size)
    }

    @Test fun `lines, shapes and distances`() {
        assertTrue(Stroke.crosses(0f, 0f, 10f, 10f, 0f, 10f, 10f, 0f))
        assertFalse(Stroke.crosses(0f, 0f, 10f, 0f, 0f, 5f, 10f, 5f))
        assertEquals(5f, Stroke.distance(5f, 5f, 0f, 0f, 10f, 0f), .001f)
        val square = floatArrayOf(0f, 0f, 50f, 0f, 50f, 50f, 0f, 50f)
        assertTrue(line.inside(square))
        assertFalse(line.moved(100f, 0f).inside(square))
    }

    @Test fun `pages in the order of a person`() {
        assertEquals(listOf("c1/2.jpg", "c1/10.jpg", "c2/1.jpg", "c10/1.jpg"), listOf("c10/1.jpg", "c1/10.jpg", "c2/1.jpg", "c1/2.jpg").sortedWith(ComicDoc::natural))
        assertEquals(1, ComicDoc.sample(.6f))
        assertEquals(2, ComicDoc.sample(.5f))
        assertEquals(4, ComicDoc.sample(.2f))
    }
}
