# Headless MCP interface

[Documentation index](README.md) · [Build and packaging](getting-started.md)

## Launch

The `mcp` module provides a JSON-RPC stdio server without a desktop window. Build
and run the standalone JAR from the repository root:

```sh
./gradlew :mcp:fatJar
java -jar mcp/build/libs/mcp-2.0.0-all.jar
```

Use `.\gradlew.bat :mcp:fatJar` in Windows PowerShell. The Windows portable ZIP
also supplies `ClashSaveMcp.cmd`, which uses its bundled Java runtime. Configure
an MCP client to launch that script or `java -jar` with an absolute JAR path.
File paths in tool arguments are resolved by the server process; absolute save
paths avoid dependence on the client's working directory.

For development, `./gradlew -q --console=plain runMcpServer` (or the Windows
wrapper equivalent) delegates to `:mcp:run`. Prefer the JAR or packaged launcher
for client integration so Gradle output does not share the protocol stream.

The server reads one UTF-8 JSON request per line and writes one JSON response per
line. A quiet process waiting for standard input is expected. It implements
`initialize`, `ping`, `tools/list` and `tools/call`; notifications have no response.
Use `tools/list` and `save_get_schema` to discover the current inputs, field
ranges, source evidence and fields that require a transaction.

## Tools

| Tool | Purpose |
| --- | --- |
| `map_generate` | Preview a seeded Classic or HD map and optionally write it to a new directory |
| `save_get_schema` | Recovered layout, editable properties and evidence metadata |
| `save_get_overview` | World state, counts and entity previews |
| `save_list_entities` | Paginated tiles, players, armies, buildings, units and auxiliary layers |
| `save_read_object` | Read a parsed object using a legacy path or physical selector |
| `save_read_bytes` | Inspect a bounded byte range at an absolute DAT offset |
| `save_set_property` | Validate and change one independently writable scalar property |
| `save_write_bytes` | Apply explicit raw bytes without changing DAT size |

The `save_*` tools operate on exact-size DAT files. They do not open `.clashproj`
archives or provide the desktop's structural scenario commands.

Save tool integers such as byte offsets must be exact and fit a signed 32-bit integer.
A request with a fractional offset fails before any backup or write. Entity pages use
a zero-based offset and a limit of 1–500 (default 50). Map pages decode only the
requested records and retain global indexes, even beyond the playable rectangle.

## Generate a map

Send a `map_generate` request with no output path to preview the [random map](random-maps.md)
in memory. The response includes the seed, size, player starts, garrisons, armies,
unit type IDs and counts of objects. Positions use zero-based row and column.
Supply `outputDirectory` to create a **new folder** under an existing ordinary
parent directory. The tool refuses overwrites and in-place changes.

```json
{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"map_generate","arguments":{"size":100,"layout":"river_duel","seed":42,"humans":2,"richness":"rich","traps":true}}}
{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"map_generate","arguments":{"settingsCode":"RMG1/42/RIVER_DUEL/2/2/TEMPERATE/RICH/REGULAR/NONE/RWT","outputDirectory":"duel-42"}}}
{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"map_generate","arguments":{"size":200,"seed":20261230,"outputDirectory":"World200-20261230"}}}
```

- Omit `seed` for a random unsigned 32-bit value. Use 0 through 4294967295
  for a repeatable result.
- **Classic** defaults to size 100. Choose `layout` (`crossroads`, `ring` or
  `river_duel`), `players`, `humans`, `climate`, `richness`, `forces`, `wardens`,
  `roads`, `towers` and `traps`. See `tools/list` for choices. Alternatively
  pass a `settingsCode` from the desktop or a previous response. Omit the
  seed and individual options when using a code. Both forms accept an
  optional scenario `name`. Export writes a validated `0.dat` and `0.fac` pair.
- **Clash HD** takes only `size` 200, `seed` and `outputDirectory`. Export
  writes `world.map`, `scenario.fac` and `scenario.json`. To play, use the
  seed with the Clash HD launcher's World200 v4 generator.

## Map coordinates

Coordinates are zero-based. The first stored coordinate is X (column) and the
second is Y (row). Each column occupies 100 physical tile slots. For example,
the tile at X 12 and Y 34 is `tiles[1234]`, even on a 60 × 40 map. Tile pages
show `row` and `column`. Use `mapColumn` and `mapRow` in the derived fields for
tiles, armies and buildings, and in waypoint and port summaries.

The raw properties keep their historical names and byte offsets. In raw army
and building properties and waypoints, `tileRow` is X and `tileColumn` is Y.
Reading these values continues to return the same bytes from existing saves.

## Stable record selection

Legacy `objectPath` selectors retain filtered-index meaning, so `armies[0]`
means the first entry in the filtered army view. Use `record` to address the
physical table slot, including holes. These selectors are mutually exclusive.
For example, a complete read request is:

```json
{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"save_read_object","arguments":{"path":"save/0.dat","record":{"kind":"army","slot":499}}}}
```

For a unit, add `"unitSlot": 0` to an `army_unit` or `building_unit` selector:

```json
{"path":"save/0.dat","record":{"kind":"army_unit","slot":499,"unitSlot":0}}
```

The second example shows tool arguments only. Consult the discovered schema for
the full selector set. Physical identity is shared with the desktop inspector;
see [invariants](reverse-engineering/invariants.md).

## Writes and recovery

Structured writes share core validation. Coupled fields cannot be independently
edited through `save_set_property`; use a supported desktop transaction when a
change needs occupancy, ownership, route or FAC updates. Advanced raw-byte writes
can bypass these semantic invariants.

Editing existing saves requires `outputPath` unless `inPlace=true`. Replacing a
separate existing output requires `overwrite=true`. In-place writes create
non-clobbering `.bak`, `.bak.1`, … backups by default (`createBackup` controls
that behavior). The two `save_*` editing tools write only DAT and leave FAC
untouched. Keep the matching FAC when transferring an edited save.
`map_generate` always writes to a new directory when export is requested.

File operations wait for other editor or MCP processes using the same slot under
the same OS account. A write holds both source and destination locks from the
initial read through backup and replacement. If either slot has a pending
export journal, recover it in the desktop editor before retrying.
See [safety and integrity](reverse-engineering/safety-and-integrity.md).
