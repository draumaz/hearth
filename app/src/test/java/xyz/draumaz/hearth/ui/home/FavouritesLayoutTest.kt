package xyz.draumaz.hearth.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test
import xyz.draumaz.hearth.data.TileSpan

class FavouritesLayoutTest {
    @Test fun expandedLightsShareTheRowAboveAFullWidthLock() {
        val ids = listOf("light.lamp", "light.fairy", "lock.front")
        val expanded = packTiles(ids, 4) { expandedSpan(it, 4) }
        assertEquals(TileCell(0, 0, 2, 2), expanded[ids[0]])
        assertEquals(TileCell(2, 0, 2, 2), expanded[ids[1]])
        assertEquals(TileCell(0, 2, 4, 1), expanded[ids[2]])
        assertEquals(TileSpan.Default, expandedSpan(ids[0], 2))
        assertEquals(TileSpan(6, 1), expandedSpan(ids[2], 6))
    }

    @Test fun expandedOrderingKeepsNewPinsAndDropsRemovedOnes() {
        val phone = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), expandedOrder(phone, listOf("b", "removed", "a")))
        assertEquals(phone, expandedOrder(phone, emptyList()))
    }

    private fun pack(columns: Int, vararg tiles: Pair<String, TileSpan>) =
        packTiles(tiles.map { it.first }, columns) { id -> tiles.first { it.first == id }.second }

    @Test fun defaultTilesFillTwoAcross() {
        val p = pack(4, "a" to TileSpan.Default, "b" to TileSpan.Default, "c" to TileSpan.Default)
        assertEquals(TileCell(0, 0, 2, 1), p["a"])
        assertEquals(TileCell(2, 0, 2, 1), p["b"])
        assertEquals(TileCell(0, 1, 2, 1), p["c"])
    }

    @Test fun smallTilesTuckBesideATallOne() {
        val p = pack(4, "tall" to TileSpan(2, 2), "x" to TileSpan.Default, "y" to TileSpan.Default)
        assertEquals(TileCell(0, 0, 2, 2), p["tall"])
        assertEquals(TileCell(2, 0, 2, 1), p["x"])
        assertEquals(TileCell(2, 1, 2, 1), p["y"])
        assertEquals(2, rowsOf(p.values))
    }

    @Test fun aGapEarlierInTheGridIsFilledFirst() {
        val p = pack(4, "a" to TileSpan(3, 1), "wide" to TileSpan(4, 1), "one" to TileSpan(1, 1))
        assertEquals(TileCell(0, 1, 4, 1), p["wide"])
        assertEquals(TileCell(3, 0, 1, 1), p["one"])
    }

    @Test fun tooWideIsNarrowedToTheGrid() {
        val p = pack(4, "a" to TileSpan(9, 1))
        assertEquals(TileCell(0, 0, 4, 1), p["a"])
    }

    @Test fun nothingPacksToNoRows() {
        assertEquals(0, rowsOf(pack(4).values))
    }
}
