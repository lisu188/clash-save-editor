# Safety and integrity

## Byte and transaction guarantees

DAT input/output remains exactly **586414 bytes**, comprising a 16-byte label and
the original raw `gameData` image. Lazy decoding never invokes a write. Untouched
names, padding, inactive records, and unknown fields remain byte-identical.
Explicit scalar edits reject representation overflow and string encoding/length
errors before patching; masked edits preserve unrelated bits. Player/building
names reserve their terminating NUL byte, while the save label permits 16 bytes.

Structured operations run through `SaveDocument` transactions. A failed command
leaves both DAT and FAC unchanged. Undo/redo restores both buffers, including
occupancy, paths, and supported rule dependencies. Raw-byte MCP writes are an
advanced escape hatch and can violate these semantic guarantees.

## DAT and FAC handling

FAC is losslessly framed as CLIPS text. Independent scalar edits leave it
unchanged. Supported free-game commands update the associated player, building,
site, and trap facts while preserving unrelated text, whitespace, and comments.
Unknown or malformed dependencies block structural commands. Campaign saves
retain their existing logic; the editor does not synthesize replacement campaign
facts. DAT-only inputs remain inspectable and permit independent scalar edits,
but rules-dependent operations require the companion file.

Playable export validates the roster, ownership, footprints, packed units,
occupancy, terrain range, and supported free-game FAC dependencies. Each active
free-game player needs exactly one matching `gameinfo` entry. Drafts can
always be saved as versioned `.clashproj` archives before they become playable.
Exact file size and successful validation do not prove original-game acceptance.

Pair export stages DAT and FAC, creates non-clobbering backups when destinations
exist, records recovery metadata, and then replaces the destinations. Interrupted
exports are detected through a sidecar journal; recovery restores the previous
pair. This is recoverable two-file replacement, not a filesystem transaction
that makes both filenames change simultaneously. Keep both resulting save files
together when copying them into the game's numbered save slots.

The desktop editor and MCP server serialize access to a slot across processes
running under the same OS account. Opening a slot waits for an active export
to finish before reading the pair. If an interrupted export left a journal,
recover the slot before editing it. The game and other file utilities access
the files independently.

MCP retains its established single-DAT write and default `.bak`, `.bak.1`, ... behavior
for in-place writes (see the [`createBackup` option](../mcp.md#writes-and-recovery)).
Those writes neither copy nor reconstruct FAC. Its coupled structured fields are
blocked by the shared policy; deliberate raw writes remain the caller's responsibility.

## Active map and rule changes

Resizing writes column count to the first dimension and row count to the
second. It keeps all 10,000 physical tile records in place. A crop is rejected
if an army (even a hidden one), building, route, trap, site, port, occupancy
entry or active prisoner transfer would leave the map. Expansion checks the
sprite bounds of newly visible cells. Off-map cameras reset to the origin.
Campaign maps and unsupported rule dependencies remain inspection-only for
structural changes. A successful resize undoes in one step.

Free-game turn ownership and viewed player are changed together, selecting
active players only. A building scheme is an optional `schemat` fact with
its active owner's slot, building slot and scheme number 1–3. Explicit updates
replace only facts that reference that building and preserve unrelated bytes.
Starting layouts build a fresh scenario in one transaction. Template layouts
need at least 16×16 tiles for their spacing and support up to five players.

## Reading integrity and balance

Format checks keep the physical table bounds even when an imported logical
dimension exceeds 100. Findings identify the affected player, formation, unit
or map cell where possible. Active path counts must fit 100 waypoints and the
used coordinates must fit the map. A trap or site sharing ground with a
formation is a warning because an in-game save may contain that combination.
The editor still prevents placing a new formation on a trap or site.

Balance totals distinguish the field roster and garrison, report cargo
quantities separately, and sum unsigned 32-bit treasuries in a 64-bit total.
Average health and morale are integer means, excluding cargo. The report
makes no assumptions about a unit's relative combat strength.

## Runtime state and evidence limits

Tile dwords at `+6/+10`, unit auxiliary state at `+18`, army fact handle at `+721`,
and building fact handle at `+463` are runtime state. Handles are read-only
metadata rather than stable identities. Newly allocated records use recovered
initialization, cloning clears fact handles, and affected movement paths/tile
caches are invalidated by supported structural commands. A brush stroke that
repaints existing terrain, roads or overlays preserves tile data and queued
orders. A stroke that changes a surface clears queued army routes and
invalidates the path cache on the changed cells.

The original format has no embedded version, checksum, compression, or
relocation table. Different executable variants cannot be identified by a DAT
version tag. Preserve source evidence, keep copies, and distinguish automated
preservation checks from the separately recorded
[original-game acceptance](../original-game-acceptance.md).
