# Unofficial Clash Save Editor

An independent, unofficial desktop editor for **Clash save files and free-game
scenarios**, built with Kotlin and Compose Desktop. Generate a map, design one
from scratch, edit an existing save, or inspect records through the desktop app
and headless MCP server. The project does not include the original game
executable, artwork, audio, manual, campaign data, or other retail game assets.
The repository retains the name `clash-save-editor`.

**Desktop requirement** — Select your own English Clash GOG offline installer
`setup_clash_1.0_(32003).exe`. The editor checks the file and reads its graphics
in memory on each launch. It never runs the installer or installs the game.

![Clash Save Editor with a minimap and object list on the left, a numbered map in the center and terrain and road brushes on the right](docs/images/studio-workspace.png)

*The preview uses editor-drawn markers and a generated scenario. The desktop
loads original graphics only from your verified installer.*

## Start here

- [Documentation index](docs/README.md): maintained guides, binary contracts and dated validation records.
- [Getting started](docs/getting-started.md): canonical build, test, packaging and create/open/export instructions.
- [Workspace guide](docs/studio-ui.md): the redesigned editing flow and UI validation evidence.
- [MCP interface](docs/mcp.md) covers map generation, physical record selectors and DAT writes.

## What you can do

- **Set up in English or Polish.** Browse for the offline installer or paste its
  path, then choose a random map, blank map, starting layout, save or local draft.
- **[Generate a random map](docs/random-maps.md).** Preview a seed and explore
  terrain, treasure and armies before committing to a start. Create an editable
  Classic 100 × 100 scenario or a Clash HD 200 × 200 skirmish. For HD, copy the
  seed to the World200 launcher or export the three development files.
- **Design a scenario.** Customize up to five starting sides, compare their
  strengths and resources, and resize the playable rectangle. Use 100 × 100
  for the best tested compatibility with the original game.
- **Edit on the map.** Navigate with the minimap or object list. Choose terrain,
  roads, sites, armies and buildings from the palette. Paint with round or
  square brushes, fill regions, select groups and copy whole areas.
- **See Clash graphics locally.** The [artwork setup guide](docs/studio-ui.md#local-clash-artwork)
  explains how to change the installer, season or map scale.
- **Find and inspect.** Search across formations, players, units and locations.
  Edit individual units and use group actions for common changes.
- **Review a save.** Compare two saves, locate a diagnostic on the map or
  inspect pending changes before exporting. Use the history panel to revisit
  an edit. Recovery drafts are kept locally for interrupted sessions.

## Get started

### Run from source

Install **JDK 21**, then use the included Gradle wrapper from the repository root.
No separate Gradle installation is needed. The desktop app requires a display
and a window of at least 980×700.

Windows:

```powershell
.\gradlew.bat run
```

Linux or macOS:

```sh
./gradlew run
```

The build pins Gradle **9.9.4**, Kotlin/compiler **2.4.21**, and Compose
**1.13.0**. Compiled bytecode targets JVM 17. Builds and packaged runtimes use
JDK 21.

### Windows portable application

Build the archive on Windows:

```powershell
.\gradlew.bat :desktop:portableZip
```

Extract `desktop/build/distributions/ClashSaveEditor-windows-x64.zip` and launch
`ClashSaveEditor/ClashSaveEditor.exe`. The archive includes Java, so the packaged
app does not need a separately installed runtime. `ClashSaveMcp.cmd` at the
archive root starts the headless server using the same bundled runtime.

The application image is also available under
`desktop/build/compose/binaries/main/app`. Successful Windows
[CI runs](https://github.com/lisu188/clash-save-editor/actions/workflows/ci.yml)
publish the portable archive as the `ClashSaveEditor-windows-x64` artifact.

## Create or edit a scenario

After verifying the GOG installer, choose **Random map**, **Create scenario from
scratch**, a scenario template or **Open existing save**. The **File** menu has
these options once a document is open. Cancelling leaves your work as it was.

1. **Set up the world.** A blank scenario starts as an empty 100×100 grass map
   with documented player and option defaults. Use **Players** to configure
   active slots, human/AI control, intelligence, religion, and names.
2. **Add starting forces.** Use **Place** on the world map to create armies and
   supported buildings. Select an asset to edit its owner, position, properties,
   and units in the inspector. Use the painting tools for supported map edits.
3. **Save your draft.** **Save project** stores a `.clashproj` at any stage,
   including unfinished scenarios. The toolbar shows whether changes are saved.
4. **Check playability.** Open **Diagnostics** from the status bar and use
   **Check playable save**. Structural checks and export requirements are shown
   separately; findings remain available until the document changes.
5. **Export for Clash.** **Export save** opens a review of pending changes and
   validation results. Export to a separate destination. Copy both files to an
   unused numbered slot (`save/N.dat` and `save/N.fac`) and choose **Load Game**.

Playable export requires at least two active players, at least one human,
a valid army or qualifying building for every active player, valid ownership
and footprints, consistent occupancy, and supported FAC dependencies. A draft
can be saved without meeting these requirements.

Existing saves use the same workspace. Map and table selections refer to
physical records, so filtering does not change which entity is being edited.
Undo/redo restores the full transaction, including related occupancy and
supported FAC changes. See the [workspace guide](docs/studio-ui.md) for the
complete interface workflow.

### Keyboard shortcuts

| Action | Shortcut |
| --- | --- |
| New scenario | `Ctrl+N` |
| Random map generator | `Ctrl+Shift+N` |
| Open save or project | `Ctrl+O` |
| Save project | `Ctrl+S` |
| Export save | `Ctrl+Shift+S` |
| Undo | `Ctrl+Z` |
| Redo | `Ctrl+Y` or `Ctrl+Shift+Z` |
| Find on map | `Ctrl+F` |
| Next / previous match | `F3` / `Shift+F3` |
| Copy / paste map region | `Ctrl+C` / `Ctrl+V` |
| Apply / cancel a property edit | `Enter` / `Escape` |

## Files and compatibility

| File | Purpose |
| --- | --- |
| `.clashproj` | Versioned editor project archive containing a manifest, DAT image, optional FAC content, and document encoding. Supports unfinished drafts. |
| `.dat` | Clash's fixed **586,414-byte** binary save image. |
| `.fac` | Companion rules-engine facts, including supported player and site state and existing mission logic. |

The game's DAT/FAC format is unchanged. No-op DAT/FAC round trips preserve
original bytes and formatting, including names, padding, unknown fields, and
unused records. The DAT format has no version marker or checksum. Its map and
occupancy tables store each column in **100 fixed slots**. A screen tile at
column X and row Y always has physical slot `100 × X + Y`, independent of the
active map bounds. Older projects reopen in the game's orientation without a
byte conversion. Roads already painted by earlier versions keep their saved IDs.

Names default to **Windows-1250** interpretation. The **Scenario** page lets you
change the document encoding without transcoding existing bytes; the choice is
undoable and saved in project metadata. Changed text must fit the field's byte
limit and be representable in the chosen encoding. Packed-field edits preserve
unrelated bits.

DAT/FAC export stages both files, preserves uniquely named backups, and records
a recovery journal. If replacement is interrupted, the app offers restoration
of the previous pair before opening it. Read the
[safety and integrity guide](docs/reverse-engineering/safety-and-integrity.md)
for the recovery and write guarantees.

### Supported editing boundaries

Structural editing follows documented compatibility behavior: building types **0–2**,
supported terrain/site/road presets, traps, and known free-game facts. Building
type **3** remains inspectable. Unknown FAC forms and campaign facts are
preserved. Campaign saves do not support dependency-sensitive structural edits;
unknown free-game dependencies also block operations that cannot be interpreted
safely. Independent fields remain editable where validation permits.

DAT-only inputs support inspection and independent scalar edits. Operations
that need rules state require the companion FAC; the editor does not invent
replacement campaign facts. New Game/Campaign menu integration and arbitrary
objective scripting are outside the current scope.

The binary compatibility contract is documented in the
[save format](docs/reverse-engineering/save-format.md),
[format evidence](docs/reverse-engineering/format-evidence.md), and
[unknown fields](docs/reverse-engineering/unknown-fields.md). Public
documentation records offsets, field behavior, confidence, and reproducible
compatibility observations without distributing decompiler output or retail
game files.

## Headless MCP server

Use the packaged `ClashSaveMcp.cmd`, or build and launch the standalone JAR:

```powershell
.\gradlew.bat :mcp:fatJar
java -jar mcp/build/libs/mcp-2.0.0-all.jar
```

On Linux or macOS, use `./gradlew :mcp:fatJar`. The server speaks JSON-RPC over
stdio; configure an MCP client to launch the command and communicate through
its standard input and output.

Use `map_generate` for a new [random map](docs/mcp.md#generate-a-map). Pass
`{"size":200,"seed":42}` to preview a Clash HD start. Add `outputDirectory`
to write the files to a new folder. The seven save tools work with existing DATs.

| Tool | Purpose |
| --- | --- |
| `map_generate` | Seeded Classic or HD preview and optional fresh export |
| `save_get_schema` | Field names, ranges, evidence, and transaction requirements |
| `save_get_overview` | Save summary |
| `save_list_entities` | Filtered entity listing |
| `save_read_object` | Structured record inspection |
| `save_read_bytes` | Raw byte inspection |
| `save_set_property` | Validated independent property edit |
| `save_write_bytes` | Advanced raw byte write |

Existing `objectPath` selectors retain their filtered-index meaning. For stable
access, use `record` instead of `objectPath`; for example, the arguments for
reading physical army slot 499 are:

```json
{"path":"example.dat","record":{"kind":"army","slot":499}}
```

Unit selectors use `army_unit` or `building_unit` and add `"unitSlot": 0`.
Structured writes use shared core validation; fields needing paired updates
cannot be changed independently. Raw-byte writes are explicitly advanced.
Editing existing saves requires `outputPath` unless `inPlace=true`. In-place writes default to
non-clobbering `.bak`, `.bak.1`, … backups. DAT-only MCP writes leave FAC
untouched. See the [MCP write contract](docs/mcp.md#writes-and-recovery) for
`createBackup`, output replacement and the distinction from DAT/FAC export.

## Legal and compatibility scope

This project is an independent interoperability tool and is not affiliated with,
endorsed by, or sponsored by the original game's developers, publishers, or
rightsholders. "Clash" is used only to identify the game with which the tool is
compatible.

Repository source code, synthetic fixtures, generated UI previews, and project
documentation are intended to be independently authored. No license to the
original game, its executable, artwork, audio, manuals, scenarios, trademarks,
or other third-party material is granted by this repository. Users are
responsible for obtaining any game files they use with the editor from a lawful
source.

Retail-dependent validation is performed only against a user-supplied local copy
and is kept outside public CI and source control.

## Development and verification

| Module | Responsibility |
| --- | --- |
| `core` | Byte-preserving record views, schema, transactional document, FAC handling, project archives, and DAT/FAC pair IO |
| `desktop` | Compose workspace, Canvas map, immutable UI snapshots, and file IO off the UI thread |
| `mcp` | Headless tools and the compatible subprocess protocol |

Run all tests on Windows:

```powershell
.\gradlew.bat test
```

Compose tests need a display. On headless Linux:

```sh
xvfb-run -a ./gradlew test
```

To retain actual rendered UI scenes from desktop tests:

```powershell
.\gradlew.bat :desktop:test -PstudioPreviewDir=build/reports/ui --rerun-tasks
```

Images are written under `desktop/build/reports/ui`. The layout journeys cover
980×700 and 1440×960 windows in both light and dark themes. The README screenshot
comes from the same generated scenarios; regeneration does not need retail
assets.

After building the Windows archive, verify its bundled runtime and MCP tools:

```powershell
.\tools\test-package.ps1 -Destination artifacts/package-check
```

Choose a new destination for each package check; the script preserves existing
output directories. Public CI runs on Windows and Linux with synthetic fixtures,
retains test reports and UI renders, and checks the Windows package separately.
Original-game acceptance is recorded independently from automated tests.
The [process-crash recovery matrix](docs/process-crash-recovery.md) uses actual
child-JVM termination at seven durable DAT/FAC export boundaries, then fresh JVMs
to check rollback/commit behavior and idempotent recovery for all four original
file-existence combinations. The fixtures contain synthetic bytes only. This
tests process interruption; it does not establish power-loss durability or expand
the original game's campaign/combat acceptance scope.
The [original-game acceptance record](docs/original-game-acceptance.md) covers
a two-player free game with movement and a five-player game through three
rounds, save and reload. Campaigns, AI and combat need separate testing.

Further documentation:

- [Workspace and UI validation](docs/studio-ui.md)
- [Implemented scope and reviewed baseline](docs/reverse-engineering/final-status.md)
- [Developer guide](docs/reverse-engineering/developer-guide.md)
- [Data invariants](docs/reverse-engineering/invariants.md)
- [Modernization validation](docs/modernization-validation.md)
- [Original-game acceptance](docs/original-game-acceptance.md)
