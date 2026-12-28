package com.lis.clash.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lis.clash.editor.*
import java.nio.file.Path as FilePath
import kotlin.math.*

/** The initial screen uses only editor-drawn shapes, system fonts and Material icons. */
@Composable
internal fun InstallerScreen(state: EditorState, actions: EditorActions) {
  CompositionLocalProvider(LocalLanguage provides state.language) {
    InstallerContent(state, actions)
  }
}

@Composable
private fun InstallerContent(state: EditorState, actions: EditorActions) {
  var typed by remember { mutableStateOf(false) }
  var path by remember { mutableStateOf("") }
  val loading = state.loadingArtwork
  MaterialTheme(colorScheme = ClashDark, typography = ClashTypography) {
    Box(
      Modifier.fillMaxSize()
        .background(Brush.radialGradient(listOf(Color(0xFF3B3023), Color(0xFF151310))))
        .padding(32.dp),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        modifier = Modifier.widthIn(max = 882.dp).fillMaxWidth().heightIn(min = 464.dp),
        color = Color(0xFF30271F),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, Color(0xFFA88553)),
        shadowElevation = 18.dp,
      ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
          Box(Modifier.width(310.dp).fillMaxHeight().background(Color(0xFF193C35))) {
            Canvas(Modifier.matchParentSize()) { chart() }
            Column(Modifier.align(Alignment.BottomStart).padding(32.dp)) {
              Text(
                tr("UNOFFICIAL"),
                letterSpacing = 3.sp,
                style = MaterialTheme.typography.labelLarge,
                color = Color(0xFFE7BD75),
              )
              Text(
                "Clash",
                style = MaterialTheme.typography.displayMedium,
                fontSize = 50.sp,
                lineHeight = 58.sp,
              )
              Text(tr("Save Editor"), style = MaterialTheme.typography.headlineMedium)
              Spacer(Modifier.height(17.dp))
              HorizontalDivider(color = Color(0xFFB09865), modifier = Modifier.width(52.dp))
            }
          }
          Column(
            Modifier.weight(1f).fillMaxHeight().padding(horizontal = 38.dp, vertical = 35.dp),
            verticalArrangement = Arrangement.Center,
          ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Text(
                tr("GAME SETUP"),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge,
                letterSpacing = 1.6.sp,
              )
              Spacer(Modifier.weight(1f))
              LanguageToggle(state, actions)
            }
            Spacer(Modifier.height(4.dp))
            Text(tr("Select your GOG installer"), style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(12.dp))
            Text(
              tr(
                "Choose the English offline installer for Clash. The editor reads the graphics locally. It never runs the installer or saves a copy of the game.",
              ),
              style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(21.dp))
            Row(
              Modifier.fillMaxWidth()
                .background(Color(0xFF221D18), RoundedCornerShape(4.dp))
                .padding(16.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                Icons.Outlined.Inventory2,
                null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
              )
              Column(Modifier.padding(start = 14.dp)) {
                Text(
                  GogGraphics.INSTALLER_NAME,
                  fontWeight = FontWeight.Bold,
                  style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                  tr("Version 1.0   ·   Build 32003   ·   457 MiB"),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            if (loading) {
              Spacer(Modifier.height(22.dp))
              Text(
                tr(if (state.installProgress < 70) "Checking installer…" else "Loading graphics…"),
                style = MaterialTheme.typography.labelLarge,
              )
              Spacer(Modifier.height(10.dp))
              LinearProgressIndicator(
                progress = { state.installProgress / 100f },
                modifier = Modifier.fillMaxWidth(),
              )
            } else {
              if (typed)
                OutlinedTextField(
                  path,
                  { path = it },
                  label = { Text(tr("Installer path")) },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
              state.setupError?.let {
                Text(
                  tr(it),
                  Modifier.padding(top = 10.dp),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.error,
                  maxLines = 3,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Row(
                Modifier.fillMaxWidth().padding(vertical = 9.dp).height(36.dp).clickable {
                  state.rememberInstaller = !state.rememberInstaller
                },
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Checkbox(state.rememberInstaller, null, modifier = Modifier.size(20.dp))
                Text(
                  tr("Remember this file on this computer"),
                  Modifier.padding(start = 10.dp),
                  style = MaterialTheme.typography.bodyMedium,
                )
              }
              Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Button(
                  onClick = {
                    if (typed) {
                      val entered = runCatching { FilePath.of(path.trim().trim('"')) }.getOrNull()
                      if (entered == null) state.setupError = GogGraphics.INVALID
                      else actions.loadArtwork(entered, 1)
                    } else actions.loadArtwork(null, 1)
                  },
                  enabled = !typed || path.isNotBlank(),
                  shape = RoundedCornerShape(5.dp),
                  modifier = Modifier.height(43.dp),
                ) {
                  Icon(
                    if (typed) Icons.Outlined.Check else Icons.Outlined.FolderOpen,
                    null,
                    Modifier.size(20.dp),
                  )
                  Text(
                    tr(if (typed) "Use this file" else "Choose installer…"),
                    Modifier.padding(start = 8.dp),
                  )
                }
                TextButton(
                  onClick = {
                    typed = !typed
                    state.setupError = null
                  },
                ) {
                  Text(tr(if (typed) "Browse instead" else "Enter a path"))
                }
              }
            }
          }
        }
      }
    }
  }
}

private fun DrawScope.chart() {
  val ink = Color(0xFFEEC276)
  val u = size.width / 310f
  val center = Offset(size.width / 2, 150 * u)
  clipRect {
    for (i in 0..24) {
      val line = Path()
      for (x in -2..315 step 3) {
        val y =
          (14 * i +
            10 * sin(x * .034 + i * .17) +
            6 * cos(x * .062 + i * .45) +
            22 * sin(x * .015 + i * .12))
        if (x < 0) line.moveTo(x * u, y.toFloat() * u) else line.lineTo(x * u, y.toFloat() * u)
      }
      drawPath(line, ink.copy(.13f), style = Stroke(u * .9f))
    }
    drawRect(
      Brush.verticalGradient(
        listOf(Color.Transparent, Color(0xFF13302B)),
        startY = 200 * u,
        endY = size.height * .80f,
      ),
    )
    fun point(degrees: Float, r: Float): Offset {
      val theta = (degrees - 90) * PI / 180
      return center + Offset((r * cos(theta)).toFloat(), (r * sin(theta)).toFloat()) * u
    }
    for (radius in listOf(64f, 83f, 88f)) drawCircle(
      ink.copy(.73f),
      radius * u,
      center,
      style = Stroke(.8f * u),
    )
    for (step in 0 until 72) {
      val a = step * 5f
      drawLine(ink.copy(.7f), point(a, if (step % 3 == 0) 74f else 80f), point(a, 83f), u)
    }
    for (i in listOf(1, 3, 5, 7, 0, 2, 4, 6)) {
      val a = 45f * i
      val tip = point(a, if (i % 2 == 0) 102f else 62f)
      for (side in listOf(-1, 1)) {
        val start = point(a + side * 45f, 18f)
        val p =
          Path().apply {
            moveTo(center.x, center.y)
            lineTo(start.x, start.y)
            lineTo(tip.x, tip.y)
            close()
          }
        drawPath(p, if (side < 0) ink else Color(0xFF93643B))
        drawPath(p, ink, style = Stroke(.85f * u))
      }
    }
    drawCircle(Color(0xFF17362F), 14 * u, center)
    drawCircle(ink, 12 * u, center, style = Stroke(1.2f * u))
    drawCircle(ink, 4 * u, center)
    drawRect(
      ink.copy(.5f),
      Offset(9 * u, 9 * u),
      androidx.compose.ui.geometry.Size(size.width - 18 * u, size.height - 18 * u),
      style = Stroke(u),
    )
  }
}
