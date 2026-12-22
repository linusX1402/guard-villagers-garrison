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
| Repository | Private on GitHub |
| Decision log | This file only, not the licosa wiki |
| Toolchain | JDK 25 (Temurin), NeoForge 26.4.x |

## First version

In scope: home position, reputation and commander rank, Garrison Board, baton with area preview, territories, assignment, roles (area guard, post guard, simple patrol).

Later: dormant follower recovery, mounted guards, barracks structure, patrol pairs, night watch, reinforcements, painted walkways, skill progression.

## Rank and reputation

- Commander rank is **global for the whole world and permanent** once earned. This replaces the per-settlement rule in the design document.
- To earn it: reach the reputation threshold, complete one defence service (a raid, or enough hostile kills), then confirm at a Garrison Board.
- Target effort: a few in-game days of trading and defending, or one won raid plus some trading. Configurable.
- Reputation is **one global score per player**, stored by our mod. Vanilla trading, curing and crimes feed into it.
- Diminishing returns: the activity multiplier is global, the general help multiplier is per village. Floor 1%, gradual recovery over time, raids decay hardest.
- Creative, spectator and fake players neither earn nor lose reputation. Mobs from spawners, spawn eggs, dispensers and commands give nothing, and neither do mobs they turn into (drowned, frozen, split slimes) or villagers cured from such zombie villagers.
- Only players who get the vanilla raid win (they killed a raider) are credited for a raid.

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
- Removing an area, post or patrol point with the baton has no distance limit, since only players who may edit the territory can do it. Adding is limited to 64 blocks.

## Board and baton

- Board (craftable): standing, guard list, names, assignments, roles, rank confirmation.
- Baton (craftable, works only with the rank; the item may change later): draws areas, places posts and patrol points, assigns a clicked guard.
- Areas: rectangle from two corners, or circle from center and scrolled radius. Sneak-scroll switches mode. Height is adjustable.

- All UI text must be fully readable at GUI scales 2, 3, 4 and auto and at the 320x240 minimum: it wraps or scrolls. Only guard, player and territory names may be shortened, with the full name in a tooltip.
- The screens draw their own panel instead of a fixed background texture, so they fit small windows.
- The action-bar messages of this mod are drawn by an own HUD layer that wraps. Messages from vanilla and other mods are left alone; the newest message wins.

## Guard behaviour

- One territory and one role per guard. A territory can have many separate areas.
- Guards chase a limited, configurable distance outside their territory, then return. Posted guards have a much shorter limit.
- Unassigned village guards automatically get a home at their village.
- A home guard that someone else moves far from home (lead, boat, portal) keeps its home and counts as away. Only a guard whose follow just ended takes the spot as its new home. An away guard that is brought back within range is no longer away.
- An assigned guard on its way to its territory keeps walking after a save and reload, however far away it is. A guard that was waiting as away still waits, and so does one whose territory was deleted in the meantime if its home is too far away.
- A guard that cannot reach its post waits beside it and retries every 10 seconds instead of wandering off.

## Village buildings

- Barracks, guard tower and armoury exist in all five vanilla village styles (plains, desert, savanna, taiga, snowy). Zombie villages get none. The templates are generated by `tools/structures/GenStructures.java` (see TODO.md).
- The plains barracks hand build is the style reference: stone walls in a log frame, beam ring with protruding beam ends, fence-bar windows, gable roof with a thick eave and slab finials, hanging lanterns under the overhang. The other barracks are block swaps of it (desert gets a flat roof with parapet, snowy gets snow on the roof); towers and armouries are built in code in the same vocabulary. Hand builds live in `tools/structures/hand_built/` and are the base of their piece, so regeneration keeps them.
- The barracks keeps the hand build's four beds. Villagers can claim them like any village bed.
- They generate in new villages: on `ServerAboutToStartEvent` we append `legacy_single_pool_element`s to the vanilla `minecraft:village/<style>/houses` pools, with the processor list the vanilla houses of that style use (`mossify_10_percent` for plains and taiga, `empty` otherwise). NeoForge has no data-only way to extend an existing pool, and replacing the vanilla pool files would clash with every other village mod. The private pool lists are reached through an accessor mixin (`StructureTemplatePoolAccessor`).
- Weights are config (`villageBuildings`: barracks 2, guard tower 1, armoury 1, 0 turns one off). A vanilla house pool weighs 68 to 87, so a village gets a barracks only every so often, and sometimes two. Vanilla pools cannot cap a piece at one per village; that would need our own jigsaw logic.
- The barracks holds the scribe's desk (board). Guard spawn points in the templates are data structure blocks with metadata `guardvillagersgarrison:guard_spawn` (6 in the barracks, 2 in the tower, 1 in the armoury). Vanilla does not place them and nothing reads them yet.
- A board placed by worldgen is not registered as a settlement board until something detects the village (see Settlements).

## Base mod facts (source read at commit b7776ef)

- Code is MIT, assets are all rights reserved.
- Following already teleports at 12 blocks or more, but only when the guard has no target and the owner is loaded in the same level.
- Following requires Hero of the Village by default (`followHero`).
- Inventory access needs reputation 15, Hero of the Village, or being the stored owner.
- A single patrol position per guard already exists (`PatrolPos`, `Patrolling`).
- The server does not check permission in `GuardSetPatrolPosPacket`.
- Guards spawn at configured village pieces, 6 per village by default. The base mod spawns them at the origin corner of a matching single pool element (`SinglePoolElementMixin`, config `Structure pieces that spawn guards`, default `minecraft:village/common/iron_golem`), and a flag on the shared element instance lets each listed element spawn guards only once per server run.
