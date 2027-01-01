# Random maps

After selecting the local GOG installer, choose **Random map** on the welcome
screen or **File → Random map…** (`Ctrl+Shift+N`) in the editor. Enter up to ten decimal digits,
choose **Roll again** for a new one, or use **Previous seed** to undo a roll.
The two targets share the seed. Neither writes to an existing game slot.

- **Terrain** shows the landscape, player starts and unclaimed castle sites.
- **Objects** adds gold dots for treasures, blue for temples, red for traps and
  player colors for armies. Hover over an army or castle to see its owner and
  troops. Repeated units appear together, such as **2 × Highlander, 6 × Light infantry**.
  The order of units in the scenario stays the same.
- **Zones** shows Classic regions. Point to open ground or a site to see how
  many of the map's treasures lie in that region, plus its temple and foundation
  counts. Each 2 × 2 foundation counts once, at its anchor.

Click to zoom to a position or use the mouse wheel. Drag to pan and double-click
or select **Fit map** to restore the full view. Use the flag (**Next starting castle**)
to inspect each side's starting position and garrison up close. Changing the seed keeps the selected
preview layer so you can compare zones or object placement across maps.

For automation, the [map_generate MCP tool](mcp.md#generate-a-map) uses the same
two generators. A preview returns the seed, counts, starting positions and armies
without writing any files.

## Classic scenarios at 100 × 100

Choose **Classic · 100 × 100** and a layout. Select the number of players and
human seats, landscape, treasure density and starting forces. You can give the
scenario a name of up to 15 characters. Select **Open in editor** to start a
new editable free game. Save a project to keep working on it or export
the DAT and FAC together. Generation is one undo step. The map uses the original 100 × 100
storage grid and the editor's normal player, unit, visibility and building operations.

| Layout | First choices |
| --- | --- |
| Crossroads | Expand toward the middle and compete for the central treasury. The main roads converge there. |
| Ring | Expand inland or follow the circuit to either neighboring frontier. |
| River duel | Two players have equal forces and mirrored movement costs. Take a bridge or go around the river. |

**Players** counts regular sides. The first is human. You can make more seats human for
hotseat play. Each side has a castle with 250 gold and 100 peasants, a garrison, scouts,
a vanguard and a builder with an archer. The force preset applies equally to those sides.
A watchtower and a trap can be placed for each player. Every army has a valid active owner.
Optional **Wardens** use another computer slot, bringing the total to at most five. Their
castle is in the center and their patrols start beside frontier foundations. Like other armies,
they can move during the game. The two-player River duel keeps the bridges and excludes Wardens.

### Starting armies and map objects

Each regular player gets the same preset. The builder and archer travel together as
a third army. The numbers in parentheses are unit type IDs used by the save and MCP.

| Preset | Vanguard | Scouts | Garrison |
| --- | --- | --- | --- |
| Militia | Two light infantry (1), archer (9) | Forester (15) | Peasant (0), pikeman (3) |
| Regulars | Heavy infantry (2), pikeman (3), light infantry (1), archer (9), forester (15) | Two light cavalry (5) | Light infantry (1), archer (9), peasant (0) |
| Fantasy | Highlander (16), troll (21), skeleton (23), wizard (24) | Elephant (19), forester (15) | Pikeman (3), crossbowman (10), highlander (16) |

Wardens use light infantry and an archer, a heavy patrol of halberdiers, a crossbowman
and a knight, or a monster patrol with a cyclops, troll, scorpion, skeleton and wizard.
The generator uses land units only. A map with lakes still has land routes between starts.

The generated castle foundations use four consecutive terrain tiles (707–710 or
711–714). Buried treasures use terrain 752 or 755. Unvisited temples use overlays
728, 730, 732, 734, 736 or 738. The FAC lists one location per site. Roads join
their neighbors, and each bridge uses three matched road tiles (877–879 or 880–882).

### How the regions work

The generator builds a graph of home, expansion, frontier and central regions inspired by
[HotA templates](https://h3hota.com/en/template-format) and
[VCMI's map generation design](https://github.com/vcmi/vcmi/blob/c31613e50885340fad77fe459b0c6bebd2bd72c2/docs/developers/RMG_Description.md).
It uses Clash objects and rules. Each region has an unvisited religious site and at least one
nearby buried treasure. Richness controls the number of caches. Frontiers and the central
region have more than home regions. Each unclaimed castle site has a complete 2 × 2 footprint
and a single FAC anchor. A flood fill checks access after excluding occupied structures.
Players on Crossroads and Ring receive equal starting packages. Travel distances can vary.
The original game can move patrols, collect treasure and dismantle a computer player's
watchtower as early as turn one. See the [original-game trial](original-game-acceptance.md#random-map-trial-on-2026-12-30)
for three reproducible examples.

To recreate a Classic start, choose **Copy settings** and paste the code in the **Seed**
field. The code includes the seed, layout, players, landscape, forces, rewards and switches.
For example, `RMG1/42/RIVER_DUEL/2/1/TEMPERATE/NORMAL/REGULAR/NONE/RW-` creates the
standard two-player duel with roads and watchtowers. The scenario name and later edits stay
out of the code. A project and its recovery copy retain both the original settings and
the edited world. Reopening loads the saved world directly. Open the generator again to
preview the original start. Ordinary DAT/FAC exports carry only game data.

For a deterministic core example, call
`RandomMapPlan(seed = 42, layout = Layout.RIVER_DUEL).generate().create()` in
`com.lis.clash.editor.rmg`. Run `./gradlew :core:test --tests '*ClassicMapTest'` to check save
round trips, regions, road connectivity, players and reproducibility.

## HD skirmishes at 200 × 200

Choose **Clash HD · 200 × 200**. Use a decimal seed from 0 to 4294967295 and
select **Copy seed**. The same seed in **200 × 200 skirmish** in the
[Clash HD launcher](https://github.com/lisu188/clash-hd/blob/3462096cb11c570896dbab5b9a8221ad109f9146/docs/hd/LAUNCHER.md)
recreates the map on landscape revision 4. A new game uses one human and one computer player.
The launcher controls the roster and layout. Each side starts with a castle, 250 gold, 100 peasants,
two garrison units and four armies. Both sides have a builder. Roads join the twelve expansion
sites and four bridges. The generator checks connected land, equal movement costs under a half
turn and wide routes to the sites even after removing the bridges.

For the development tools, choose **Export HD files…** and select a parent folder.
The editor creates `World200-<seed>` inside it and refuses to replace an existing
folder. This optional export contains scenario inputs. The launcher takes the
seed directly. The files are separate from Classic saves and HD saved games.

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
