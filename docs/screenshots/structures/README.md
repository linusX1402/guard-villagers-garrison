# Village building screenshots

One picture per village building, taken in game with the dev client (`runClientBackground`) by
`StructureShotDriver` (gametest source set). Each building is placed with `/place template` on a platform in the
sky and seen from the north-west, so the north side and the west side face the camera. The guard spawn markers and
the jigsaw are removed before the shot. The plains barracks is the hand build in
`tools/structures/hand_built/plains_barracks.nbt`; the other barracks are derived from it, towers and armouries are
built by `tools/structures/GenStructures.java`.

| Style | Barracks | Guard tower | Armoury |
|---|---|---|---|
| Plains | ![](plains_barracks.png) | ![](plains_guard_tower.png) | ![](plains_armoury.png) |
| Desert | ![](desert_barracks.png) | ![](desert_guard_tower.png) | ![](desert_armoury.png) |
| Savanna | ![](savanna_barracks.png) | ![](savanna_guard_tower.png) | ![](savanna_armoury.png) |
| Taiga | ![](taiga_barracks.png) | ![](taiga_guard_tower.png) | ![](taiga_armoury.png) |
| Snowy | ![](snowy_barracks.png) | ![](snowy_guard_tower.png) | ![](snowy_armoury.png) |

Files: `plains_barracks.png`, `plains_guard_tower.png`, `plains_armoury.png`, `desert_barracks.png`,
`desert_guard_tower.png`, `desert_armoury.png`, `savanna_barracks.png`, `savanna_guard_tower.png`,
`savanna_armoury.png`, `taiga_barracks.png`, `taiga_guard_tower.png`, `taiga_armoury.png`, `snowy_barracks.png`,
`snowy_guard_tower.png`, `snowy_armoury.png`.

## Retaking them

1. `./gradlew build` (or at least regenerate the templates with `java tools/structures/GenStructures.java`).
2. Create the file `runs/clientBackground/structureshots.txt` (any content).
3. `./gradlew runClientBackground`. The driver creates or opens the world `structureshots`, takes the 15 pictures
   into `runs/clientBackground/screenshots`, deletes the flag file and closes the game.
4. Copy `runs/clientBackground/screenshots/<biome>_<type>.png` here.
