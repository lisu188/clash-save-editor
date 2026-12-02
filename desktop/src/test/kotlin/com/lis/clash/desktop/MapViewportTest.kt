package com.lis.clash.desktop

import androidx.compose.ui.geometry.Offset
import com.lis.clash.editor.*
import kotlin.test.*

class MapViewportTest {
    @Test fun `rectangular map hit testing keeps physical 100 tile row stride`() {
        val viewport = MapViewport(10f, 20f, 30f)
        assertEquals(207, viewport.tileAt(95f, 55f, rows = 20, columns = 40))
        assertNull(viewport.tileAt(19f, 35f))
        assertNull(viewport.tileAt(421f, 35f, rows = 20, columns = 40))
        assertNull(viewport.tileAt(21f, 231f, rows = 20, columns = 40))
    }

    @Test fun `zoom keeps tile under pointer and pan translates hit test`() {
        val viewport = MapViewport(10f, 20f, 30f)
        val slot = viewport.tileAt(95f, 55f)
        val zoomed = viewport.zoom(2f, 95f, 55f)
        assertEquals(slot, zoomed.tileAt(95f, 55f))
        assertEquals(slot, zoomed.pan(200f, -20f).tileAt(295f, 35f))
    }

    @Test fun `brush segments follow tile boundaries and clip to the active rectangle`() {
        val viewport = MapViewport(10f, 20f, 30f)
        // The line from column 0 row 0 to column 3 row 1 crosses the row boundary inside column 2.
        val start = Offset(21f, 31f)
        val end = Offset(59f, 48f)
        val crossed = listOf(0, 1, 2, 102, 103)
        assertEquals(crossed, viewport.tilesAlong(start, end, rows = 2, columns = 4).toList())
        assertEquals(crossed.reversed(), viewport.tilesAlong(end, start, rows = 2, columns = 4).toList())
        assertEquals(setOf(100, 101, 102, 103), viewport.tilesAlong(Offset(-30f, 45f), Offset(80f, 45f), 2, 4))
        assertEquals(emptySet(), viewport.tilesAlong(Offset(-30f, 50f), Offset(80f, 50f), 2, 4))
        assertEquals(setOf(0, 101), viewport.tilesAlong(Offset(25f, 35f), Offset(35f, 45f), 2, 4))
    }

    @Test fun `fit is centered and zoom bounds are enforced`() {
        val viewport = MapViewport.fit(1000f, 600f, 20, 40)
        assertEquals(500f, viewport.x + 20 * viewport.cellSize, .01f)
        assertEquals(300f, viewport.y + 10 * viewport.cellSize, .01f)
        assertEquals(72f, viewport.zoom(1000f, 0f, 0f).cellSize)
        assertEquals(2f, viewport.zoom(.0001f, 0f, 0f).cellSize)
    }

    @Test fun `selection uses sparse physical id instead of displayed list row`() {
        val selected = RecordId(RecordKind.ARMY, 37)
        val entity = EntitySnapshot(selected, "Sparse army", 2, 7, 0, 0, emptyList())
        val snapshot = DocumentSnapshot("Test", 100, 100, emptyList(), emptyList(), listOf(entity), 0, false, emptyList())
        assertTrue(physicalSelectionExists(selected, snapshot))
        assertFalse(physicalSelectionExists(RecordId(RecordKind.ARMY, 0), snapshot))
        assertEquals(147190 + 37 * 725, recordByteRange(selected).first)
        assertFalse(physicalSelectionExists(selected, snapshot.copy(entities = emptyList())))
        assertTrue(physicalSelectionExists(selected, snapshot.copy(revision = 2)))
    }
}
