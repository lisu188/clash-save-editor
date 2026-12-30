package com.lis.clash.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lis.clash.editor.rmg.*
import com.lis.clash.editor.rmg.Layout as MapLayout

@Composable
internal fun GeneratorChoice(
  title: String,
  icon: ImageVector,
  active: Boolean,
  enabled: Boolean,
  modifier: Modifier = Modifier,
  choose: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  Surface(
    onClick = choose,
    enabled = enabled,
    modifier = modifier.height(38.dp).semantics { selected = active },
    shape = RoundedCornerShape(6.dp),
    border = BorderStroke(1.dp, if (active) scheme.primary else scheme.outlineVariant),
    color = if (active) scheme.primaryContainer else scheme.surface,
    contentColor = if (active) scheme.onPrimaryContainer else scheme.onSurface,
  ) {
    Row(
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(icon, null, Modifier.size(16.dp))
      Spacer(Modifier.width(6.dp))
      Text(tr(title), style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
  }
}

@Composable
private fun <T> Option(
  title: String,
  selected: T,
  values: List<T>,
  enabled: Boolean,
  modifier: Modifier,
  label: (T) -> String = { it.toString() },
  set: (T) -> Unit,
) {
  var expanded by remember { mutableStateOf(false) }
  val caption = tr(title)
  val value = tr(label(selected))
  val colors = MaterialTheme.colorScheme
  Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
    Text(caption, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
    Box {
      OutlinedButton(
        onClick = { expanded = true },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(35.dp).semantics { contentDescription = caption },
        contentPadding = PaddingValues(horizontal = 10.dp),
        shape = RoundedCornerShape(6.dp),
        colors =
          ButtonDefaults.outlinedButtonColors(
            contentColor = colors.onSurface,
            containerColor = colors.surface,
          ),
      ) {
        Text(
          value,
          Modifier.weight(1f),
          style = MaterialTheme.typography.bodyMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Icon(Icons.Outlined.ArrowDropDown, null, Modifier.size(18.dp))
      }
      DropdownMenu(expanded, { expanded = false }) {
        for (choice in values) {
          DropdownMenuItem(
            text = { Text(tr(label(choice))) },
            trailingIcon = {
              if (choice == selected) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
            },
            onClick = {
              expanded = false
              set(choice)
            },
          )
        }
      }
    }
  }
}

@Composable
private fun SwitchOption(title: String, value: Boolean, enabled: Boolean, set: (Boolean) -> Unit) {
  Row(
    Modifier.height(32.dp)
      .toggleable(value = value, enabled = enabled, role = Role.Checkbox, onValueChange = set),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Checkbox(value, null, enabled = enabled, modifier = Modifier.size(19.dp))
    Spacer(Modifier.width(6.dp))
    Text(tr(title), style = MaterialTheme.typography.bodyMedium)
  }
}

@Composable
internal fun ClassicOptions(
  options: RandomSettings,
  enabled: Boolean,
  update: (RandomSettings) -> Unit,
) {
  val p = options.plan
  val colors = MaterialTheme.colorScheme
  fun change(next: RandomMapPlan) = update(options.copy(plan = next))
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    for (layout in MapLayout.entries) {
      val (title, icon) =
        when (layout) {
          MapLayout.CROSSROADS -> "Crossroads" to Icons.Outlined.Hub
          MapLayout.RING -> "Ring" to Icons.Outlined.PanoramaFishEye
          MapLayout.RIVER_DUEL -> "River duel" to Icons.Outlined.Water
        }
      GeneratorChoice(title, icon, layout == p.layout, enabled, Modifier.weight(1f)) {
        update(options.withLayout(layout))
      }
    }
  }
  Text(
    tr(
      when (p.layout) {
        MapLayout.CROSSROADS -> "Expand inward to compete for the central treasury."
        MapLayout.RING -> "Follow the circuit to either neighboring frontier."
        MapLayout.RIVER_DUEL ->
          "Equal starts on opposite banks. Cross a bridge or go around the river."
      },
    ),
    style = MaterialTheme.typography.bodySmall,
    color = colors.onSurfaceVariant,
  )
  val gap = Arrangement.spacedBy(12.dp)
  Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
    Option("Players", p.players, (2..5).toList(), enabled && !p.mirrored, Modifier.weight(1f)) {
      update(options.withPlayers(it))
    }
    Option("Human players", p.humans, (1..p.players).toList(), enabled, Modifier.weight(1f)) {
      change(p.copy(humans = it))
    }
  }
  Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
    Option(
      "Landscape",
      p.climate,
      Climate.entries,
      enabled,
      Modifier.weight(1f),
      {
        when (it) {
          Climate.TEMPERATE -> "Temperate"
          Climate.WOODED -> "Wooded"
          Climate.ARID -> "Arid"
          Climate.LAKELAND -> "Lakeland"
        }
      },
    ) {
      change(p.copy(climate = it))
    }
    Option(
      "Treasure density",
      p.richness,
      Richness.entries,
      enabled,
      Modifier.weight(1f),
      {
        when (it) {
          Richness.LEAN -> "Sparse"
          Richness.NORMAL -> "Normal"
          Richness.RICH -> "Rich"
        }
      },
    ) {
      change(p.copy(richness = it))
    }
  }
  Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
    Option(
      "Starting forces",
      p.forces,
      Forces.entries,
      enabled,
      Modifier.weight(1f),
      {
        when (it) {
          Forces.MILITIA -> "Militia"
          Forces.REGULAR -> "Regulars"
          Forces.FANTASY -> "Fantasy"
        }
      },
    ) {
      change(p.copy(forces = it))
    }
    Option(
      "Wardens",
      p.wardens,
      Wardens.entries,
      enabled && !p.mirrored && p.players < 5,
      Modifier.weight(1f),
      {
        when (it) {
          Wardens.NONE -> "None"
          Wardens.LIGHT -> "Light infantry"
          Wardens.HEAVY -> "Heavy patrols"
          Wardens.MONSTERS -> "Monsters"
        }
      },
    ) {
      change(p.copy(wardens = it))
    }
  }
  Text(
    tr(
      when {
        p.mirrored -> "The duel keeps its two bridges and has no extra faction."
        p.players == 5 -> "Five players occupy all slots. Reduce the count to add Wardens."
        p.guarded -> "One extra computer player guards the central castle and frontier sites."
        else -> "Wardens add a computer player to guard the frontier sites."
      },
    ),
    style = MaterialTheme.typography.bodySmall,
    color = colors.onSurfaceVariant,
  )
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    SwitchOption("Roads", p.roads, enabled && !p.mirrored) { change(p.copy(roads = it)) }
    SwitchOption("Watchtowers", p.towers, enabled) { change(p.copy(towers = it)) }
    SwitchOption("Traps", p.traps, enabled) { change(p.copy(traps = it)) }
  }
  if (p.towers && p.humans < p.players) {
    Text(
      tr("Computer players may dismantle their watchtowers on turn one."),
      style = MaterialTheme.typography.bodySmall,
      color = colors.onSurfaceVariant,
    )
  }
}

@Composable
internal fun World200Options() {
  val scheme = MaterialTheme.colorScheme
  Text(tr("Mirrored skirmish"), style = MaterialTheme.typography.titleLarge)
  Text(
    tr("One human and one computer start with equal forces on opposite sides of the river."),
    style = MaterialTheme.typography.bodyMedium,
  )
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    for (text in listOf("8 armies", "12 foundations", "4 bridges")) QuietBadge(text)
  }
  HorizontalDivider(color = scheme.outlineVariant)
  Text(tr("Play in Clash HD"), style = MaterialTheme.typography.titleMedium)
  Text(
    tr(
      "Copy the seed. In the HD launcher, open 200 × 200 skirmish, paste the seed and choose Play. Use landscape v4.",
    ),
    style = MaterialTheme.typography.bodyMedium,
  )
  Text(tr("Scenario files"), style = MaterialTheme.typography.titleMedium)
  Text(
    tr(
      "Export creates a new folder for the HD tools. The launcher uses the seed. Classic save slots only hold 100 × 100 maps.",
    ),
    style = MaterialTheme.typography.bodyMedium,
    color = scheme.onSurfaceVariant,
  )
  Text(
    "world.map  ·  scenario.fac  ·  scenario.json",
    style = MaterialTheme.typography.labelMedium,
    color = scheme.primary,
  )
}
