# Developer guide for reverse-engineering integration

[Documentation index](../README.md) · [Build, run and test](../getting-started.md)

## Modules and sources of truth

- `core` owns byte-backed record views, field descriptors, the transactional `SaveDocument`, lossless FAC framing, `.clashproj` storage, and DAT/FAC pair export.
- `desktop` owns the Compose workspace and Canvas. Views consume immutable document snapshots and select entities by physical `RecordId` values.
- `mcp` owns seven save tools, `map_generate` and the JSON-RPC stdio protocol. The generator is shared with the desktop in `core`. Legacy object paths retain their filtered-index meaning. The optional `record` selector addresses physical slots.

The public compatibility reference is the repository's
[save-format specification](save-format.md) and
[format-evidence notes](format-evidence.md). Kotlin annotations define the
implemented byte windows and masks. `ClashFieldEvidence` carries exceptions
to the default confidence/source, and MCP schema responses expose that metadata.
Changes must be justified by reproducible format observations or compatibility
tests rather than by publishing proprietary program code.

## Working on fields and commands

1. Verify the offset, signedness, packed mask, sentinel, and behavior against the documented compatibility evidence. Preserve unknown portions and avoid promoting a guessed name.
2. Add or adjust the record field and descriptor metadata. Decoding must remain read-only; scalar delegates validate the complete replacement before applying a bounded patch. Keep runtime handles and combined diagnostic state bytes read-only.
3. Route coupled edits through an `EditCommand`, including its DAT, occupancy, FAC, path, and ownership dependencies. Update `PropertyPolicy` so the inspector and MCP cannot bypass the command with an independent scalar write.
4. Test byte preservation, boundary rejection, sparse/packed distinctions, and command rollback. Update the format, invariants, and evidence documents together.

`Save.parse(bytes, charset)` creates a detached record view; `toByteArray()` and
`bytes` return defensive snapshots. Do not turn these views into a second UI
state store. `SaveDocument.execute` copies the current DAT/FAC state, applies a
command, and commits both only after the command succeeds. Undo/redo operates on
those complete states. Advanced raw-byte tooling is separate from validated
structured editing.

## Storage and display conventions

Clash stores vertical strips. For a screen position at column X and row Y,
terrain, occupancy and traps use physical slot `100 * X + Y`. The two map
dimensions store the horizontal span first, then the vertical span. Keep
display coordinates in row/column order for `SaveDocument` commands and
use `toIndex(row, column)` and `fromIndex(slot)` for the conversion.
The legacy scalar names on raw record objects and in MCP properties are
unchanged for compatibility. `tileRow` is the first stored coordinate (X)
and `tileColumn` the second (Y). Derived map rows and columns are visual.

Army/building IDs are their physical table slots. Sparse inactive entries do
not terminate those tables. Unit arrays are packed sequences ending at signed
`-1`; physical unit views retain every slot for diagnosis. Allocation and
structural editing must preserve malformed records rather than quietly reuse
or compact away unexpected data.

## Build and verification

Use [Getting started](../getting-started.md) for the canonical toolchain,
build/test/run commands and Windows package smoke test. The
[MCP interface](../mcp.md) documents the stdio launch and compatibility contract.

The pinned Kotlin/compiler versions match as required by the
[Compose compatibility guide](https://kotlinlang.org/docs/multiplatform/compose-compatibility-and-versioning.html).
Packaging follows the [native distribution workflow](https://kotlinlang.org/docs/multiplatform/compose-native-distribution.html),
with an explicit JDK 21 toolchain for both the runtime image and its console launcher.

Public tests use synthetic fixtures. Packaged application screenshots, original
game loading/actions/save-and-reload, and automated tests are separate evidence
categories. See [implemented scope and status](final-status.md) for the reviewed
repository baseline, [modernization validation](../modernization-validation.md)
for the dated migration record and [original-game acceptance](../original-game-acceptance.md)
for the exact retail route and its limits. Never infer original-game parity from
a green codec test.
