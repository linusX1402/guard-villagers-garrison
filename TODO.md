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
