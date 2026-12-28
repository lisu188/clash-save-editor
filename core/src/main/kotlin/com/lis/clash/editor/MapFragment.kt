package com.lis.clash.editor

/**
 * A rectangular snapshot held only inside this editor. Coordinates below are relative to its top
 * left.
 */
class MapFragment
internal constructor(
  val columns: Int,
  val rows: Int,
  cells: List<Cell>,
  entities: List<EntitySnapshot>,
  internal val original: ByteArray,
  internal val rules: FacDocument,
  internal val encoding: String,
) {
  data class Cell(
    val row: Int,
    val column: Int,
    val terrain: Int?,
    val overlay: Int?,
    val road: Int?,
    val trap: Int?,
  )

  val cells: List<Cell> = java.util.Collections.unmodifiableList(cells)
  val entities: List<EntitySnapshot> = java.util.Collections.unmodifiableList(entities)

  data class Layers(
    val terrain: Boolean = true,
    val overlays: Boolean = true,
    val roads: Boolean = true,
    val traps: Boolean = true,
  )
}
