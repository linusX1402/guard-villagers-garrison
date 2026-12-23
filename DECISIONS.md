# Guard Villagers: Garrison - decisions

Agreed on 2026-12-19. Where this file and `guard_villagers_expansion_design_v0.5.md` disagree, this file wins.

## Project

| Topic | Decision |
|---|---|
| Name / mod ID | Guard Villagers: Garrison / `guardvillagersgarrison` |
| Form | Separate NeoForge mod that depends on Guard Villagers 6.x, Minecraft 26.4.x |
| Audience | Public release, singleplayer and servers |
| Dedicated servers | Guard Villagers 6.0.0 crashes on dedicated servers. We wait for a base mod fix and do not patch it ourselves. Until then, document v1 as singleplayer and LAN only. Multiplayer permissions stay in scope |
| License | MIT |
| Language | English only at first, all text translatable |
| Textures | Original placeholders, listed in `TODO.md` with location, purpose and size. Never copy base mod assets (all rights reserved) |
| Repository | Private on GitHub for now, public later. `dev` is the integration branch, `main` is the released code and the default branch |
| Releases | Release Please and Conventional Commits. Releases are named `<mc>-<modver>`, for example `26.4.1-0.1.0`. CurseForge upload runs in CI on GitHub-hosted runners |
| Decision log | This file only, not the licosa wiki |
| Toolchain | JDK 25 (Temurin), NeoForge 26.4.x |

## First version

In scope: home position, reputation and commander rank, Garrison Board, Garrison Orders scroll with block-outline previews, territories, assignment, roles (area guard, post guard, simple patrol).

Later: dormant follower recovery, mounted guards, barracks structure, patrol pairs, night watch, reinforcements, painted walkways, skill progression.

## Rank and reputation

- Commander rank is **global for the whole world and permanent** once earned. This replaces the per-settlement rule in the design document.
- To earn it: reach the reputation threshold, complete one defence service (a raid, or enough hostile kills), then confirm at a Garrison Board.
- Target effort: a few in-game days of trading and defending, or one won raid plus some trading. Configurable.
- Reputation is **one global score per player**, stored by our mod. Vanilla trading, curing and crimes feed into it.
- Diminishing returns: the activity multiplier is global, the general help multiplier is per village. Floor 1%, gradual recovery over time, raids decay hardest.
- Creative, spectator and fake players neither earn nor lose reputation. Mobs from spawners, spawn eggs, dispensers and commands give nothing, and neither do mobs they turn into (drowned, frozen, split slimes) or villagers cured from such zombie villagers.
- Only players who get the vanilla raid win (they killed a raider) are credited for a raid.
- Each player has a recent activity log per settlement: the last 8 events, saved in the world data (old saves load without it). An event of the same kind within 6000 game ticks (5 minutes of play, a quarter of a Minecraft day) of the newest entry merges into it and counts how often it happened. Amounts are the real reputation change after diminishing returns and clamping, so 0 is possible. Admin commands are not logged. Only the player sees their own log.
- Logged: trading, curing, hostile kills, raids, hurting a villager, killing a villager, killing a guard. Hurting a guard is a penalty but is not logged (it has no log kind).

## Settlements

- Villages are detected automatically, so villages without a board still count. Detection happens when a guard there looks for a home, a board is placed, or a player earns reputation there. The base mod only puts guards in some villages.
- A Garrison Board can also turn any other place, such as a castle, into a settlement.
- A detected village is registered once with a saved ID at its bell or center. Later detections near that point count as the same village. A board placed inside it joins that village instead of creating a second one.

## Command permissions

- Commanders can order unclaimed guards and their own guards. Another player's guards need that player's permission.
- Without the rank, a player can give their own recruits simple orders only: follow, stay, set home.
- Our mod stores its own commander per guard. The base mod changes its owner whenever someone opens a guard's inventory, so that value is not used for authority.
- Following works for commanders and for a player's own recruits without Hero of the Village.
- Inventory access stays as in the base mod.
- Taking away someone's trust ends any follow they were leading for you, at once if the guard is loaded, otherwise within a second of it loading. This is not a dismissal: a home guard left far away keeps its stored home and counts as away.
- A guard that is led and has no commander becomes claimed by its leader when a trusted player gives it a stay, home or assignment order. A leader without the rank is replaced by the player who gave the order.
- Spectators and dead players cannot give orders, edit territories or change trust, including through the bell and the base mod's inventory buttons.
- Trust by name needs a name that matches exactly one known player. The name is refreshed at login; another account that logs in under it takes it over.
- One commander can fill all 32 territory slots of a settlement, and only the owner or someone they trust can delete those territories on the board. Operators solve this with `/garrison territory list` and `/garrison territory delete`, which work on any territory, whoever owns it, and also from the console. Guards assigned there go home, as after a normal deletion. Because a deletion is final, `delete` only works on a settlement whose radius covers the position, and behind `/execute` nothing is suggested, since the game only tells us where the player stands. Alternatives considered: a limit per player, or leaving it for later.
- Territory names lose hidden characters (bidi controls, zero-width characters and the like) when they are set, and names with section signs or control characters are refused. Command output shows names in quotes. Names that only differ in such characters, spacing or letter width count as the same name there, and the command then asks for the ID. Letters that merely look alike, such as Latin and Cyrillic a, count as different.
- Players without operator permission do not see `/garrison` at all, since every subcommand needs it.
- Removing an area, post or patrol point with the scroll has no distance limit, since only players who may edit the territory can do it. Adding is limited to 64 blocks.

## Board and Garrison Orders

- Board (craftable): standing, guard list, names, assignments, roles, rank confirmation.
- Guard Orders (sneak + right-click a guard, or the Guards page) uses command cards with an icon, title and one-line description: follow/lead, stay, set home, assign, rename, release. Assign, Rename and Release are sub-pages with a back arrow and Apply/Save/Release plus Cancel. Without the rank only the four simple cards show, with a note on how to get the rank.
- Screens size to their content and the window (panel height is the content height, at most the window minus a margin and 360 px), so Guard Orders is no longer fixed at 300x232. When the cards do not fit, guard cards switch to compact one-line cards with the description in the tooltip. Red buttons use light labels.
- Garrison Orders scroll (`garrison:orders_scroll`, shapeless: 2 paper, string, ink sac; works only with the rank). It replaces the baton, dropped without an alias since the mod is unreleased. Internal names follow (`client.orders`, `Orders*`, `*.orders.*` lang keys). It draws areas, places posts and routes, assigns a clicked guard.
- A territory has several named routes (at most 8, 32 points each) instead of one patrol list; each has an id, a name and a join index. Posts have names too. An old single patrol list loads as one route "Route 1". A small box asks for the name when a post or route is created; R renames the aimed one.
- Join model: sneak + click a point finishes the route there. The guard walks indices 0..n-1, then the join index J, then J-1 down to 0, then repeats. No join means J = 0 (loop, as before). The join follows its point when indices shift. If the join point is removed, a new point is appended at its block and becomes the join; if it was the last point, the new last point becomes the join. A plain click on a point selects it and later clicks insert after it; with nothing selected a click starts a new route. Remove mode deletes any point, sneak + click a whole route.
- Route assignment: right-click a guard with the scroll, then click a route point. A guard with no route walks the first route. The Assign page of the Guard Orders screen also has a route picker: with the Patrol role it lists the routes, and routes with fewer than 2 points are disabled. The guard header shows the route name.
- Board Territories lists named posts and routes, each with an inline Rename. Deleting a route asks for confirmation; deleting a post is instant. The map draws every route and its join line. The Help page has a Garrison Orders section. `Territory.patrol()` and the 3-argument `GuardAction.Assign` are gone; Assign always carries a route id.
- Floor rule, the same on client and server: a sturdy top face, a full 1x1 block with collision top of at least 0.75 (soul sand, dirt path, farmland, mud, honey), or any stairs. Bottom slabs, carpets and fences are refused.
- Previews are outlines of whole blocks: a post is its two air blocks, a point one. Areas draw the standable blocks (valid floor with 2 blocks of headroom) at any height in range, merged per connected patch, the union of a territory's areas once. The standable scan is budgeted and cached. Post and route name labels scale with distance (1x to 3x), show within 32 blocks and only for the active territory.
- Areas: rectangle from two corners, or circle from center and scrolled radius. Sneak-scroll switches mode. Height is adjustable.

- All UI text must be fully readable at GUI scales 2, 3, 4 and auto and at the 320x240 minimum: it wraps or scrolls. Only guard, player and territory names may be shortened, with the full name in a tooltip.
- The screens use GUI sprites in the vanilla GUI atlas with nine-slice scaling (parchment panel, wooden title bar, banner), so the panel still adapts to the window. Icons are vanilla item stacks.
- The board opens on an overview hub with cards for Standing, Guards, Territories, Trust and Help. Each sub-page has a back button.
- The rank ladder on the Standing page is UI only: it displays the existing `RankProgress` and adds no rules. Its Confirm button sends the same confirm request as before; the server still decides.
- The Help text follows the README (earning the rank, recruiting with a sword, bell, Garrison Orders scroll, roles, trust). The recruiting and bell wording rests on the owner's description of the base mod; the code only shows that the converting player becomes commander.
- Territory colours come from a fixed 14-colour palette by position in the territory list (`TerritoryColours.of(int index)`), so neighbouring territories differ. They are purely client-side, so nothing about them is saved or sent, and a colour can change when territories are added or removed.
- The parchment sprites are calm paper: tileable low-contrast mottling instead of per-pixel speckle (the nine-slice centre tiles, so the field repeats seamlessly). The wooden title bar deliberately keeps its plank grain. Cancel uses a grey button variant.
- The progress bar is one shared widget: its label is white with a dark outline so it reads at any fill; above the maximum it shows "(N needed)" and the bar is clamped.
- `LangKeysPresentTest` fails when a lang key named in the sources is missing from `en_us.json` (dynamic key families are checked by prefix only). It was added after a regression with missing keys.
- Page building blocks live in `client/screen/widget` (PlayerRow, Swatch, SectionHeader, RoleLine, CheckLine, ProgressBar, MenuCard). Text blocks that straddle a scroll edge draw only the lines that fit.
- The guard preview (`GuardPreviewWidget`) is a client-only stand-in `Guard` that is never added to the level, so it works for guards the client has not loaded. The server sends the equipment (six slots and the skin variant) in the snapshot (`GuardEquipment` in `GuardEntry`); the stand-in copies it, or the real guard's gear when that one is loaded. Motion is idle only (slow sway, head turn, arm bob), no mouse or drag. GuardPanel shows it at the right of the header: always on the Guard Orders screen, on the Board's guard detail only when the window is at least 300 GUI px tall, since the header is tight there. Otherwise nothing is added and the layout does not change.
- The Territories page shows a read-only territory map preview (below the action buttons in the detail column; it appears only when it fits whole in the visible area, so scroll to it). The client draws it itself from the chunks it has loaded, in vanilla map colours on map paper; unloaded parts stay blank paper. It samples a fixed 192x192-block square around the settlement centre, never loads chunks and refreshes about every 2 seconds. Nothing is sent or saved. Editing stays with the scroll. The view starts fitted to the selected territory (or all of them); the mouse wheel zooms around the cursor (down to 16 blocks across, out to the whole sampled square), dragging pans and a double-click returns to the fit. The zoom lasts while the screen is open and resets when the selection changes.
- Map overlays: areas as translucent fills with an edge, posts, patrol routes with waypoint dots, the settlement centre and the player. The zoom is the selected territory's bounding box (areas, posts, patrol points) plus 8 blocks, at least 48 blocks, clamped to the sample; with nothing selected it fits all territories. The selected patrol is a 3 px line with a dark edge, unselected territories are dimmed to about 45 %. Hovering shows a tooltip for areas, posts and patrol points; a legend sits below.
- The action-bar messages of this mod are drawn by an own HUD layer that wraps. Messages from vanilla and other mods are left alone; the newest message wins.

## Guard behaviour

- One territory and one role per guard. A territory can have many separate areas.
- Guards chase a limited, configurable distance outside their territory, then return. Posted guards have a much shorter limit.
- Unassigned village guards automatically get a home at their village.
- A home guard that someone else moves far from home (lead, boat, portal) keeps its home and counts as away. Only a guard whose follow just ended takes the spot as its new home. An away guard that is brought back within range is no longer away.
- An assigned guard on its way to its territory keeps walking after a save and reload, however far away it is. A guard that was waiting as away still waits, and so does one whose territory was deleted in the meantime if its home is too far away.
- A guard that cannot reach its post waits beside it and retries every 10 seconds instead of wandering off.

## Village buildings

- Barracks, guard tower and armoury exist in all five vanilla village styles (plains, desert, savanna, taiga, snowy). Zombie villages get none.
- Decided on 2026-12-23: the user's in-game builds are the source of truth for all 15 layouts. The user edits them in the test world and saves them with a structure block; `java tools/structures/GenStructures.java --import` copies the saves to `tools/structures/hand_built/` and builds the shipped templates from them ("reimport", see `docs/test-world.md`). The importer drops saved guards, dropped items, the save structure block and the dirt or grass ground at y=0 (the village terrain stays), keeps armour stands, item frames, paintings and cushions, and fails unless a building has exactly 1 entrance jigsaw and 2 guard spawn markers. The snowy barracks and guard tower entrance becomes spruce planks. The procedural builders are gone (git history).
- The barracks keeps the hand build's four beds. Villagers can claim them like any village bed.
- They generate in new villages, on their own garrison streets (see Garrison streets), not in the house pools. The garrison pool elements are `legacy_single_pool_element`s with the processor list the vanilla houses of that style use (`mossify_10_percent` for plains and taiga, `empty` otherwise). On `ServerAboutToStartEvent` the garrison streets are appended to the vanilla `minecraft:village/<style>/streets` pools; NeoForge has no data-only way to extend an existing pool, and replacing the vanilla pool files would clash with every other village mod. The private pool lists are reached through an accessor mixin (`StructureTemplatePoolAccessor`).
- Weights are config (`villageBuildings`): `count0..count3` say how many garrison buildings a village gets (default 30/55/13/2 for 0/1/2/3), `barracks` 2, `guardTower` 1 and `armoury` 1 weigh the types within the garrison pool (0 turns one off). A village never gets a type twice.
- The barracks holds the scribe's desk (board). Guard spawn points in the templates are data structure blocks with metadata `guardvillagersgarrison:guard_spawn`, exactly 2 per building (the generator refuses other counts). Each becomes one guard when the building generates, and the spot becomes air (see Guards from world generation).
- Loot (decided on 2026-12-23): the importer strips every item from chests and barrels and gives each a native `LootTable` by rule: chests `chests/village/<style>/<type>`, barrels by building and floor (`barrels/village/<style>/{barracks_loft,barracks,guard_tower,armoury}`). These are wrappers from `tools/loot/GenLootTables.java` around a base table per kind, plus the style's tipped arrows (vanilla where a biome archer exists: snowy Slowness like the Stray, desert Weakness like the Parched; proposals for plains, savanna and taiga; no Freezing, nothing shoots it) and, for snowy, ice balls and snowballs. The loot stays modest, and no table of the mod contains torches.
- Worldgen decor (decided on 2026-12-23): shelves, chiseled bookshelves and armour stands have no loot table support, so the structure processor `BuildingDecorProcessor` fills them while the building generates: shelves from `shelves/village/<kind>` (barracks weapons, snowy barracks fish, armoury swords and crossbows with a rare potion, tower odds and ends), chiseled bookshelves with books and level 1 enchanted books (block states match the slots), armour stands with leather to iron armour per slot (some bare). Each roll is seeded from the world seed and the position, so chunk-by-chunk placement agrees. On any error the block stays as it is.
- Bed colours (decided on 2026-12-23): per building, 50% keep the template's beds, otherwise all coloured beds get one colour from the bed colours vanilla uses in that style's houses (plains white/yellow, desert lime/green/cyan, savanna orange/red, taiga purple/blue, snowy blue/white/red). Straw beds never change. Details: `docs/loot-tables.md`.
- A board placed by worldgen is not registered as a settlement board until something detects the village (see Settlements).

## Garrison streets

Decided on 2026-12-23.

- Mechanism: garrison buildings are not in the house pools. Each style gets two garrison streets (`guardvillagersgarrison:village/<style>/streets/garrison_straight_01` and `_02`, made by `tools/structures/GenStreets.java`), added to `minecraft:village/<style>/streets` on `ServerAboutToStartEvent` (weight `garrisonStreetWeight`, default 4; vanilla streets weigh 3 or 4). A garrison street is a short straight street whose side entrances only offer the pool `guardvillagersgarrison:village/<style>/garrison` (barracks, guard tower, armoury with the `barracks`/`guardTower`/`armoury` weights). That pool falls back to `minecraft:empty`, so a house never takes a building's lot.
- Cap: a mixin on the jigsaw placer (`JigsawPlacerMixin`, rules in `GarrisonQuota`) rolls a number of buildings per village from `count0..count3` (default 30/55/13/2) and thins out the candidates: never a type twice, never more buildings than rolled, never more garrison streets than rolled or than building types in the pool, one building per street, and no garrison street at the last jigsaw depth (its building could not attach there). The roll is seeded from the village centre, not from the placer's random, so vanilla's sequence is unchanged. While a street is still missing, garrison streets are tried first with chance `garrisonStreetPromote` (0.3).
- Slopes: a building stands on the ground at its door, but vanilla wants it inside the street's box, which starts at the ground of the street's start. On real terrain about a third of the garrison streets stayed empty that way (the flat gametest level never showed it). So a garrison street is checked before it is placed: the ground under it must lie between 14 below and 12 above the bottom of its box (`GarrisonQuota.streetLotFits`), and the space below (down to the ground) and above its box must still be free; that space is then reserved for its building. Otherwise the street counts as not fitting and vanilla tries its next candidate.
- Measured (403 villages of all five styles, seed 20261223, `/garrisondev streets 40 startsOnly`, see `docs/test-world.md`): 27/59/13/1 % with 0/1/2/3 buildings, 73 % with at least one; no type twice; every garrison street holds exactly one building. Villages with a garrison have a few fewer pieces (114 against 122 on average) because the lot and the street take room.
- Zombie villages: none of their pools get garrison streets or buildings, so they never have a garrison (0 of 9 in the check).
- Armouries: each armoury spawns 1 to 3 unemployed adult villagers (tag `guardvillagersgarrison.armoury_villager`, persistent) on free floor next to its guard spawn markers, seeded from the piece position (`ArmouryVillagers`). Barracks and towers get none.
- Existing config files keep the count weights they were written with (old defaults 40/50/8/2); change them by hand or delete the `villageBuildings` counts to get the new defaults.

## Guard ownership, limits and settlements (planned)

Decided on 2026-12-23. Full spec: `docs/plans/guard-ownership-and-limits.md`; where it and this file disagree, the spec wins until it is implemented and folded in here.

- Membership of a settlement becomes explicit (village-born, or moved in at the board), no longer by position. Guards can be owned by a player and/or members of a settlement; ownerless non-members are strays.
- Caps: 32 guards per settlement (all members), 8 personal guards per player (owned, not in a settlement). Over the cap: existing guards stay, nothing new joins. Later the settlement cap can grow (reputation, payment, villagers, quests).
- Recruiting a village guard: 150 global reputation plus rising emeralds (8, +4 each); converting a villager needs 200 reputation; recruiting a stray costs 6 emeralds. Unrecruited village guards stay in their village and cannot follow.
- Shapes of village settlements reach 128 from the centre, board settlements keep 192. Settlements get names (Waystones name if present, else an original generated medieval name; renamable). Boards can dissolve a settlement; config can turn off village detection.
- Guards that cannot reach their spot become "stuck" instead of retrying forever; path searches are staggered; a new Personal Guards screen (keybind) with one camp area and two posts. Help is shared between board and personal screen and must always describe the current behaviour.

## Guards from world generation

Decided on 2026-12-22.

- The addon spawns the initial village guards itself, and the base mod's own village spawn is switched off. The base mod only filled the first village of each server run (see Base mod facts), so most villages had no guards.
- Where: around the town centre piece (`minecraft:village/<style>/town_centers/...`) of plains, desert, savanna, taiga and snowy villages, spread on a ring around the middle of the piece, each on the lowest spot with solid footing and two free blocks. Only spots inside the town centre piece are used, because later pieces never overlap it. Zombie villages get none, like before: their town centres have no iron golem piece.
- How many: config `worldgenGuards.villageGuards`, default 6 like the base mod, 0 turns it off. Every generated village, every server run.
- How: a mixin on `SinglePoolElement.place` (return), the same hook the base mod uses. A piece is placed once per chunk it touches, so each spot is computed from the piece alone and a guard spawns only in the call whose chunk holds its spot. Guards are made like the base mod makes them (`create` on the server level, `finalizeSpawn` with reason `STRUCTURE`, `addFreshEntityWithPassengers` on the region), so they get the biome variant, are persistent and roll the base mod's equipment table on their first tick.
- Switching the base spawn off: the vanilla village entries (`minecraft:village/...`) are removed from the base mod's config list `Structure pieces that spawn guards` in memory, before every server start and after every load or reload of that config. Entries for other structures stay. Alternatives weighed: a mixin into the base mod's handler (it is merged into a vanilla class under a generated name, too fragile), editing the config file (would stay changed without the addon). Only an explicit save of the base config, for example from a config screen, would write the shortened list.
- Garrison buildings: each marker becomes one guard with better gear from `data/guardvillagersgarrison/loot_table/entities/building_guard.json` (type `guardvillagers:slot`, like the base mod's table): each armour piece 85% iron or chainmail, main hand sword 45 / crossbow 35 / iron spear 20, shield 50%, sometimes Protection I, Sharpness I, Quick Charge I or Unbreaking I. The base mod's own roll is switched off for these guards. Drop chances are the base mod's (`chanceToDropEquipment` on everything in the guard inventory).
- Vanilla's data marker hook (`handleDataMarker`) is dead for template pieces in 26.4: the structure block ignore processor removes the markers before they are handed over. The markers are read from the template in the same mixin instead.
- Spears: the base mod already has a spear goal for kinetic weapons. The addon overrides the base mod's `guardvillagers:entities/guard_armor` table with a copy that adds `minecraft:iron_spear` at weight 10 (sword, crossbow, bow and axe stay at 25).
- Test world: `run/saves/Garrison Test Flat` in the dev client, with all 15 buildings placed like worldgen and a raw edit copy (`docs/test-world.md`). `/garrisondev` (gametest source set, dev only) rebuilds the grids and runs the checks.

## Base mod facts (source read at commit b7776ef)

- Code is MIT, assets are all rights reserved.
- Following already teleports at 12 blocks or more, but only when the guard has no target and the owner is loaded in the same level.
- Following requires Hero of the Village by default (`followHero`).
- Inventory access needs reputation 15, Hero of the Village, or being the stored owner.
- A single patrol position per guard already exists (`PatrolPos`, `Patrolling`).
- The server does not check permission in `GuardSetPatrolPosPacket`.
- Guards spawn at configured village pieces, 6 per village by default. The base mod spawns them at the origin corner of a matching single pool element (`SinglePoolElementMixin`, config `Structure pieces that spawn guards`, default `minecraft:village/common/iron_golem`), and a flag on the shared element instance lets each listed element spawn guards only once per server run. The addon replaces this (see Guards from world generation).
- Guard equipment is the loot table `guardvillagers:entities/guard_armor` of the base mod's context type `guardvillagers:slot`; its function `guardvillagers:slot` puts each item into a slot. `finalizeSpawn` only sets `spawnWithArmor`, the roll happens on the first `aiStep`. Equipment drops from the guard inventory with the config chance `chanceToDropEquipment`.
- Guards have a spear goal (`PassiveMobSpearUseGoal`) for any main hand item with the kinetic weapon component, next to the normal melee goal.
