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

1. Change the building in the edit grid. Keep the floor layer at its height, the jigsaw on the doorstep and exactly 2
   guard spawn markers (data structure blocks with metadata `guardvillagersgarrison:guard_spawn`). If the building
   grows, change the size in its Save structure block. Do not open the chests (that fills them from the loot table and
   the saved chest then holds items instead of the loot table, see `docs/loot-tables.md`).
2. Press Save on the structure block. The file goes to
   `run/saves/Garrison Test Flat/generated/guardvillagersgarrison/structure/village/<biome>/<type>.nbt`.
3. Copy it to `tools/structures/hand_built/<biome>_<type>.nbt` (for example `plains_armoury.nbt`).
4. Run `java tools/structures/GenStructures.java` in the repository root. It uses the hand build as the base of that
   piece and writes `src/main/resources/data/guardvillagersgarrison/structure/village/<biome>/<type>.nbt`. It stops
   with an error if a piece does not have exactly 2 markers.

   Note: while a file for the piece exists under the world's `generated/` folder, the game loads that one instead of
   the mod's file. Delete it from `generated/` after copying, or the grid keeps showing your saved version.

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
