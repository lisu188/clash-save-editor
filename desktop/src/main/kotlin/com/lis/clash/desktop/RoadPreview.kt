package com.lis.clash.desktop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope

/** Edges reached by each supported road or dirt track. Keeps the map and swatches consistent. */
internal fun roadEdges(id: Int) =
  when (id) {
    819,
    834,
    849 -> "SE"
    820,
    835,
    850 -> "WS"
    821,
    836,
    852 -> "NE"
    822,
    837,
    854 -> "WN"
    823,
    832,
    833,
    838,
    845,
    846,
    855,
    in 880..882 -> "NS"
    824,
    830,
    831,
    839,
    847,
    848,
    856,
    in 877..879 -> "WE"
    825,
    840,
    857 -> "NSE"
    826,
    841,
    858 -> "NSW"
    827,
    842,
    859 -> "WNE"
    828,
    843,
    860 -> "WSE"
    829,
    844,
    861 -> "NWSE"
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
    949,
    953 -> "S"
    950,
    954 -> "N"
    951,
    955 -> "W"
    952,
    956 -> "E"
    else -> ""
  }

internal fun DrawScope.drawRoad(id: Int, x: Float, y: Float, cell: Float) {
  val center = Offset(x + cell / 2, y + cell / 2)
  val edges = roadEdges(id)
  val track = id in 949..956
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
