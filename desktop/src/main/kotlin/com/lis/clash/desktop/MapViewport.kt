package com.lis.clash.desktop

import androidx.compose.ui.geometry.Offset
import kotlin.math.floor
import kotlin.math.min

/** Screen coordinates are column/x and row/y; DAT storage always has 100 cells per row. */
data class MapViewport(val cellSize: Float = 8f, val x: Float = 24f, val y: Float = 24f) {
    fun tileAt(screenX: Float, screenY: Float, rows: Int = 100, columns: Int = 100): Int? {
        val column = floor((screenX - x) / cellSize).toInt()
        val row = floor((screenY - y) / cellSize).toInt()
        return if (row in 0 until rows && column in 0 until columns) row * 100 + column else null
    }

    fun tilesAlong(start: Offset, end: Offset, rows: Int, columns: Int): Set<Int> {
        val touched = tileAt(start.x, start.y, rows, columns)
        if (touched != null && touched == tileAt(end.x, end.y, rows, columns)) return setOf(touched)
        val startColumn = (start.x.toDouble() - x) / cellSize
        val startRow = (start.y.toDouble() - y) / cellSize
        val deltaColumn = (end.x.toDouble() - start.x) / cellSize
        val deltaRow = (end.y.toDouble() - start.y) / cellSize
        // Between consecutive grid crossings the whole segment lies in the same tile.
        val crossings = mutableListOf(0.0, 1.0)
        fun addCrossings(origin: Double, delta: Double, limit: Int) {
            if (delta == 0.0) return
            for (boundary in 0..limit) {
                val fraction = (boundary - origin) / delta
                if (fraction > 0.0 && fraction < 1.0) crossings.add(fraction)
            }
        }
        addCrossings(startColumn, deltaColumn, columns)
        addCrossings(startRow, deltaRow, rows)
        crossings.sort()
        return buildSet {
            fun addAt(fraction: Double) {
                val column = floor(startColumn + fraction * deltaColumn).toInt()
                val row = floor(startRow + fraction * deltaRow).toInt()
                if (row in 0 until rows && column in 0 until columns) add(row * 100 + column)
            }
            addAt(0.0)
            for (i in 1 until crossings.size) {
                if (crossings[i - 1] < crossings[i]) addAt((crossings[i - 1] + crossings[i]) / 2)
            }
            addAt(1.0)
        }
    }

    fun zoom(factor: Float, anchorX: Float, anchorY: Float): MapViewport {
        val size = (cellSize * factor).coerceIn(2f, 72f)
        val ratio = size / cellSize
        return MapViewport(size, anchorX - (anchorX - x) * ratio, anchorY - (anchorY - y) * ratio)
    }

    fun pan(dx: Float, dy: Float) = copy(x = x + dx, y = y + dy)

    companion object {
        fun fit(width: Float, height: Float, rows: Int, columns: Int): MapViewport {
            val size = min((width - 48f) / columns.coerceAtLeast(1), (height - 48f) / rows.coerceAtLeast(1)).coerceIn(2f, 72f)
            return MapViewport(size, (width - columns * size) / 2f, (height - rows * size) / 2f)
        }
    }
}
