package xyz.draumaz.hearth.ui.home

import xyz.draumaz.hearth.data.TileSpan

/** Where a favourite sits on Home's cell grid: column [x], row [y], [w] cells wide, [h] rows tall. */
data class TileCell(val x: Int, val y: Int, val w: Int, val h: Int)

/**
 * Packs [ids], in order, onto a grid [columns] cells wide, as a home screen packs widgets: each
 * goes in the first spot, row by row, where it fits, so a small tile after a tall one tucks in
 * beside it rather than starting a new row. A tile wider than the grid is narrowed to fit.
 */
fun packTiles(ids: List<String>, columns: Int, span: (String) -> TileSpan): Map<String, TileCell> {
    val cols = columns.coerceAtLeast(1)
    val taken = ArrayList<BooleanArray>()
    fun free(x: Int, y: Int, w: Int, h: Int): Boolean {
        for (row in y until y + h) {
            val cells = taken.getOrNull(row) ?: continue
            for (col in x until x + w) if (cells[col]) return false
        }
        return true
    }
    val placed = LinkedHashMap<String, TileCell>()
    for (id in ids) {
        val s = span(id)
        val w = s.w.coerceIn(1, cols)
        val h = s.h.coerceIn(1, TileSpan.MaxHeight)
        var y = 0
        var spot: TileCell? = null
        while (spot == null) {
            for (x in 0..cols - w) if (free(x, y, w, h)) { spot = TileCell(x, y, w, h); break }
            y++
        }
        while (taken.size < spot.y + h) taken += BooleanArray(cols)
        for (row in spot.y until spot.y + h) for (col in spot.x until spot.x + w) taken[row][col] = true
        placed[id] = spot
    }
    return placed
}

/** How many rows [cells] fill. */
fun rowsOf(cells: Collection<TileCell>): Int = cells.maxOfOrNull { it.y + it.h } ?: 0

// Both layouts share membership. Unpinning on either side removes a device from both.
internal fun expandedOrder(pinned: List<String>, saved: List<String>): List<String> {
    val remaining = pinned.toMutableSet()
    return saved.filter { remaining.remove(it) } + remaining
}

internal fun expandedSpan(id: String, columns: Int): TileSpan = when (id.substringBefore('.')) {
    "lock" -> TileSpan(columns, 1)
    "light", "fan" -> if (columns >= 4) TileSpan(2, 2) else TileSpan.Default
    else -> TileSpan.Default
}
