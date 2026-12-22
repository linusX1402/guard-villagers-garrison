# TODO

All art is a placeholder. Replace a file by overwriting it with the same name and size, then reload resources in game with F3+T (the mod icon needs a rebuild).

| File | Purpose | Size | Notes |
|---|---|---|---|
| `src/main/resources/assets/guardvillagersgarrison/textures/item/baton.png` | Baton item | 16x16 | Transparent background. Shown in inventory, hand and creative tab icon |
| `src/main/resources/assets/guardvillagersgarrison/textures/block/garrison_board.png` | Board (scribe's desk), wood | 32x32 | Opaque atlas of four 16x16 tiles, each mapped 1:1 onto the model by position: top left body panels, top right desk top, bottom left corner posts, bottom right dark trim (top edge, plinth, undersides). Also the break particle |
| `src/main/resources/assets/guardvillagersgarrison/textures/block/garrison_board_details.png` | Board (scribe's desk), details | 32x32 | Opaque atlas of four 16x16 tiles: top left red runner (6 px wide at x 5..10, fringe in the bottom rows), top right shelf book spines and tops, bottom left desk props (books, open book, inkwell, quill), bottom right shelf interior. The model `models/block/garrison_board.json` picks fixed UV regions, so keep the layout when redrawing |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/role/home.png` | Home role icon | 16x16 | Transparent. Guard list and orders screen |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/role/stay.png` | Stay role icon | 16x16 | Transparent. Guard list and orders screen |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/role/area.png` | Area guard role icon | 16x16 | Transparent. Guard list and orders screen |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/role/post.png` | Post guard role icon | 16x16 | Transparent. Guard list and orders screen |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/role/patrol.png` | Patrol role icon | 16x16 | Transparent. Guard list and orders screen |
| `src/main/resources/icon.png` | Mod icon | 128x128 | Shown in the mod list; set by `iconFile` in `neoforge.mods.toml` |

## Village buildings (first cut)

The 15 village buildings are a first cut: `src/main/resources/data/guardvillagersgarrison/structure/village/<biome>/<type>.nbt` with biome `plains`, `desert`, `savanna`, `taiga`, `snowy` and type `barracks`, `guard_tower`, `armoury`. Screenshots are in `docs/screenshots/structures/` (README there says how to retake them).

- Never edit the files in `src/main/resources` directly; they are generated. Run `java tools/structures/GenStructures.java` in the repository root (JDK 25, no build needed). The script header explains where each piece comes from and has a `--dump` mode for checking a file.
- The plains barracks is a hand build (`tools/structures/hand_built/plains_barracks.nbt`); the other four barracks are derived from it by swapping blocks per style. Towers and armouries are built in code in the same style.
- To rework a piece by hand: in a creative world load it with a structure block (Load mode, name e.g. `guardvillagersgarrison:village/plains/guard_tower`), rebuild it, save it with a structure block and copy the file from the world's `generated/<namespace>/structure/` folder to `tools/structures/hand_built/<biome>_<type>.nbt`. The script then uses it as the base of that piece. A hand build of a tower or armoury must contain its own jigsaw and guard spawn markers; for a barracks the script adds them (check the coordinates in `barracks()`).
- Keep when editing: the jigsaw (`minecraft:building_entrance`, pool `minecraft:empty`) on the doorstep at walking level pointing out of the building, the floor layer at y=0, and the guard spawn markers as data structure blocks with metadata `guardvillagersgarrison:guard_spawn`.
- Each building has exactly 2 guard spawn markers; each becomes a guard with the better gear. Chests get the building's loot table (`docs/loot-tables.md`).
- Test world with all 15 buildings: `run/saves/Garrison Test Flat`, rebuilt with `/garrisondev grid` (`docs/test-world.md`).
- Still open: a barracks cannot be limited to one per village; savanna and taiga barracks are plain block swaps without an own touch; the barracks beds can be claimed by villagers.
