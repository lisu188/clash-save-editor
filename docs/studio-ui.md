# Unofficial Clash Save Editor workspace

[Documentation index](README.md) · [Getting started](getting-started.md)

The desktop interface uses a shared light/dark Material theme, compact controls,
clear navigation, and a map-focused workspace.

## Project recovery files

While a document has unsaved changes the editor checks for a new revision every
two seconds and writes it under `~/.clash-save-editor/recovery/`. **Recovery copy
saved** confirms the current revision reached disk. The most recent edits may
be missing if the editor stops before the next write. If a write fails, click
**Recovery failed** for the reason. The editor retries after 15 seconds.

After verifying the installer, the editor offers abandoned drafts. Choose
**Recover** to open one or **Later** to keep it for another time. **Recover
drafts…** is available on the welcome screen and in **File**. Choose **Save
project** to keep the restored work. Saving the project, undoing to a clean
state or confirming a discard when closing or replacing a document clears its
checkpoint. Exporting a game slot leaves it in place.

A recovery checkpoint is a separate, local project archive with a `.recovery`
suffix. The writer takes a detached snapshot and replaces the previous file
atomically. Each session has a unique ID and holds its own file lock while editing.
A second editor cannot recover a live session. An interrupted writer leaves its
last complete checkpoint available. Restoring opens a new, unsaved document
with no destination path or earlier undo history. Corrupt checkpoints are kept
for inspection. These files are separate from DAT/FAC export journals.

## Interface language

Choose **Polski** or **English** during setup, on the welcome screen or under
**View** (**Widok**) in the workspace. The editor remembers the selection on
this computer. It does not rename players or scenarios, change the text encoding
or modify save or project bytes. The installer requirement is the same in both
languages. System-native file dialog controls may follow your operating system.

## Local Clash artwork

Before opening a workspace, select your copy of the English GOG offline
installer `setup_clash_1.0_(32003).exe` using **Choose installer…** or **Enter a
path**. Only this verified build is supported. A game folder, an installed
game executable or an export of graphics cannot replace the installer. To
provide a path for one session, pass `--gog-installer "<path-to-setup.exe>"` to
the desktop launcher.

**Remember this file on this computer** saves the location in local preferences.
The editor checks the entire file against its expected length and SHA-256 on
each launch. If the file moves or fails validation, select it again. It is
opened read-only. The editor never executes the installer, writes extracted
resources to disk or embeds artwork in projects. The program opens only the
graphics archives it needs, verifies their checksums and decodes the chosen
terrain set, figures, portraits, buildings, panels and title images in memory.

Use **Game artwork** on the welcome screen or toolbar to change the installer,
switch seasons, or toggle the standard renderer. Uncheck **Remember this installer**
to forget its path. Changing seasons during a one-time `--gog-installer` launch
keeps the existing startup location. The installer remains required
for the desktop workspace with either renderer. These choices do not edit the save.

**Original tile size** shows one 64-pixel sprite per cell and recenters on the
selection. Zoom out for the strategic view. Below 16 pixels per tile, readable
player markers replace the figures. Unsupported or incomplete images fall back
to editor graphics. The portrait and map figure represent the unit type, with
a representative standing frame and completed-building appearance. They do
not simulate facing, animation or construction progress. No original artwork
belongs in a commit, a shared screenshot baseline or a release package.

To run the additional installer, artwork and rendered layout checks locally,
provide a full path in PowerShell.

```powershell
.\gradlew.bat :desktop:test "-PclashGogInstaller=C:\Games\setup_clash_1.0_(32003).exe" -PstudioPreviewDir=build/reports/clash-ui
```

Without that property, public tests generate their own inputs and omit the
local-only checks. Keep installer-backed screenshots out of public artifacts.

## Start and navigate

After setup, choose a random map, template, blank draft or existing file. Recent files
provide a direct way back to a document, and opening or cancelling a chooser
does not create an unfinished scenario. The File menu keeps New, Open, and
recent documents together once a workspace is open.

The sidebar switches between the map, armies, buildings, players, and scenario
settings. It becomes a labeled compact rail on smaller windows. The map and
entity tables retain visible player-filter controls at every supported width.
Clearing filters preserves physical record selection and does not edit the save.

## Generate a map

Open **Random map** on the welcome screen or **File → Random map…** in the
workspace. A seed updates the preview as you type. Use the wheel to zoom around
a point, drag to move and double-click to fit. **Objects** highlights rewards and
forces. **Zones** shows how Classic maps divide the land between starting sides
and contested objectives. Hover over the map for coordinates and unit details.

Classic opens a new document after the usual unsaved changes check. Saving a
project retains the generated world and later edits. Copying an HD seed or
exporting the World200 files keeps the current document open. See
[Random maps](random-maps.md) for generation settings and compatibility.

## Build a starting layout

**New from template** on the welcome screen or in **File** creates a free-game
map with 16–100 columns and rows. Two players occupy opposite corners, four
players use all corners, and Mirror match links both forces. Custom starts
allow two to five players. Choose player names, controllers, starting units,
strongholds, treasury, population, starting ground and roads. At least one
human player is required. The entire layout can be undone. Each player starts
with a view of their own forces. The global camera follows the first human player.

Templates default to **100 × 100**. The original game failed to load a smaller
test map that opened after expanding it to 100 × 100. You can save smaller
designs as projects. Export review for custom free-game sizes offers **Expand
to 100 × 100 and review**. This changes the map in one undoable step and runs the
checks again. Existing positions stay fixed and the previously hidden area becomes
visible. To keep the current dimensions, tick **Keep this size** in this review.
A structurally valid custom size may still fail to open in the original game.

Use **Tools → Map size and turn** to change the active rectangle, turn owner
or viewed player. Resizing keeps the top left fixed and leaves dormant tile
records in the file. Move or remove anything a crop would cut off first.
For a selected building, **FAC scheme** manages its optional numbered rule.
See the [structural constraints](reverse-engineering/safety-and-integrity.md).

## Edit with context

The map has a compact command bar and number rulers that highlight the cursor's
row and column. Rulers and grid lines switch independently. The left pane
contains the minimap and a collapsible list of placed armies and buildings.
Choose a row to locate a formation. The toolbar's player flags isolate one
owner. The right pane switches between **Palette**, **Inspector** and
**History**. Select a thumbnail to activate a brush. All supported terrain,
roads, tracks, sites and erasers are available even without game artwork.
The inspector can be collapsed to make more room. History shows the current
position and any retained saved step. Choosing a step travels there using
undo or redo. Making an edit at an earlier step replaces the redo branch.

Choose **View → Single right sidebar** to move the minimap above the palette
and give the map the full left edge. The adjacent shortcuts open the armies,
buildings, players and scenario pages. Restore the left sidebar for the object
tree. Inside the object palette, click a player flag to change the owner of the
next placement. The flags on the top toolbar filter existing objects.

Toggle the minimap beside the zoom controls or under **Layers**. Click or drag
inside it to recenter the main canvas. The white outline marks the viewport.
**Owners** shows armies as dots and buildings as squares. **Forces** groups
each player's army units into 8×8 sectors and scales each circle by headcount.
Both views follow the player and entity layer filters.

Choose a paint layer or preset, then open the brush mode button next to the
tile ID. Choose the square or round footprint beside the freehand sizes from
1 to 9 tiles. The footprint clips at map edges. Drag a rectangle in either
direction. Flood fill follows four connected neighbors with the same value on
the selected layer. Replace matching includes every such cell on the active
map, including disconnected regions. The preview shows the affected cells.
Eyedropper samples that layer without editing and returns to freehand. The
editor still checks which values are safe to write. A complete stroke undoes
in one step, including changes to companion facts and queued movement.
The document keeps up to 50 undo steps. Multi-formation moves check all
destinations together, including the space vacated by the group. Returning a
formation to its starting cell or leaving its owner unchanged preserves any
queued orders. Bulk health, fatigue and morale changes skip cargo quantities
and unit types outside the supported roster.

The inspector presents identity, player, location, units, and common properties
first. Advanced fields and source bytes remain available in a disclosure. A
property's Edit button opens a draft dialog: Apply commits through the document
transaction, Cancel leaves the document unchanged, and validation stays with
the input. Creation and player setup use named choices for players, units,
building types, difficulty, and religion.

Empty scenarios offer steps for player setup, starting forces, and playability
checks. Filtered empty tables explain the filter state and expose Clear filters.

### Formations on the map

Choose **Palette → Objects** and a player, then click a building or a unit
portrait. Click the map to place one or several copies. A green footprint
means the target passed the placement checks, red explains the obstruction.
A castle or fortress needs four clear tiles. Right click or press Escape to
return to selection. **Place** also offers precise coordinate entry.

Drag a formation to move it. The tile you grab stays under the pointer.
Drag empty space to pan. Ctrl-click toggles a formation and Shift-click adds
one. Choose **Select rectangle** or hold Ctrl or Shift while dragging to
include visible objects touching the rectangle. Drag any member to move the
group together. The inspector can transfer a group to a different player,
restore health, adjust morale or fatigue and remove the selected formations.
Each group action is a single undo step. Hidden formations are excluded.

**Copy region** takes a snapshot of a rectangular selection. The visible terrain,
overlays, roads, traps and filtered formations are included. Include all four
cells of a large building, or hide buildings first. An unsupported tile ID
requires hiding its layer. **Paste region** previews the rectangle at the
pointer. Amber means checking, green means valid and red marks a blocked
destination. Click an empty area to paste again or press Esc to finish. Each
paste allocates new army and building slots and updates companion facts in one
undo step. The clipboard stays inside the open document.

**Find on map** searches all placed formations in row order, including garrison
unit names in both languages. Finding an object reveals its layer and clears an
incompatible owner filter. Enter `6,17` or `6, 17` to match row 6 and column
17 exactly. Use `army #1` for army slot 1 or combine filters, for example
`North #1 6,17`. Names still accept partial matches.

**Layers → Placement limits** marks occupied cells
in amber and blocked terrain, sites and traps in red. It checks each cell for
placement. It does not predict movement routes or combat.

The following shortcuts work with focus on the map.

| Keys | Action |
| --- | --- |
| S or Escape | Select and pan |
| R | Select rectangle |
| Ctrl+F | Find by name, unit, player, record number or row,column |
| Enter or F3, Shift+F3 | Next or previous matching formation |
| Ctrl+P | Toggle placement limits |
| Ctrl+A | Select all visible formations |
| Ctrl+C, Ctrl+V | Copy the rectangle, then preview and paste |
| Ctrl+D | Duplicate one formation with a new position |
| Delete | Confirm removal of selected formations |
| B, F, I | Freehand brush, flood fill, eyedropper |
| G, M | Toggle grid or minimap |
| +, −, 0 | Zoom in, zoom out, fit the map |

## Save and inspect

**Tools → Scenario balance** compares active players, their unit composition,
buildings, stored money, population and cargo. Each row has its own bar scale.
Choose a player heading to inspect it. **Tools → Save integrity** explains
the file structure, shows companion fact counts and lists validation issues
with links to affected records. Both views are read-only and can be copied
as a combined text report.

**Tools → Compare saves** opens a DAT with its matching FAC or an editor project
as a read-only reference. Values run from that file to the current document.
**Tools → Review pending changes** uses the opened file, new scenario or last
successful export as the reference. Saving a project does not reset this
comparison. Changes include every physical record and field, unused slots,
movement orders, unresolved bytes, encoding and companion facts. Filter by
record type, search for values or offsets, and click a row to inspect the
current record. Missing formations open the physical byte view.

Clash may write each FAC line with a Windows line ending (CRLF). If the only
difference in the companion file is LF versus CRLF, the comparison says
**Only FAC line endings changed**. Both byte counts remain visible. Missing
lines, spaces, changed fact arguments and missing final line endings stay
distinct. Comparing files leaves their original bytes untouched.

Save project is available throughout authoring. **Export save** reviews these
changes and runs playable-save validation before choosing an output location.
Close the preview to cancel. Export errors link to the diagnostics pane.

Diagnostics are initially collapsed and can be opened from the status bar. Check playable save retains export-only findings
until the document changes; structural checks are labeled separately. Reports
and read-only source bytes can be selected and copied.

Keyboard shortcuts include Ctrl+N (new), Ctrl+Shift+N (random map),
Ctrl+O (open), Ctrl+S (save project),
Ctrl+Shift+S (export), Ctrl+Z (undo), and Ctrl+Y / Ctrl+Shift+Z (redo).
Editable property dialogs also accept Enter to apply and Escape to cancel.

## Verification

Desktop interaction tests exercise actual Compose controls and Canvas hit
testing. Layout coverage renders the welcome, workspace, players, and dialogs
at 980×700 and 1440×960 in both light and dark themes. Optional scene captures
come directly from Compose's rendered test scene, including dialogs, without
capturing the Windows desktop:

```powershell
.\gradlew.bat :desktop:test -PstudioPreviewDir=C:/path/to/preview-output --no-daemon --console=plain
```

CI retains these scene captures with its test reports. They are distinct from
native packaged-application captures and original-game acceptance evidence.
The UI tests use generated scenarios and need no retail game files.

The September 26 overhaul passed 32 desktop tests (20 control/Canvas interaction
tests, four viewport tests, and eight viewport/theme layout journeys). The
unchanged core and MCP suites also passed: 104 tests total, with no failures or
skips. Twenty scene PNGs were generated; representative welcome, map, player,
and dialog captures were visually reviewed across both sizes and themes. The
final Windows archive's bundled runtime passed the seven-tool MCP smoke check.

The packaged welcome screen was observed on Windows. The remaining native
walkthrough was paused when the desktop locked; the full workspace evidence
for this revision comes from rendered Compose scenes, not a completed native
input session. The earlier failed layout run is retained separately in local
artifacts, including the real map-fit resize regression it exposed and the
fixture/selector errors corrected before the passing run.
