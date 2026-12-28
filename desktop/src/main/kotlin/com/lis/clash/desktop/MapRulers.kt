package com.lis.clash.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.lis.clash.mapColumn
import com.lis.clash.mapRow

/** Zero-based physical coordinates, with sparse ticks when the zoom is too low for every number. */
@Composable
internal fun MapRulers(viewport: MapViewport, rows: Int, columns: Int, hovered: Int?) {
  val measures = rememberTextMeasurer(cacheSize = 110)
  val style =
    MaterialTheme.typography.labelSmall.copy(
      fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
    )
  val colors = MaterialTheme.colorScheme
  Canvas(Modifier.fillMaxSize()) {
    val west = 23.dp.toPx()
    val north = 19.dp.toPx()
    val cell = viewport.cellSize
    drawRect(colors.surfaceContainerHigh, size = Size(size.width, north))
    drawRect(colors.surfaceContainerHigh, size = Size(west, size.height))
    for (horizontal in listOf(true, false)) {
      val start = if (horizontal) west else north
      val length = if (horizontal) size.width else size.height
      val axis = if (horizontal) viewport.x else viewport.y
      val max = if (horizontal) columns else rows
      val cursor = hovered?.let { if (horizontal) mapColumn(it) else mapRow(it) }
      val spacing = if (horizontal) 20.dp.toPx() else 15.dp.toPx()
      val stride = listOf(1, 2, 5, 10, 20, 25, 50, 100).firstOrNull { it * cell >= spacing } ?: 100
      clipRect(
        if (horizontal) west else 0f,
        if (horizontal) 0f else north,
        if (horizontal) size.width else west,
        if (horizontal) north else size.height,
      ) {
        for (i in 0 until max) {
          val origin = start + axis + i * cell
          if (origin + cell < start || origin > length) continue
          val active = i == cursor
          val tick = if (horizontal) Offset(origin, north) else Offset(west, origin)
          if (active)
            drawRect(
              colors.primary,
              if (horizontal) Offset(origin, 0f) else Offset(0f, origin),
              if (horizontal) Size(cell, north) else Size(west, cell),
            )
          if (i % stride != 0) continue
          val center =
            if (horizontal) Offset(origin + cell / 2, north / 2)
            else Offset(west / 2, origin + cell / 2)
          drawLine(
            colors.outlineVariant,
            tick,
            tick - if (horizontal) Offset(0f, 4.dp.toPx()) else Offset(4.dp.toPx(), 0f),
          )
          val layout = measures.measure(i.toString(), style)
          val middle = if (horizontal) center.x else center.y
          val half = if (horizontal) layout.size.width / 2f else layout.size.height / 2f
          if (middle - half < start || middle + half > length) continue
          drawText(
            layout,
            color = if (active && stride == 1) colors.onPrimary else colors.onSurface,
            topLeft = center - Offset(layout.size.width / 2f, layout.size.height / 2f),
          )
        }
      }
    }
  }
}
