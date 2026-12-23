# Test world with all garrison buildings

The dev client (`./gradlew runClient`, game folder `run/`) has the world **Garrison Test Flat**
(`run/saves/Garrison Test Flat`). `run/` is ignored by git, so the world survives branch switches and merges.

It is a superflat world in creative with cheats, no generated structures, time fixed at noon, weather off and no
natural mob spawning (`advance_time`, `advance_weather`, `spawn_mobs`, `spawn_patrols`, `spawn_wandering_traders` are
false). The world spawn is at (60, -60, -14), north of the grids and between them.

## Layout

Two grids of the 15 buildings. Rows run from north to south: plains, desert, savanna, taiga, snowy (24 blocks apart).
Columns: barracks (x 0), guard tower (x 18), armoury (x 35). A sign in front of each building names it.

- **Worldgen grid** (x 0 to 45, z 0 to 110): every building placed exactly like world generation places it, as a
  village house pool element with the style's processor list (mossy stone for plains and taiga), jigsaws replaced by
  their final state and each guard spawn marker turned into a guard. So every building has its 2 guards with the better
  gear. The guards walk around; that is fine.
- **Edit grid** (x 80 to 125): the raw templates, with the guard spawn markers (data structure blocks) and the jigsaw
  still in place. A structure block in Save mode sits one block north-west of each building's corner, already set to
  the building's name (`guardvillagersgarrison:village/<biome>/<type>`), offset and size.

## Editing a building

The buildings you save in the test world are the source of truth for the layouts. The workflow ("reimport"):

1. Change the building in the edit grid and press **Save** on its structure block. Keep the jigsaw on the doorstep and
   exactly 2 guard spawn markers (data structure blocks with metadata `guardvillagersgarrison:guard_spawn`). If the
   building grows, change the size in its Save structure block. Opening chests or filling shelves does no harm: the
   importer strips all container items. The file goes to
   `run/saves/Garrison Test Flat/generated/guardvillagersgarrison/structure/village/<biome>/<type>.nbt`.
2. Run `java tools/structures/GenStructures.java --import` in the repository root (JDK 25, no build needed). It copies
   all 15 saves from that folder (another folder can follow `--import`) byte for byte to
   `tools/structures/hand_built/<biome>_<type>.nbt` and builds the 15 templates in
   `src/main/resources/data/guardvillagersgarrison/structure/village/<biome>/<type>.nbt`. Cleanup: saved guards,
   dropped items, the save structure block and the dirt or grass ground at y=0 are dropped; container items are removed
   and every chest and barrel gets its loot table by rule; shelves and chiseled bookshelves are emptied (the decor
   processor fills them at worldgen); the snowy barracks and guard tower entrance becomes spruce planks. It stops with an
   error if a building does not have exactly 1 entrance jigsaw and 2 markers, or points at a missing loot table. The
   header of the script lists every rule; `--dump FILE` prints a template.
3. Rebuild, or run `./gradlew processResources`, then `/reload` in a running game.
4. Check the result in a **fresh world** (for example with the lootcheck below). While a file for a building exists
   under a world's `generated/` folder, that world loads it instead of the mod's file, so the test world keeps showing
   your raw save, not the imported template. Keep the files in the test world's `generated/` folder: they are what the
   next `--import` reads. (Deleting one there makes the test world use the mod's file again, but the next import then
   fails until you save that building again.)
5. Commit `tools/structures/hand_built/` and the regenerated templates together.

Loot and decor of the buildings: [loot-tables.md](loot-tables.md).

## Checking the loot and decor

`LootCheckDriver` (gametest source set) checks the shipped templates in a fresh world:

1. Create `runs/clientBackground/lootcheck.txt` (any content).
2. `./gradlew runClientBackground`. It stops by itself after a few minutes.
3. Read the `[lootcheck]` lines in `runs/clientBackground/logs/latest.log` and the pictures in
   `runs/clientBackground/screenshots/`.

The driver deletes and recreates the superflat world `garrison lootcheck`, force-loads x 0..143, z 0..359 and runs
`/garrisondev lootcheck`: each of the 15 buildings is placed 6 times (rotations none, 90, 180, 270, then none and 90
again, at varied offsets), one `place()` call per chunk column like world generation. Per placement it logs the loot
table of each chest and barrel (a missing one is a problem), filled and empty shelves, chiseled bookshelves whose
`slot_N_occupied` states do not match their books, the armour stand gear, the bed colours (both halves, straw beds
unchanged), the entrance block (spruce planks for the snowy barracks and tower), the guards (exactly 2) and item
entities (none). Then it unpacks every container and logs one sample per table, three shelf, bookshelf and stand
samples, a summary per building and `RESULT ... CLEAN` or the number of problems. Screenshots with the GUI hidden:
`plains_armoury_interior`, `snowy_barracks_interior` (beds), `snowy_barracks_shelves`, `tower_bookshelf`, `lootcheck_overview`.

Then it deletes and recreates the normal world `garrison lootcheck villages` and runs `/garrisondev lootvillages 20`: the
same checks on the garrison buildings of naturally generated villages (the real world generation path through
`WorldGenRegion`), plus the number of floor blocks with air under them. Screenshots: `natural_snowy_exterior`,
`natural_armoury_interior`, `natural_barracks_interior`, `natural_tower_exterior`. Look for `Garrison building decor failed` in the log as well.

## Rebuilding the grids

After regenerating the templates: run `./gradlew processResources` (or a full build), then in game `/reload` and
`/garrisondev grid`. The command (dev only, gametest source set, needs cheats) clears the grid area, places both grids
again and writes a check per building to the log (`[garrisondev]`: number of guards, leftover structure blocks, gear).

## Recreating the world

The world was made by `TestWorldDriver` (gametest source set) in the background client:

1. Create `runs/clientBackground/testworld.txt` (any content).
2. `./gradlew runClientBackground`. The driver creates or opens `Garrison Test Flat` in `runs/clientBackground/saves`,
   sets the game rules, builds the grids, checks the guard gear tables, then makes a throwaway normal world
   (`garrison villagecheck`) where it generates up to 15 villages and counts their guards, runs a spear test and stops the
   game. Results are in `runs/clientBackground/logs/latest.log` (`[testworld]`, `[garrisondev]`).
3. Copy `runs/clientBackground/saves/Garrison Test Flat` to `run/saves/` (with the dev client closed or at least not
   in that world).

## Village distribution check

How many garrison buildings villages get in a normal world, and whether the rules hold (`StreetCheckDriver` and
`StreetDevCommands`, gametest source set, dev only):

1. Create `runs/clientBackground/streetcheck.txt`. Empty runs everything; lines in it change the run: `quick` skips
   the full generation and the screenshots, `perStyle N` changes the sample (default 40), and each
   `regen c0 c1 c2 c3` line rebuilds the same village starts with other count weights (tuning without a restart).
2. `./gradlew runClientBackground`. The driver deletes and recreates the normal world `garrison streetcheck` (seed
   20261223) and runs:
   - `/garrisondev streets 40 startsOnly`: walks the village placement grid outwards from 0,0 and reads every village
     start (structure starts only, no terrain is built) until each style has 40 villages, about 400 villages in a
     minute. One `[streets] village` line per village, then the distribution of 0/1/2/3 buildings per style and
     overall, villages with a type twice, garrison streets without exactly one building, buildings outside a garrison
     street, zombie villages with garrison pieces (all must be 0) and the average pieces with and without garrison;
   - `/garrisondev streets 6`: generates 6 villages per style from that sample (mostly ones with a garrison) and every
     zombie village found, and checks that every garrison building has 2 guards and every armoury 1 to 3 villagers
     tagged `guardvillagersgarrison.armoury_villager`;
   - a screenshot from above of the first garrison building per style (`screenshots/street_<style>.png`, GUI hidden).

   Then it deletes the flag file and stops the game. Results: `[streets]` lines in
   `runs/clientBackground/logs/latest.log`.
3. The config of the background client is `runs/clientBackground/config/guardvillagersgarrison-synced.toml`. A config
   written by an older version keeps its old count weights; check `villageBuildings` before comparing numbers.
