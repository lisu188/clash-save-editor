# Random maps

## HD skirmishes at 200 × 200

Use a decimal seed from 0 to 4294967295. The same seed in **200 × 200 skirmish** in the
[Clash HD launcher](https://github.com/lisu188/clash-hd/blob/3462096cb11c570896dbab5b9a8221ad109f9146/docs/hd/LAUNCHER.md)
recreates the map on landscape revision 4. A new game uses one human and one computer player.
The launcher controls the roster and layout. Each side starts with a castle, 250 gold, 100 peasants,
two garrison units and four armies. Both sides have a builder. Roads join the twelve expansion
sites and four bridges. The generator checks connected land, equal movement costs under a half
turn and wide routes to the sites even after removing the bridges.

The launcher accepts the **seed**. The optional folder export is for inspecting scenario
inputs or using the HD development tools. It contains no executable or ready-to-load save.
Use a new folder. The editor will not replace an existing folder or write over a save slot.

| File | Contents |
| --- | --- |
| `world.map` | 280,001 bytes. Three little-endian 16-bit layers, one byte per trap mask and a theme byte. The offset within a layer is based on `x * 200 + y`. |
| `scenario.fac` | Free-game, player, castle and expansion facts. Coordinates are X then Y. |
| `scenario.json` | World200 scenario v2 metadata with seed, revision, starts, armies, sites, checks and SHA-256 digests. Positions use row (Y) then column (X). |

The original save format holds 100 × 100 physical slots. HD maps are kept out of the
classic DAT writer. The HD launcher handles initialization and persistence for its own games.

### Reproduce a compatibility check

The editor core implements the original MIT-licensed World200 landscape algorithm in Kotlin.
It has no Python or launcher dependency. The reference is
[clash-hd at 3462096c](https://github.com/lisu188/clash-hd/blob/3462096cb11c570896dbab5b9a8221ad109f9146/tools/world200_scenario.py).
In a checkout at that revision run
`python -B tools/world200_scenario.py --landscape v4 --seed 0 --output-dir <new-external-path>`.
Compare all three outputs with the editor export for seed 0.
`./gradlew :core:test --tests '*World200Test'` checks hashes for five seeds, the transpose,
army symmetry, the seed limits and refusal to overwrite. No game files are used by these tests.
