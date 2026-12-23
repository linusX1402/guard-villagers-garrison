# TODO

All art is a placeholder. Replace a file by overwriting it with the same name and size, then reload resources in game with F3+T (the mod icon needs a rebuild). Nine-slice sprites keep their `.png.mcmeta`, which holds the border sizes. Keep the border from the Notes column if you change a size.

| File | Purpose | Size | Notes |
|---|---|---|---|
| `src/main/resources/assets/guardvillagersgarrison/textures/item/orders_scroll.png` | Garrison Orders scroll item | 16x16 | Transparent background. Shown in inventory, hand and creative tab icon |
| `src/main/resources/assets/guardvillagersgarrison/textures/block/garrison_board.png` | Board (scribe's desk), wood | 32x32 | Opaque atlas of four 16x16 tiles, each mapped 1:1 onto the model by position: top left body panels, top right desk top, bottom left corner posts, bottom right dark trim (top edge, plinth, undersides). Also the break particle |
| `src/main/resources/assets/guardvillagersgarrison/textures/block/garrison_board_details.png` | Board (scribe's desk), details | 32x32 | Opaque atlas of four 16x16 tiles: top left red runner (6 px wide at x 5..10, fringe in the bottom rows), top right shelf book spines and tops, bottom left desk props (books, open book, inkwell, quill), bottom right shelf interior. The model `models/block/garrison_board.json` picks fixed UV regions, so keep the layout when redrawing |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/role/home.png` | Home role icon | 16x16 | Transparent. Guard list and orders screen |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/role/stay.png` | Stay role icon | 16x16 | Transparent. Guard list and orders screen |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/role/area.png` | Area guard role icon | 16x16 | Transparent. Guard list and orders screen |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/role/post.png` | Post guard role icon | 16x16 | Transparent. Guard list and orders screen |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/role/patrol.png` | Patrol role icon | 16x16 | Transparent. Guard list and orders screen |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/frame/panel.png` | Main screen panel | 64x64 | Parchment, 2 px wood border. Nine-slice, border 6 (.mcmeta must be kept) |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/frame/inset.png` | Inset well for lists and cards | 32x32 | Darker parchment. Nine-slice, border 3 |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/frame/title_bar.png` | Dark wooden title bar | 64x18 | Nine-slice, border left 4, top 3, right 4, bottom 3 |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/frame/banner.png` | Heraldic banner over the title bar corner | 18x30 | Transparent outside the cloth. Stretch, no .mcmeta |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/button.png` | Button, normal | 32x16 | Nine-slice, border 3 |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/button_highlighted.png` | Button, hovered or focused | 32x16 | Nine-slice, border 3 |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/button_disabled.png` | Button, disabled | 32x16 | Nine-slice, border 3 |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/button_green.png` | Confirm / apply button | 32x16 | Nine-slice, border 3 |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/button_green_highlighted.png` | Confirm / apply button, hovered | 32x16 | Nine-slice, border 3 |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/button_red.png` | Remove / release button | 32x16 | Nine-slice, border 3 |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/button_red_highlighted.png` | Remove / release button, hovered | 32x16 | Nine-slice, border 3 |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/card.png` | Menu / command card | 48x24 | Parchment with wood edge. Nine-slice, border 4 |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/card_highlighted.png` | Menu / command card, hovered | 48x24 | Gold rim. Nine-slice, border 4 |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/close.png` | Close X in the title bar | 12x12 | Stretch, no .mcmeta |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/close_highlighted.png` | Close X, hovered | 12x12 | Stretch |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/back.png` | Back arrow in the title bar | 12x12 | Stretch |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/back_highlighted.png` | Back arrow, hovered | 12x12 | Stretch |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/scroll_up.png` | Scroll up chevron | 10x10 | Stretch |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/scroll_up_highlighted.png` | Scroll up chevron, hovered | 10x10 | Stretch |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/scroll_down.png` | Scroll down chevron | 10x10 | Stretch |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/scroll_down_highlighted.png` | Scroll down chevron, hovered | 10x10 | Stretch |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/trash.png` | Delete icon button | 10x10 | Transparent. Stretch |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/widget/trash_highlighted.png` | Delete icon button, hovered | 10x10 | Transparent. Stretch |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/bar/background.png` | Progress bar track | 32x8 | Dark inset. Nine-slice, border 2 |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/bar/fill.png` | Progress bar fill | 32x8 | Green. Nine-slice, border 2 |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/icon/check.png` | Requirement met | 9x9 | Green tick in a circle. Transparent corners. Stretch |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/icon/empty.png` | Requirement not met | 9x9 | Hollow circle. Transparent. Stretch |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/map/post.png` | Map marker: guard post | 5x5 | Red and white flag dot. Drawn on the territory map and its legend. Stretch |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/map/patrol.png` | Map marker: patrol waypoint | 3x3 | Small dark dot, drawn on the patrol line of the territory map. Stretch |
| `src/main/resources/assets/guardvillagersgarrison/textures/gui/sprites/map/centre.png` | Map marker: settlement centre | 7x7 | Blue banner pin. Transparent. Stretch |
| `src/main/resources/icon.png` | Mod icon | 128x128 | Shown in the mod list; set by `iconFile` in `neoforge.mods.toml`. Generated by `tools/logo/BlockIconRenderer.java` from the Garrison Board model (also writes `docs/assets/logo.png`, 512x512); re-render with `java tools/logo/BlockIconRenderer.java` when the board texture changes |

## Village buildings

The 15 village buildings: `src/main/resources/data/guardvillagersgarrison/structure/village/<biome>/<type>.nbt` with biome `plains`, `desert`, `savanna`, `taiga`, `snowy` and type `barracks`, `guard_tower`, `armoury`. All 15 are the user's own builds from the test world. Screenshots are in `docs/screenshots/structures/` (README there says how to retake them).

- Never edit the files in `src/main/resources` directly; they are built from `tools/structures/hand_built/` by `java tools/structures/GenStructures.java` (JDK 25, no build needed). The script header lists every cleanup rule and has a `--dump` mode for checking a file.
- To change a building: edit it in the test world's edit grid, press Save on its structure block, run `java tools/structures/GenStructures.java --import`, rebuild and check in a fresh world (the test world's `generated/` copy overrides the mod's file there). Step by step: `docs/test-world.md` "Editing a building".
- Keep when editing: the jigsaw (`minecraft:building_entrance`, pool `minecraft:empty`) on the doorstep at walking level pointing out of the building, and exactly 2 guard spawn markers (data structure blocks with metadata `guardvillagersgarrison:guard_spawn`). Each marker becomes a guard with the better gear.
- Loot: chests and barrels get native loot tables at import; shelves, chiseled bookshelves, armour stands and bed colours are rolled at worldgen by `BuildingDecorProcessor`. Tables, palettes and how to change them: `docs/loot-tables.md`. In-game check: `/garrisondev lootcheck` with `LootCheckDriver` (`docs/test-world.md`).
- Test world with all 15 buildings: `run/saves/Garrison Test Flat`, rebuilt with `/garrisondev grid` (`docs/test-world.md`).
- Still open: the barracks beds can be claimed by villagers; like vanilla village houses (legacy pool elements skip the template's air), grass or flowers that worldgen put there before the building can stay inside a building.

## Garrison streets

How garrison buildings get into villages is in DECISIONS.md (Garrison streets). Check the numbers in game with `/garrisondev streets` (`docs/test-world.md`, "Village distribution check").

- Garrison streets are plain straight streets: no lamps or decoration, the lot beside the path is bare ground until the building is placed. Could get a lamp or a fence later.
- Villages with a garrison have a few fewer pieces than villages without (114 against 122 on average in the check), because the garrison street and its lot take room.
- On steep ground a garrison street is refused (the ground under it must lie within 14 below and 12 above the street's start). Mountain villages therefore get a garrison a little less often; taiga, the hilliest style, showed 67 % with at least one building against 73 % overall.
- `JigsawPlacerMixin.garrison$idOf` duplicates `VillagePieces.templateId`; harmless, could be merged.
