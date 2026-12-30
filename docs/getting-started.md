# Getting started

[Documentation index](README.md)

## Toolchain and source launch

Use **JDK 21** and the checked-in Gradle wrapper. The build pins Gradle 9.9.4,
Kotlin/compiler 2.4.21 and Compose 1.13.0. Compiled bytecode targets JVM 17. The
configured build and packaging toolchain is still JDK 21. There is no IntelliJ
form instrumentation step.

Run commands from the repository root. On Linux or macOS:

```sh
./gradlew run
```

In Windows PowerShell:

```powershell
.\gradlew.bat run
```

The desktop requires a graphical session and your local English Clash GOG
offline installer, version 1.0, build 32003. Select **Choose installer…** or
**Enter a path** and point to `setup_clash_1.0_(32003).exe`. You can remember the
path on this computer. The same setup file must remain available on later
launches. The editor reads graphics directly in memory. It never runs the
installer. The build, public tests and file-only headless MCP tools do not
require any game files.

The supported setup is **479,029,728 bytes** with SHA-256
`298ab6b56fc5ae68508037624d27bb198988400482327de32843d2143d692449`.
Its content determines compatibility. Renaming a different build will not
make it work. To verify a local copy in PowerShell, use its actual path.

```powershell
$setup = 'C:\Games\setup_clash_1.0_(32003).exe'
Get-Item -LiteralPath $setup | Select-Object Name, Length
Get-FileHash -LiteralPath $setup -Algorithm SHA256
```

From an extracted Windows ZIP, you can also use a one-session path.

```powershell
.\ClashSaveEditor\ClashSaveEditor.exe --gog-installer $setup
```

## Generate a map

After setup, choose **Random map**. Use **Roll again** to try another seed or enter
`42` for a repeatable example. Select **Classic · 100 × 100**, choose **River duel**
and click **Open in editor**. This creates a draft with castles, armies and two
bridges. Continue with step 2 below.

For **Clash HD · 200 × 200**, use **Copy seed** and play the same seed in the
HD launcher's 200 × 200 skirmish mode with landscape v4. **Export HD files…**
creates a new `World200-<seed>` directory for the HD tools. Keep these files
outside Classic save slots. See [Random maps](random-maps.md) for all settings.

## Create, inspect and export

1. Choose **New from template** for a configured starting layout. For a blank
   grass map choose **Create scenario from scratch**. **Open existing save**
   accepts a DAT or a `.clashproj`. Keep the matching FAC beside the DAT.
2. Configure players and place starting armies or buildings. Map and filtered
   tables share physical record IDs; select an entity to edit it in the
   inspector. Map tools provide pan, zoom, fit, layer controls and batched brushes.
3. Use **Save project** for unfinished work. The versioned `.clashproj` ZIP stores
   a manifest, DAT image, optional FAC and document text encoding. The manifest
   also remembers the settings used to generate a Classic map.
4. Use **Export save** to review the changes and check playability. The best
   tested free-game size is **100 × 100**. If your draft is smaller, you can
   expand it in review or explicitly keep that size. Playable export requires
   at least two active players, a human player, a qualifying starting force for
   each active player, valid ownership/footprints, consistent occupancy and
   supported rules dependencies. [Invariants](reverse-engineering/invariants.md)
   defines the detailed requirements.
5. Choose a separate export location. Copy both output files to an **unused**
   numbered slot in the game’s save folder, for example `save/0.dat` and
   `save/0.fac` if slot 0 is empty. Choose **Load Game** in Clash. A
   `.clashproj` can only be opened in the editor.

### Reading map coordinates

Columns run from left to right and rows from top to bottom, starting at zero.
Use `row,column` in **Find on map** to search for a formation by its position.
For example, `6,17` matches a formation at row 6, column 17. That tile has
index 1706 because Clash stores a full column of 100 tiles before starting
the next one.

Older editor builds displayed the two axes in reverse. Existing saves and
projects may look transposed in the corrected view. Opening a file keeps its
tile order, object positions and original data intact.

### Common shortcuts

| Action | Shortcut |
| --- | --- |
| New / Open | `Ctrl+N` / `Ctrl+O` |
| Save project / Export save | `Ctrl+S` / `Ctrl+Shift+S` |
| Undo / Redo | `Ctrl+Z` / `Ctrl+Y` or `Ctrl+Shift+Z` |
| Find on map | `Ctrl+F` |
| Next or previous result | `F3` / `Shift+F3` |
| Copy or paste a selection | `Ctrl+C` / `Ctrl+V` |

See the [workspace guide](studio-ui.md) for all map controls.

Name interpretation defaults to Windows-1250. Choose the document encoding on
the Scenario page; this undoable change does not transcode existing bytes.
Unchanged strings retain their original bytes, while edited strings must fit
the field and selected encoding. Undo/redo restores the full transaction,
including occupancy and supported FAC facts. A map stroke updates site facts as a
single undoable edit, preserving comments and correctly paired trap entries.

The [workspace guide](studio-ui.md) covers the current File menu, recent files,
Locate, player filters, property Apply/Cancel dialogs and diagnostics workflow.

DAT/FAC export stages both files, retains uniquely named backups and writes a
recovery journal. If interrupted, the application offers restoration of the
previous files before opening the slot. If the first export failed, recovery
restores an empty slot and leaves your current document open. A companion may
use any casing of `.fac`. The editor preserves its spelling and refuses to choose
between multiple matches. See [safety and integrity](reverse-engineering/safety-and-integrity.md)
for the distinction between recoverable pair replacement and single-DAT MCP writes.

## Keeping the installer private

Keep the offline setup outside this repository. **Remember this file** saves the
path in your local preferences. The app verifies the selected file on each
launch and decodes the graphics in memory. Change the selection or clear
**Remember this installer** from the graphics menu.

Use `python tools/check-public-boundary.py` to check tracked files. After building
the portable ZIP run the package check from the repository root.

```sh
python tools/check-public-boundary.py --package desktop/build/distributions/ClashSaveEditor-windows-x64.zip
python tools/test-public-boundary.py
```

These checks inspect the ZIP and its JARs, limit application resources to the
language catalog and build metadata, and flag common game filenames, headers
and save sizes. The documentation screenshot has a recorded SHA-256. Refresh
it only from a reviewed synthetic render with no installer configured. Keep
any local renders with game artwork in ignored private output directories.

## Tests and CI

```sh
./gradlew test
# Headless Linux, including rendered Compose tests:
xvfb-run -a ./gradlew test --stacktrace --console=plain
```

On Windows, use `.\gradlew.bat test`. The root `test` task runs `:core:test`,
`:desktop:test` and `:mcp:test`; root `check` delegates to these tests. Focused
core/MCP tests can run without a display:

```sh
./gradlew :core:test :mcp:test
```

The [CI workflow](../.github/workflows/ci.yml) runs on Linux and Windows. Linux
uses Xvfb; Windows tests, builds the portable package and MCP fat JAR, then checks
the bundled runtime's initialize/tools-list exchange. Reports are under
`core/build/reports/tests/`, `desktop/build/reports/tests/` and
`mcp/build/reports/tests/`, and are uploaded as CI artifacts.
Rendered UI scenes are retained under `desktop/build/reports/ui/`; see
[workspace validation](studio-ui.md#verification) for capture commands and limits.

These synthetic tests do not exercise a retail executable. See
[recorded validation](README.md#recorded-validation) for the separate application
capture and original-game acceptance records.

## Windows portable distribution

Build on Windows with JDK 21:

```powershell
.\gradlew.bat test :desktop:portableZip :mcp:fatJar --stacktrace --console=plain
python tools/check-public-boundary.py --package desktop/build/distributions/ClashSaveEditor-windows-x64.zip
python tools/test-public-boundary.py
.\tools\test-package.ps1 -Destination artifacts/package-smoke-new
```

The Python 3 checks scan the tracked source files, portable ZIP and packaged JARs
for accidental game content. CI runs them before uploading the Windows archive.
The checks also verify the approved synthetic screenshot and application
resources. Keep your installer and any local game screenshots outside public
build outputs.

Choose a new smoke-test destination for each run. The script extracts the ZIP
and verifies the bundled runtime and seven-tool MCP contract.

The archive is `desktop/build/distributions/ClashSaveEditor-windows-x64.zip`.
Extract it, then launch `ClashSaveEditor/ClashSaveEditor.exe`. The archive includes
the Java runtime; its `ClashSaveMcp.cmd` starts the headless server with that
runtime. The unarchived application image is under
`desktop/build/compose/binaries/main/app`.

CI publishes the Windows archive as the `ClashSaveEditor-windows-x64` workflow
artifact. Native MSI, DEB and DMG formats are configured in the build, but the
documented and CI-verified distribution route is the Windows portable ZIP.
See [MCP interface](mcp.md) for the standalone JAR and development server command.
