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
    val grid = TilePacker(columns)
    return ids.associateWith { grid.place(span(it)) }
}

private class TilePacker(columns: Int) {
    private val cols = columns.coerceAtLeast(1)
    private val taken = ArrayList<BooleanArray>()

    private fun free(x: Int, y: Int, w: Int, h: Int): Boolean {
        for (row in y until y + h) {
            val cells = taken.getOrNull(row) ?: continue
            for (col in x until x + w) if (cells[col]) return false
        }
        return true
    }

    fun next(span: TileSpan): TileCell {
        val w = span.w.coerceIn(1, cols)
        val h = span.h.coerceIn(1, TileSpan.MaxHeight)
        var y = 0
        while (true) {
            for (x in 0..cols - w) if (free(x, y, w, h)) return TileCell(x, y, w, h)
            y++
        }
    }

    fun place(span: TileSpan): TileCell {
        val spot = next(span)
        while (taken.size < spot.y + spot.h) taken += BooleanArray(cols)
        for (row in spot.y until spot.y + spot.h) {
            for (col in spot.x until spot.x + spot.w) taken[row][col] = true
        }
        return spot
    }
}

/**
 * Each insertion point depends only on the tiles preceding it. Probe those prefixes once
 * at pickup, so moving neighbours never change the targets under a stationary finger.
 */
internal class FavouriteMove(
    private val order: List<String>,
    val id: String,
    columns: Int,
    span: (String) -> TileSpan,
) {
    private val others = order - id
    private val insertions = buildList {
        val grid = TilePacker(columns)
        val size = span(id)
        for (other in others) {
            add(grid.next(size))
            grid.place(span(other))
        }
        add(grid.next(size))
    }
    private val home = insertions[order.indexOf(id)]

    // Removing a short tile can pull a tall neighbour across the grid, making the
    // slot directly below unreachable by insertion. Equal footprints can rotate
    // in their original positions without disturbing anything outside the column.
    private val column = run {
        val cells = packTiles(order, columns, span)
        order.indices.associateBy { cells.getValue(order[it]) }.filterKeys {
            it.x == home.x && it.w == home.w && it.h == home.h && it.w < columns
        }
    }
    private val slots = (insertions + column.keys).distinct()
    private var target = home

    val preview: List<String>
        get() {
            if (target == home) return order
            val row = column.keys.indexOf(target)
            if (row < 0) return others.toMutableList().apply { add(insertions.indexOf(target), id) }

            val shifted = column.values.map { order[it] }.toMutableList()
            shifted.remove(id)
            shifted.add(row, id)
            return order.toMutableList().apply {
                column.values.forEachIndexed { i, position -> this[position] = shifted[i] }
            }
        }

    /** Travel in cell pitches from pickup. Only a change of visible slot earns a haptic. */
    fun moveBy(dx: Float, dy: Float): Boolean {
        val x = home.x + dx
        val y = home.y + dy
        fun distanceSquared(slot: TileCell): Float {
            val horizontal = slot.x - x
            val vertical = slot.y - y
            return horizontal * horizontal + vertical * vertical
        }
        // Several indices can put a wide tile in the same gap. Prefer its original
        // order when dragged home, and keep the current slot around the midpoint.
        var best = home
        var distance = distanceSquared(home)
        for (slot in slots) {
            val d = distanceSquared(slot)
            if (d < distance) {
                best = slot
                distance = d
            }
        }
        if (distanceSquared(target) - distance <= .16f) return false
        target = best
        return true
    }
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
