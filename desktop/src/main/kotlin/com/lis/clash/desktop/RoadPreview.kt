package com.lis.clash.desktop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope

/** Edges reached by each supported road or dirt track. Keeps the map and swatches consistent. */
internal fun roadEdges(id: Int) =
  when (id) {
    866 -> "NS"
    867 -> "WE"
    868 -> "SE"
    869 -> "WSE"
    870 -> "WS"
    871 -> "NSE"
    872 -> "NWSE"
    873 -> "NSW"
    874 -> "NE"
    875 -> "WNE"
    876 -> "WN"
    949 -> "S"
    950 -> "N"
    951 -> "W"
    952 -> "E"
    else -> ""
  }

internal fun DrawScope.drawRoad(id: Int, x: Float, y: Float, cell: Float) {
  val center = Offset(x + cell / 2, y + cell / 2)
  val edges = roadEdges(id)
  val track = id in 949..952
  val width = maxOf(1f, cell * if (track) .17f else .29f)
  if (edges.isEmpty()) {
    drawCircle(Color(0xffe6c594), width / 2, center)
    return
  }
  for (border in listOf(true, false)) for (edge in edges) {
    val end =
      when (edge) {
        'N' -> Offset(center.x, y)
        'S' -> Offset(center.x, y + cell)
        'W' -> Offset(x, center.y)
        else -> Offset(x + cell, center.y)
      }
    val color =
      if (border) Color(0xFF574A3B) else if (track) Color(0xFFC18958) else Color(0xFFE4CCAB)
    val weight = if (border) width * 1.35f else width
    drawLine(color, end, center, weight, StrokeCap.Butt)
    drawCircle(color, weight / 2, center)
  }
}
