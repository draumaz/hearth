package xyz.draumaz.hearth.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test fun fastDragPreviewsEveryCrossingAndCanReverseImmediately() {
        val order = listOf("a", "b", "c", "d")
        val move = FavouriteMove(order, "a", 4) { TileSpan.Default }
        assertFalse(move.moveBy(.95f, 0f))
        assertTrue(move.moveBy(1.1f, 0f))
        assertEquals(listOf("b", "a", "c", "d"), move.preview)
        assertTrue(move.moveBy(2f, 1f))
        assertEquals(listOf("b", "c", "d", "a"), move.preview)
        assertTrue(move.moveBy(0f, 0f))
        assertEquals(order, move.preview)
    }

    @Test fun shortTilesTradePlacesInEitherDirectionBesideATallDoor() {
        val order = listOf("lamp", "door", "fairy")
        fun span(id: String) = if (id == "door") TileSpan(2, 2) else TileSpan.Default
        for ((id, dy) in listOf("lamp" to 1f, "fairy" to -1f)) {
            val move = FavouriteMove(order, id, 4, ::span)
            assertTrue(move.moveBy(.03f, .7f * dy))
            assertEquals(listOf("fairy", "door", "lamp"), move.preview)
            assertEquals(TileCell(2, 0, 2, 2), packTiles(move.preview, 4, ::span)["door"])
            assertFalse(move.moveBy(0f, dy))
            assertTrue(move.moveBy(0f, 0f))
            assertEquals(order, move.preview)
        }
    }

    @Test fun verticalDragShiftsOnlyTheTilesCrossedInThatColumn() {
        val order = listOf("a", "b", "c", "d", "e", "f")
        val move = FavouriteMove(order, "b", 4) { TileSpan.Default }
        assertTrue(move.moveBy(0f, 2f))
        assertEquals(listOf("a", "d", "c", "f", "e", "b"), move.preview)
        assertTrue(move.moveBy(0f, 1f))
        assertEquals(listOf("a", "d", "c", "b", "e", "f"), move.preview)
    }

    @Test fun hoveringNearMidpointDoesNotRepeatedlyChangeSlots() {
        val move = FavouriteMove(listOf("a", "b"), "b", 2) { TileSpan.Default }
        assertFalse(move.moveBy(0f, -.54f))
        assertTrue(move.moveBy(0f, -.61f))
        for (y in listOf(-.6f, -.51f, -.47f, -.5f)) assertFalse(move.moveBy(0f, y))
        assertEquals(listOf("b", "a"), move.preview)
        assertTrue(move.moveBy(0f, -.4f))
    }

    @Test fun fullWidthTileMovesBetweenRowsEvenWithItsCenterOverTheGutter() {
        val order = listOf("lock", "a", "b", "c", "d")
        fun span(id: String) = if (id == "lock") TileSpan(4, 1) else TileSpan.Default
        val move = FavouriteMove(order, "lock", 4, ::span)
        assertTrue(move.moveBy(0f, 1f))
        val cells = packTiles(move.preview, 4, ::span)
        assertEquals(TileCell(0, 1, 4, 1), cells["lock"])
        assertEquals(0, cells.getValue("b").y)
        assertFalse(move.moveBy(0f, 1f))
        assertTrue(move.moveBy(0f, 2f))
        assertEquals(2, packTiles(move.preview, 4, ::span).getValue("lock").y)
        assertTrue(move.moveBy(0f, 0f))
        assertEquals(order, move.preview)
    }

    @Test fun previewsMatchPackedPositionsAcrossMixedSizesWithoutChangingTheOriginal() {
        val ids = listOf("small", "tall", "wide", "square", "short")
        val sizes = listOf(TileSpan(1, 1), TileSpan(2, 3), TileSpan(5, 1), TileSpan(2, 2), TileSpan.Default)
        fun span(id: String) = sizes[ids.indexOf(id)]
        for (columns in listOf(2, 4, 6)) for (id in ids) {
            val order = ids.toMutableList()
            val move = FavouriteMove(order, id, columns, ::span)
            val start = packTiles(ids, columns, ::span).getValue(id)
            for (index in ids.indices) {
                val expected = (ids - id).toMutableList().apply { add(index, id) }
                val target = packTiles(expected, columns, ::span).getValue(id)
                move.moveBy((target.x - start.x).toFloat(), (target.y - start.y).toFloat())
                assertEquals(target, packTiles(move.preview, columns, ::span)[id])
                assertEquals(ids - id, move.preview - id)
                assertEquals(ids, order)
            }
        }
    }
}
