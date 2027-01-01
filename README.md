<p align="center"><img src="docs/assets/logo.png" width="160" alt="Scribe's Desk"></p>

# Guard Villagers: Garrison

[![Build](https://github.com/linusX1402/guard-villagers-garrison/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/linusX1402/guard-villagers-garrison/actions/workflows/build.yml)
[![Latest release](https://img.shields.io/github/v/release/linusX1402/guard-villagers-garrison)](https://github.com/linusX1402/guard-villagers-garrison/releases)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

A NeoForge add-on for [Guard Villagers](https://modrinth.com/mod/guard-villagers). Guards get a home, a post or a
territory, and players who prove themselves to the villages earn the rank of commander to give them orders.

CurseForge page: coming soon.

**Singleplayer and LAN only for now.** Guard Villagers 6.0.0 crashes dedicated servers at startup, with or without
this add-on. We wait for a fix there. Guard Villagers and this add-on must be installed by everyone who joins, and the host and every player need the same version of this add-on (network protocol 18).

## Features

- Guards get a home, a post, a patrol or a territory.
- Guards carry a pouch of four slots for food, potions, tipped arrows and a spare shield.
- Guards pick sensible targets, send someone after witches and evokers, and drink potions before serious fights.
- Badly hurt guards fall back from a fight, heal and come back.
- Guards with a goat horn blow it before a serious fight and call free guards from far away.
- Guards know how to fight a ravager: block the bite, strike back, stay out of the roar.
- Lost guards of barracks, guard towers and armouries are replaced over time.
- Earn reputation in villages, then the rank of commander.
- Scribe's Desk block: standing, guards, territories, players (whitelist, blacklist, your trusted players), the settlement and an in-game guide.
- Guard ownership: personal guards (yours, with a cap), settlement guards and strays. Recruit strays and village guards for emeralds; strays drift toward villages by themselves.
- Personal Guards screen (key J): all your guards on one screen, even far away ones, with a map and a Recall all button.
- Your own camp: set it up anywhere, in any dimension, and draw its area and posts with the Garrison Orders scroll.
- Every settlement has a name: a generated name that fits its biome, which its owner can rename. With the Waystones mod, a waystone generated with the world (in a village, for example) takes that name.
- Guards get generated names that fit the biome of their village, building guards also an epithet.
- Garrison Orders scroll to draw areas, posts and patrol routes.
- Mounted guards: horse, camel and spear guards, a Mount order, and a plains and a desert village stable.
- Map of each territory and a 3D guard preview in the guard screens.

## Enchantments

Ten new enchantments. They work for every wielder: players, guards and other mobs.

- Brace (spear): extra damage when the target runs at you.
- Impaling Charge (spear): makes the Brace bonus stronger.
- Forceful (crossbow): faster bolts and arrows.
- Heavy Draw (crossbow): slower to load, hits harder with steady damage and no critical hits. Not with Quick Charge.
- Armour Piercing (crossbow): ignores some armour.
- Concussive Guard (shield): a blocked melee hit stuns the attacker for a moment.
- Galloping (horse armour): faster horse. Not with Leaping.
- Leaping (horse armour): higher jumps. Not with Galloping.
- Fording (horse armour): the horse swims faster.
- War Barding (horse armour): less knockback, and less damage while charging.

Find them in the enchanting table, from villagers and in loot. Garrison buildings and their guards carry them more often.
Shields and horse armour can now be enchanted at the table.

## Requirements

- Minecraft 26.4.x, NeoForge 26.4.0.32-beta or newer
- Guard Villagers 6.x

## Installation

1. Install NeoForge for Minecraft 26.4.x.
2. Download Guard Villagers 6.x and this mod's jar, `guardvillagersgarrison-<mc>-<modver>.jar`.
3. Put both jars into the `mods` folder.

Versions look like `26.4.1-0.1.0`: the Minecraft version, a dash, then the mod's own version.

## Becoming a commander

1. Earn reputation (100 by default): trade with villagers, cure zombie villagers, kill hostile mobs in a village, win raids.
   Repeating the same thing earns less for a while. Hurting villagers or guards costs reputation.
   A won raid repeats per village: another raid in the same village pays only half as much (`decayRaidSameVillage` 0.5), each recent raid in a different village costs 25% less (`decayRaidElsewhere` 0.75). One raid fades after 5 in-game days (`recoveryRaidPerDay` 0.2).
   A won raid pays by its Bad Omen level: 40, 55, 70, 85 or 100 for level I to V (`rewardRaidFirst` 40, `rewardRaidPerLevel` 15). Difficulty and kills do not change it.
2. Complete one defence service: win a raid, or kill 25 hostile mobs inside settlements.
3. Confirm the rank at a Scribe's Desk. It is permanent and counts everywhere.

The desk's Standing page shows this as a ladder with a check for each step (reputation, defence service, commander) and says what to do next.
Once everything is checked, a Confirm rank button appears there.

To get a guard of your own, sneak and right-click a villager while holding a sword or crossbow. This needs 200 reputation (`convertMinReputation`) and a free personal guard slot (`personalGuardCap`, 8), creative mode included; otherwise the villager stays a villager and you keep the sword. A guard converted this way is your personal guard, and you can open the guard's inventory right away. Recruiting village guards is covered in Guards, caps and recruiting below.
Without the rank you can still tell your own guards to follow (the same card unfollows), stay or make a place their home. If you manage a settlement (owner or whitelisted, or any commander if nobody owns it) you can also tell its own village guards to stay, go home or guard one of that village's territories, but village guards never follow anyone. Strays take no orders, but anyone can recruit one.
Guards ignore village bells: ringing one never makes a guard follow or stop following (use the Follow card on the guard's screen).
A rung bell also gives guards within 48 blocks Resistance I for 15 seconds, but only during a raid or with a hostile mob within 32 blocks of the bell. The same bell does this at most once a minute (`bellBuffSeconds`, `bellBuffLevel`, `bellBuffRadius`, `bellBuffHostileRadius`, `bellBuffCooldownSeconds`).
Guards without orders stay around the village they belong to. Guards that belong to no village and no player wander like Guard Villagers guards.

## Health, gear, raids and portals

- **Health:** guards have 30 health (15 hearts) instead of 20, plus 5 more on Hard (`guardHealth`, `guardHealthHardBonus`). Guards of old worlds get the new health when they load, with their current health scaled to match. This replaces the base mod's "Guard health" setting.
- **Recovery:** a guard that has not fought for 30 seconds regains 1 health every 2 seconds (`regenDelaySeconds`, `regenIntervalSeconds`). The base mod's slow regeneration keeps running.
- **Gear:** a village guard has a 30% chance for each armour slot, mostly leather, then copper, chainmail and rarely iron. Guards of village buildings stay better armoured. Guards that spawn at an armoury have a 3% chance per slot for a diamond piece. Weapons and shields are unchanged.
- **Clerics in raids:** while a raid is on, a cleric heals a guard every 15 seconds (`clericRaidHealSeconds`) instead of the base limit of 3 per day. Raid heals do not use up that daily limit.
- **Nether portals:** guards walk around portal blocks on their own (patrols, duty, fights, returning), also on a horse, and do not slide into one while backing off or strafing (`avoidPortals`). Following a player still goes through, and being pushed, led or carried works as before. A horse cannot be posted where its body would touch a portal.

## Guard pouch

Every guard has a pouch of four slots that holds any item. It is on the guard's own screen, next to its gear, and follows the same rules: whoever may change the gear may change the pouch. Shift-click puts food, tipped or spectral arrows, totems of undying and the potions guards use straight into it.

- **Food:** a hurt guard that is not fighting eats from the pouch with its main hand, then takes its weapon back. Guards with a shield eat too. Food that harms (spider eye, pufferfish, rotten flesh, raw chicken and the like) and chorus fruit are never eaten or collected, but you can store them. Golden apples come first, but one at a time: the guard eats the next one only when the regeneration has run out or the absorption is used up, and plain food in between.
- **Tipped and spectral arrows:** guards with a bow or crossbow shoot them first, one per shot, then go back to their endless normal arrows. The same goes for such arrows in the off hand.
- **Potions:** a guard drinks healing and regeneration potions only while [retreating](#retreating-from-a-fight). Strength, swiftness and Turtle Master potions are for [serious fights](#fighting), fire resistance is for burning guards.
- **Totem of undying:** saves the guard from a deadly hit, from its hands or its pouch.
- **Spare shield:** a melee guard with an empty off hand puts on a shield from the pouch, also in the middle of a fight.
- **Supplies from villagers:** a guard without food fetches 3 of the best from a farmer or fisherman nearby that has some, once a day: food they sell (free, their trades are not affected) or carry (taken out of their inventory), never raw meat, raw fish or other raw food such as potatoes. Fletchers give ranged guards up to 4 tipped arrows a day (`fletcherArrowsPerDay`): the kind they sell if they sell tipped arrows, otherwise the kind of the village's biome. A villager with nothing suitable is skipped.
- **Picking up:** idle guards collect food and tipped arrows lying within 8 blocks, but never leave their assigned area for it (`storePickup`).
- **Death:** everything in the pouch drops, also when a zombie or lightning turns the guard into something else. Only items with Curse of Vanishing are lost.

Everything else is only stored for now.

The guard screen shows the guard's health as hearts, with golden absorption hearts, and the active effects as icons under the preview. Hover over them for the exact numbers, the level and the time left.

## Fighting

The settings are in the section `combat` of the synced config. Each of these four can be turned off.

- **Targets** (`targetSwitching`): ranged guards switch to an enemy that hits them or is clearly closer. Melee guards mostly stay on their enemy. Vexes come last when pillagers, vindicators or other dangers are around.
- **Witches and evokers** (`casterFocus`): in a group fight one guard, or two in a big group, goes for each witch or evoker. Ranged guards go first, melee guards only if the target is close. An enemy hitting that guard up close still gets the guard's attention.
- **Combat potions** (`combatPotions`): guards drink strength (melee only), swiftness or Turtle Master potions from their pouch while the enemy is still some blocks away. Outside a raid that takes at least 5 enemies, or a single witch, evoker or ravager. In a raid one enemy is enough, and guards drink more readily the higher the wave.
- **Fire resistance** (`fireResistance`): a guard in lava or burning badly drinks it at once, even while retreating.

These work without a switch:

- **Ravagers:** guards with a shield block the bite and strike right after it. A blocked bite can stun the ravager. All guards then step out of reach of the roar that follows and come back after it.
- **Bows and crossbows:** a guard on foot goes slowly while drawing a bow or loading a crossbow.
- **Swimming:** guards swim half as fast again as other mobs.

### Goat horns

One in ten guards that appear naturally or with a village carries a goat horn (`spawnChance` 0.1). You can also put one into a guard's pouch. The settings are in the section `horn` of the synced config. Ponder, sing and seek are found everywhere. The rare kinds depend on the village: dream and call in savanna and desert villages, yearn and admire in taiga and snowy ones, feel in plains ones.

- **When:** before a serious fight, with three or more enemies or one strong enemy such as a ravager, an evoker or a warden, the guard steps back a little if an enemy is close, blows the horn and then charges. Every 30 seconds per settlement (`cooldownTicks` 600).
- **Who comes:** up to 12 guards (`maxHelpers`) within 96 blocks (`range`): free guards of the settlement, guards on a post, on patrol or holding, and strays. Guards that follow someone, already fight or retreat do not come.
- **Effect:** the blower, every called guard and friendly guards within 32 blocks get an effect for 30 seconds (`effectSeconds`; `effects` turns it off). All are level I except Absorption II.

  | Horn | Effect |
  |---|---|
  | Ponder | Resistance |
  | Sing | Regeneration |
  | Seek | Speed |
  | Feel | Absorption II (4 hearts) |
  | Admire | Resistance and Regeneration |
  | Yearn | Speed and Resistance |
  | Call | Strength and Speed |
  | Dream | Strength and Regeneration |

- **Afterwards** everyone goes back to their duty.
- `enabled` turns the feature off.

### Smiths

Armourers repair the armour of guards, weaponsmiths and toolsmiths the items in their hands. A smith helps up to 3 guards a day (`guardsPerDay`) and repairs only items at or below half durability. One visit restores 20% of the full durability (novice), 25% (apprentice), 30% (journeyman), 40% (expert) or 50% (master). The settings are in the section `smith` of the synced config.

## Guards, caps and recruiting

The defaults below are configurable (section `guards` of the synced config); the in-game help (Getting and keeping guards) shows the values of the current world.

- **Kinds:** village guard, settlement guard, personal guard and stray, see Guard kinds and membership.
- **Caps:** a settlement holds from 8 guards (Outpost) to 64 (Castle), by level (`outpostMaxGuards` to `castleMaxGuards`; every member counts, village or owned). A player keeps at most 8 personal guards (`personalGuardCap`; owned, in no settlement). Over a cap (the config was lowered, or an old world) the guards stay, but nothing new joins until there are fewer. The desk's Land page shows the guards against the limit, and the Settlement page has a Garrison card with both numbers.
- **Recruiting a village guard:** 150 reputation (`recruitMinReputation`), a free personal slot and emeralds from your inventory: 8 (`recruitBaseCost`) plus 4 (`recruitCostStep`) for each guard you already own that was recruited from the same settlement. No rank is needed. The Recruit card on the guard (on the desk or in Guard Orders) opens a page with a large preview of the guard and its mount (both riders of a camel, front and back named), the price (red when you cannot pay) and your personal slots before and after. Nothing is paid until you press Recruit there. The guard leaves the village, which gets no replacement, and waits on the spot. Creative players pay nothing.
- **Recruiting a stray:** 6 emeralds (`strayRecruitCost`, flat) and a free personal slot; no reputation and no rank needed. Use the same Recruit card. The stray becomes your personal guard and waits on the spot; released later, the guard becomes a stray again. A guard of a newly generated village that has not joined the village yet cannot be recruited. Creative players pay nothing.
- **Converting a villager:** sneak + right-click it with a sword or crossbow; needs 200 reputation (`convertMinReputation`) and a free personal slot. The guard is your personal guard.
- **Move in and out:** at a settlement's desk its owner moves a personal guard in (the settlement needs room; the guard stays yours) and out again (needs a free personal slot). No rank is needed.
- **Release:** your own guards, without the rank (operators: `/garrison release`). The guard goes back to the settlement the guard was recruited from if that still exists, is in the same world and has room; otherwise the guard becomes a stray. No emeralds are refunded.
- **Who can order which guard:** village guards take orders from the owner and whitelisted players of an owned settlement (from commanders if nobody owns it), only inside their settlement, and never follow. Your own guards take simple orders from you without the rank, all orders with it; players you trust can order your personal guards and change their gear, without the rank. Strays take no orders; they can only be recruited.
- **What a guard card shows:** the guard's settlement, the guard's owner ("you" for yours) and, when it differs, the settlement the guard was recruited from.
- **Names:** every guard gets a generated first name shortly after the guard appears; guards from garrison buildings also get an epithet, such as "Hendrik the Grim". The names fit the biome of the guard's village, or of the place where the guard stands if there is no village: Central European in plains and taiga, Northern in snowy biomes, Arabic in deserts, African in savannas and jungles. Guards that already have a name keep it. A name you give (a name tag, or Rename, which needs the rank) or one from a villager-names mod always wins. If you clear a name, a generated one is given about 2 seconds later.

## Personal Guards screen

Press **J** (rebindable under Controls, "Garrison Orders" category) to open it anywhere in the world; there is also a Help button on it that opens the guide at its own section.

- **Lists:** "Personal guards (n / cap)", in red when over the cap, and a list of the settlements where you have guards (each with its guard count, how many are loaded and the nearest distance). Select a settlement to open its detail page with those guards, which take only Unassign and Move out. The rows come from the saved roster, so far-away and unloaded guards are listed too (greyed, with their last seen position); no chunk is loaded for the guard. Each row shows the name, the distance in blocks (same dimension only), the state (following, holding for you, guarding the camp, on duty, waiting, idle, stuck, not loaded) and the position with the dimension. The screen refreshes every 2 seconds.
- **Map:** the current dimension with your camp, you and your loaded personal guards as dots; hover for name and state, click to select, wheel to zoom, drag to pan, double-click to reset.
- **Controls for the selected guard:** Follow or Unfollow, Stay, Guard camp (area or a post), Move in (at a Scribe's Desk within 8 blocks, the guard loaded, the settlement with room; owner only), Move out (settlement guards, from anywhere but only while the guard is loaded, needs a free personal slot), Rename and Dismiss (no rank needed for your own personal guards). Dismiss asks for confirmation, then releases the guard by the usual rule (back to the village the guard came from if that has room, else a stray). A greyed button says why in its tooltip.
- **Recall all:** every loaded personal guard in your dimension follows you, at any distance. The message says how many follow and how many could not (not loaded, another dimension, refused).

### Camp

A camp is a scaled-down settlement of your own: one per player, in any dimension (Overworld, Nether or End), inside or outside villages, and no rank is needed.

- **Set up camp here** (Personal Guards screen, on the ground) puts the centre at your feet. A second set-up is refused until you break the first. **Break camp** asks for confirmation and deletes it; its guards go home to the old centre (unloaded ones when they load).
- **Area and posts:** one area (it starts as a circle of 12 blocks, or `campMaxRadius` if smaller) and up to `campMaxPosts` posts (2). Every part must stay within `campMaxRadius` (24) blocks of the centre. Drawing a new area replaces the old one.
- **Drawing it:** hold the Garrison Orders, sneak and right-click the air to select your camp (again to deselect). Rectangle and circle replace the area, Post adds a post after a name prompt, Remove removes an aimed post, the rename key (K by default) renames it. Patrol draws a patrol route for the camp. The camp is drawn in blue, the same blue as on the Personal Guards map, with a pillar on its centre and a faint ring for the reach. Selecting a territory at a desk replaces the camp selection. You must be in the camp's dimension to draw it.
- **Guards:** only personal guards can guard the camp (area, a post or a patrol route), by Guard camp on the Personal Guards screen or by selecting the guard with the scroll while you have your camp selected, then right-clicking the camp area or a camp post. Camp guards keep their duty while you are offline, dead or in another dimension. A camp guard in another dimension than the camp waits in place (shown as away) and resumes when brought back. Moving the guard into a settlement or releasing the guard ends the camp duty.

## Scribe's Desk

Craft it from a book and quill, red carpet and a book on top, a bookshelf, crafting table and bookshelf in the middle, and 3 planks along the bottom. Right-click it to open an overview with six cards:
Standing (reputation, rank and the next step), Guards (the list, orders and assignments), Territories (areas, named posts and routes),
Players (settlement whitelist and blacklist, and the trust list of your personal guards), Land (claim, release and upgrade), Settlement (its name, centre and garrison) and Help. The overview's title is "<settlement> – Scribe's Desk". Each page has a back button. The Help page is an in-game guide: how to earn the rank, settlements and desks, the guard kinds and membership, getting and keeping guards (caps, recruiting, moving, release), the Garrison Orders scroll, guard roles and orders, what stuck or blocked guards mean, and trust. Place it in a village to manage that village, or anywhere else, such as a castle,
to found a settlement of its own. Placing a desk does nothing: everything happens on the first right-click. A desk on a settlement's land joins it. A desk in the padding (the ring of one chunk around the land) can only join that settlement, and joining does not change the land. Anywhere else it asks first whether to found a new settlement (founding needs the commander rank and a name you pick). An old desk outside its converted land offers founding or joining like any other desk. Closing the question decides nothing; the desk asks again on the next use. Breaking a desk never deletes its settlement, territories or name, and a desk placed again on the settlement's land reconnects to it.

Every settlement gets a name when it is registered, made from original word parts and not repeated in a world. Its style follows the biome at the centre: Central European in plains and taiga ("Hohenbrück", "Ober-Lindenau"), Northern in snowy biomes ("Stormhaug"), Arabic in deserts ("Bir Nur"), African in savannas and jungles ("Kijiji Baraka"). Settlements that already have a name keep it. With the [Waystones](https://www.curseforge.com/minecraft/mc-mods/waystones) mod installed (checked with Waystones 26.4.0.1), an ordinary waystone generated with the world (in a village, for example) takes the settlement's name when a player first activates it. A waystone a player places has no name until the player types one, and keeps it. Only one waystone per settlement gets the name; if one already has it, any further waystone keeps the name Waystones gives it. A waystone that still has the name this mod gave it, or one Waystones generated, takes the name of the settlement when one of its desks opens or the settlement is renamed. A waystone only follows the settlement it is nearest to. A name a player typed on a waystone is never changed, and the settlement never takes a waystone's name. Commanders can rename the settlement on the Settlement page, and an empty name gives it the generated name back. Generated names and names a commander types are never taken by two settlements. The Settlement page also has a Dissolve button (with a confirmation; who may use it is described under Settlements, Dissolving): the settlement and its territories are deleted and its guards are sorted out (see Settlements, Dissolving); the desks stay but no longer belong to anything, and the next use of such a desk asks again or founds a new settlement.

The overview and the Standing page list your recent activity in that settlement: the last 8 events, such as trading, curing, killing hostile mobs, or hurting a villager, each with its reputation change and age. Repeats of the same kind within five minutes of play merge into one entry ("x3"). Only you see your own list, and operator commands do not appear in it.

Right-click a guard (with the Garrison Orders in hand: sneak + right-click), or pick it on the Guards page, to open the guard screen with the orders as command cards: follow, stay, set home, assign, rename and release. Assign, Rename and Release open their own page with a back arrow. The Rename page also lets you pick He, She or They for the guard. Releasing sends the guard back to the village the guard was recruited from if that village still exists and has room; otherwise the guard becomes a stray, and no emeralds are refunded. A village guard's card also shows a Recruit card with the cost, greyed out with the reason when you cannot recruit the guard yet; the card shows even without the rank. Strays near you are listed on the Guards page too; they take no orders, but show a Recruit card. Only the cards for orders you may give are shown: without the rank you only get the simple cards (follow, stay, set home) for your own guards; a village guard has no Follow card and, having no owner, no Release card. Your own guards also get a Move in or Move out card on the desk (greyed out with the reason when it is not possible). The Settlement page has a Garrison card: members against the level's limit, in red when it is over, your personal guards against theirs (`personalGuardCap`, 8) and a note that upgrades are on the Land page. A guard only joins while the settlement has room.

On the Assign page, choosing the Patrol role lists the territory's routes (name and number of points). Pick one to send the guard on it; routes with fewer than 2 points are greyed out. A patrol guard's header shows the route name, or "first route" when none is set.

The guard screens show a 3D preview of the guard with armour, weapon and shield, gently idling, together with its horse, donkey, mule or camel and rider(s). It is on the Guard Orders screen, and on the Guards page when the window is tall enough. It is only a picture and also works for guards that are not loaded on your client.

The Territories page lists each territory's marked places in three folding groups, Areas, Posts and Routes, each sorted A to Z with its count. Click a row to select it and show Rename (in place) and Remove, which asks "Really remove?" first. Areas have names too ("Area 1", ...); a name is unique within its territory.

The Territories page also shows a map of the selected territory (all territories when none is selected): areas, guard posts, every patrol route with its closing line, the settlement centre and you, with tooltips and a legend. It is read-only; use the Garrison Orders scroll to change a territory. Scroll down to see it; it appears once it fits fully on screen.

Players you trust (the Trusted players button of the guards screen, or the My guards tab of the Players page) may command all your personal guards and change their gear, without the rank. Only you can dismiss them. Trust gives no rights in a settlement; the settlement whitelist does (see Ownership).

## Ownership

A settlement can have an owner. Existing settlements, villages and desk settlements from before this update, start **unowned** and are claimed at the desk. Old trust lists stay: they are now the trust lists of your personal guards.

- **Founding:** a desk used away from every settlement asks you to found one (name or Random name). It needs the commander rank, makes you the owner and counts toward `ownedSettlementLimit` (3). Registered villages get no owner.
- **Claiming:** on the Settlement page any commander can claim an unowned settlement for `claimPrice` emeralds (64; creative players pay nothing) while below the limit. Two players claiming at once: the second is refused and pays nothing.
- **Who manages it:** in an owned settlement the owner and whitelisted players, no rank needed: they command its guards, edit its territories, use the gear of its village guards, move guards in and recruit its village guards. In an unowned one commanders manage it, and only an operator renames it (dissolving: see Settlements, Dissolving).
- **Only the owner:** changing the lists, renaming, dissolving and transferring. The Players page of the desk has the tabs Whitelist, Blacklist and My guards (your trusted players). The lists are visible to the owner and whitelisted players only. The owner adds a player by clicking a name among those online or by typing the name of anyone who has joined this world. A player is on one list at most; the owner is on neither.
- **Settlement banner:** walking into a settlement shows its name at the top of the screen (once a minute per settlement at most). It can be switched off in the display settings of the mod config.
- **Blacklist:** a blacklisted player cannot use the settlement's desk (an open desk closes) and cannot join it. With PvP on (game rule `pvp`), every guard of the settlement, also ones other players moved in, attacks them on sight on the settlement's land (its claimed chunks) and gives up after 10 seconds without seeing them. In the outskirts (the padding ring of one chunk around the land) they only get a red warning on the action bar, every 10 seconds. Fighting them costs no reputation. On Peaceful they deal no damage. They stop when the player leaves the land, dies or switches to creative or spectator. Personal guards ignore the list. Guards never fight back against players who command them (their own player, trusted players, the owner and whitelist), unless that player is blacklisted and inside, or has a very bad reputation: at -50 or less (`hostileReputation`), hitting a settlement's guard makes all its guards nearby attack for 30 seconds after the last hit, the owner and whitelist included. Personal guards never turn on their own player or players they trust.
- **Transfer:** the owner hands the settlement to a whitelisted player who has the rank and is below the limit. It takes effect at once after a confirm click; the old owner becomes whitelisted.
- **Guards another player moved in:** they stay under their own player, who can always take them out (the Take out card on the guard screen, no desk needed), release them and change their gear, also when blacklisted and without the rank. The owner and whitelisted players can do this too only when `managersMayRemoveGuards` is on; the guard then goes back to its own player and needs a free personal slot of theirs.

## Mounted guards

Guards can ride horses and camels and fight with a spear. The defaults below are configurable (section `mounted` of the synced config); the in-game help (Mounted guards) shows the values of the current world.

- **Where they come from:** villages with a horse pen holding a horse get a mounted guard when they are generated (`mountedGuardsInVillages`, `mountedGuardsPerVillage` 2), and your own guards can be ordered to mount. Recruiting a mounted guard costs 6 emeralds more (`recruitMountedSurcharge`). A recruited or released guard keeps the horse.
- **Mount order:** the Mount card on a guard's screen sends the guard to the nearest usable horse within 16 blocks (`mountSearchRadius`): a tamed, saddled, adult horse that is yours, has no owner or belongs to a player who trusts you, and is not ridden, on somebody else's lead or taken by another guard. With the Garrison Orders scroll, select a guard and click such a horse; guard and horse must be within `scrollOrderRange` of you. Clicking a horse a guard rides counts as clicking that guard; the exception is a camel with one guard: with another guard on foot selected, the click sends the selected guard to the free seat. While the order stands, the card reads Cancel mounting. Village guards cannot be told to mount.
- **Only on command:** guards mount and dismount when told to. A guard knocked off the horse (for example by a spear lunge) gets back on without help if the horse is within 6 blocks (`remountRadius`), for 10 seconds (`remountTimeoutTicks`, 200). After that, or if the horse dies, the guard fights on foot until ordered to mount again.
- **Duties:** patrol, area and post. A duty is refused when a horse cannot do it; the horse path may be up to 1.5 times as long as on foot (`mountedDetourFactor`) plus 8 blocks per leg (`mountedDetourSlack`). After a refusal, Show blocking blocks marks what is in the way. Check for riders, on the desk's Territories page, tests a territory in advance.
- **Following:** a mounted follower sets off at 10 blocks, stops at 5, hurries beyond 20 and is teleported with the horse beyond 32 (`mountedFollowStartDistance`, `mountedFollowStopDistance`, `mountedCatchUpDistance`, `mountedFollowTeleportDistance`).
- **Horses** work like vanilla: nothing protects them, and the horse of a dead guard is an ordinary horse. A guard's spear lunge never hurts villagers, golems, guards or you. The iron spear of a village's mounted guard (horse or camel driver) has Knockback in half the cases: Knockback I 30%, Knockback II 20%.

### Camels and pairs

- **Two riders:** a camel carries two guards. The first takes the front seat and drives, the second sits behind. Any guard can take either seat, with any weapon. Select a guard with the scroll and click the camel, or use the Mount card. A camel needs 4 free blocks of height, so a duty that suits a horse can be refused for a camel. Donkeys and mules take guards like horses (one rider, no village spawns).
- **Swap places:** a card on the guard screen swaps the two seats.
- **Orders as a pair:** Follow, Stay, Home and duties given to either rider go to the driver. Dismount acts on the selected rider only, Dismount both on the two of them. A guard sent to the back seat gives up any post, route or area. Release, moving and recruiting always take both guards and need two free places or slots; a pair costs both guards and one mounted surcharge.
- **Succession:** if the driver is knocked off, the back guard holds the camel. A driver that returns in time (`remountTimeoutTicks`) gets the front seat and the duty back. If not, or if the driver dies or is told to dismount, the back guard takes over for good.
- **Player as driver:** you can ride a camel, and one of your guards can sit behind you and shoot. If you get off, the guard moves to the front and follows you. You can also sit on the free back seat of a guard's camel. You cannot board a camel with a guard you may not command. A camel keeps its own right-click even with a guard on it: click it to get on, or nothing happens if two guards already sit on it (sneak to open its inventory, which also needs the right to command every guard on it); click the guard to open the guard's screen. With the Garrison Orders in hand a click on the camel still means its driver.
- **Where pairs come from:** a desert village with a vanilla camel yard gets one camel pair, counted in `mountedGuardsPerVillage` after the horse pens (a pair counts once). The pair of a desert garrison stable counts as one of them, so with the default of 2 a village with a stable gets the stable pair and one more mounted guard. The pair is a driver with a spear and a gunner with a crossbow on a saddled camel.

### Desert stable

Desert villages can have a stable too, with the same weight as the plains one (`villageBuildings.stable`). It holds a camel pair (driver and gunner), a loose camel, two villagers and a cat, and has its own loot. With `mounted.stableGuardMounted` off, it gets two guards on foot instead of the pair and still has the loose camel. Camel speed can be tuned with `camelSpeedFactor` (travel, about a guard on foot) and `camelChargeFactor` (spear fights and catching up, 1.6 times the travel speed).

### Plains stable

Plains villages can have a stable as a fourth garrison building. It counts towards the at most three garrison buildings of a village; its weight is `villageBuildings.stable` (3, about 20% of the garrison streets in plains; 0 removes it). It holds one mounted guard on top of the village's normal mounted guards, one loose untamed horse (tame and saddle it yourself), two villagers and a cat, and has its own loot. With `mounted.stableGuardMounted` off, it gets one guard on foot instead. Stables only appear in newly generated villages; other village styles have none yet.

## Guard kinds and membership

Every guard is one of four kinds. The Guards page shows the kind on each row, and the in-game help (Guard kinds) says the same.

- **Village guard:** belongs to a settlement, has no owner.
- **Settlement guard:** belongs to a settlement and has an owner, who keeps it.
- **Personal guard:** has an owner, belongs to no settlement.
- **Stray:** neither; the stray gets no home. About once a minute (`strayScanTicks`, 1200 ticks) the stray looks for the nearest village with room below its cap within 512 blocks (`strayVillageRange`; 0 turns this off), wanders loosely toward it and joins it as a village guard once on its land. Desk settlements do not attract strays, and nothing happens while the stray is not loaded. A guard of a newly generated village that has not joined the village yet waits for it instead.

Membership is saved on the guard. Where a guard stands does not change it. Guards born in a village (from world generation) belong to that village. A stray joins a village it drifts into (see Stray above). Any other guard becomes a member only when the owner moves the guard in: with the Move in card in the guard's orders on that settlement's Guards page (the guard must be loaded and in the same dimension), while the settlement has room. The guard stays yours, forgets the old orders and settles at the centre. Move out makes the guard your personal guard again (a free personal slot is needed) and the guard waits on the spot. Only members can be assigned to a settlement's territories. Releasing a guard ends the ownership: the guard goes back to the village the guard was recruited from while that village exists and has room, otherwise the guard becomes a stray. When a settlement is dissolved its members leave: owned guards go back to their owner as personal guards while the owner has room, the others become strays (see Settlements, Dissolving).

The Guards page is a compact list (one line per guard with role icon and name; health, duty and place are in the tooltip; a camel pair is one line) with the filters All, No duty and Hurt (below three quarters health), a name search and sections that fold. The guard details have three tabs, Orders, Duty and Guard, with a short description on every card and a Highlight arrow next to the name; the guard's own screen uses the same tabs. The Guards page lists a settlement's members even when they are not loaded: greyed, read-only, with the place they were last seen. Orders need a loaded guard. A guard nobody has seen for 30 in-game days (default, `rosterStaleDays`) is forgotten; loaded guards never are.

**Existing worlds.** Guards saved by an older version are sorted once, the first time they load:

1. A guard that already has an owner keeps it.
2. An owned guard assigned to a territory becomes a member of that territory's settlement; the assignment decides, not where the guard stands.
3. Every other owned guard becomes a personal guard and keeps its role, home and follow.
4. An unowned guard at home in a village becomes a village guard of it.
5. An unowned guard assigned to a territory becomes a village guard of that territory's settlement.
6. Every other unowned guard becomes a stray, including one at home in a desk settlement. Guards Garrison never touched (they have no saved duty) are strays too.

## Replacing lost guards

Guards of barracks, guard towers and armouries that die or are recruited come back. This also works for buildings in existing worlds. Town guards and mounted guards are not replaced.

- **When:** one guard per village every 1 to 2 in-game days (`minDays`, `maxDays` in the section `replenish` of the synced config; 0 turns it off). The wait starts when the village notices the loss. A day here is 20 minutes of play; sleeping does not shorten it.
- **Conditions:** a living villager in the village, no raid, a free spot in the building, no player within 16 blocks of it (`playerClearRadius`) and room below the village's guard cap. Otherwise the village tries again until it works. All its garrison buildings have to be loaded.
- **The new guard** has the gear of its building and a name of its own, and belongs to the village.
- **Older worlds:** a village waits one full interval first.

## Settlements

A settlement is a village or a place founded with a Scribe's Desk. It has a name (see Scribe's Desk), territories and guards. The numbers below are the defaults; the in-game help shows the values of the current world.

- **Land:** a settlement owns whole chunks (height is ignored), not a circle. The chunks must touch along an edge. Areas, posts and patrol points must lie completely inside them, and so must a guard's home or assigned spot. "Set home" works only inside the land of the guard's settlement; "stay" works anywhere. A village claims its land on its own when its chunks load, with or without a desk, guard or player: the chunks its buildings and streets touch, holes filled and gaps bridged. It starts at the lowest level that fits, and a village too big even for a Castle is a Castle over its limit until it releases land. A village the game did not generate (built by players) claims the chunks of its points of interest (beds, workstations, bell) plus one chunk. Until the village's structure is loaded, it holds a provisional claim around its centre.
- **Padding:** the ring of one chunk around the land, diagonals included. Nothing can be placed there and no other settlement can claim it, so two settlements always keep a gap. Blacklisted players are warned there, and the Garrison Orders scroll shows it.
- **Levels:** Outpost, Hamlet, Village, Town and Castle (section `levels` of the synced config). A new settlement is an Outpost. Defaults:

  | Level | Chunks | Guards | Reputation to upgrade | Cost (default data pack file `upgrade_costs/<level>.json`) |
  |---|---|---|---|---|
  | Outpost (`outpostMaxChunks`, `outpostMaxGuards`) | 16 | 8 | comes with founding | none |
  | Hamlet (`hamletMaxChunks`, `hamletMaxGuards`, `hamletReputation`) | 36 | 16 | 150 | 32 emeralds, 64 logs, 64 cobblestone |
  | Village (`villageMaxChunks`, `villageMaxGuards`, `villageReputation`) | 64 | 32 | 200 | 64 emeralds, 128 logs, 32 iron ingots |
  | Town (`townMaxChunks`, `townMaxGuards`, `townReputation`) | 100 | 48 | 250 | 128 emeralds, 64 iron ingots, 32 gold ingots |
  | Castle (`castleMaxChunks`, `castleMaxGuards`, `castleReputation`) | 144 | 64 | 300 | 28 emerald blocks, 14 iron blocks, 7 gold blocks, 16 diamonds |

- **Land page (Scribe's Desk):** a map of the land with the padding and the claims of all other settlements in the dimension. Click or drag chunks next to your land (or next to a chunk you have marked) to mark them to claim (blue) or release (red), then apply all marks at once. Claiming is free up to the level's chunk limit. The server checks the whole batch and applies all of it or none: the limit, one connected piece, a gap to other settlements, and nothing in a released chunk. A batch is at most 64 chunks, each within 32 chunks of the desk. Every manager (the owner and whitelist, or any commander of an unowned settlement) can claim, release and upgrade.
- **Releasing:** refused, with the reason and the name of what blocks it, for a chunk that holds an area, post, patrol point, a guard's assigned spot or a home a player set, the settlement centre, a desk bound to the settlement, or one that would split the land.
- **Upgrading:** one level at a time, by a manager whose global reputation reaches the level's value (`hamletReputation` and so on). The Land page shows the next level, the reputation and the costs; press Upgrade, then click again to confirm. The items come from the player's inventory, all or nothing (creative players pay nothing), and the costs are the data pack files `data/guardvillagersgarrison/upgrade_costs/<level>.json`; a level without a file cannot be bought. Guards over a lowered limit stay, but no new one joins until there are fewer. There is no downgrade. A village whose footprint is not measured yet cannot be upgraded.
- **Maps:** the Land page and the territory map show Minecraft terrain in the background. The client remembers the terrain on the player's own computer as they explore, so seen parts stay on the map when they are no longer loaded. Claimed land has a yellow border, padding a purple outline. A map covers 2048 x 2048 blocks around the settlement centre, more when the land reaches farther.
- **Roaming:** a home guard whose home was not set by a player (it is still the settlement centre) strolls over all claimed chunks; about once per `claimLongTripChance` rounds (8, section `distances`) it takes a long trip to a random loaded chunk of the land. A home set by a player keeps the `homeRadius` circle (16 blocks by default; configs still on the old default 32 are moved to 16 once). Homes are always on the ground: a home set in the air goes to the floor below, and a saved home in mid-air is moved down when its guard loads. **Roam settlement** (Duty tab, also on the Personal Guards screen) removes a player-set home so the guard roams the whole settlement again; setting a home brings the circle back.
- **Old worlds:** on the first load every settlement without land is converted once. Its land is 3x3 chunks around the centre plus the chunks of its areas, posts, patrol points and guard homes, joined by shortest paths around other settlements' land. Only homes within the old reach count (128 blocks for villages, the old desk default of 192 for desk settlements); farther homes keep working as a circle. The level is the lowest that fits the chunks and the current guards. Where two old settlements overlap, the first registered keeps the chunk. Shapes that end up outside keep working but a route with such a point cannot be extended.
- **Using a desk (right-click):** on a settlement's land it joins that settlement. In a village that is not registered yet it registers the village and its land. In the padding it can only join. Elsewhere it asks whether to found a new settlement, which needs the commander rank (see Ownership) and starts as an Outpost with 3x3 chunks around the desk (chunks of other settlements and their padding left out). Placing a desk does nothing, and a closed question founds nothing.
- **Breaking and placing again:** breaking a desk keeps the settlement, its territories and names. A desk placed again on the settlement's land reconnects.
- **Dissolving:** the owner can dissolve a settlement on its Settlement page. Without an owner a village can be dissolved by any commander, unless it has a whitelist: then only the whitelisted players who could claim it (rank and a free settlement slot). A player-founded settlement without an owner must be claimed first. Operators get no extra right on the desk; they use `/garrison settlement list` and `dissolve`. All its territories are deleted and its guards leave the settlement:
  - village guards (no owner) become strays;
  - guards with an owner go back to that owner as personal guards, longest-serving first, while the owner has a free personal slot (`personalGuardCap`), and wait at the old centre;
  - the rest lose their owner and become strays (they wander and may drift into a village);
  - players who are not members keep their home.

  Guards that are not loaded are decided at once and changed when they load; their owner's slots count immediately. The outcome of a dissolve is remembered for `tombstoneDays` (30); an unloaded guard that loads after that becomes personal if its owner has a free slot, else a stray. Owners who are online get a chat line.
- **Automatic detection:** `autoDetectVillages` (default on) registers villages when a guard or your reputation first meets them. When off, only known settlements count, but a desk used in a village still registers it.

## Garrison Orders

Craft the scroll shapeless from 2 paper, 1 string and 1 ink sac. Choose a territory on the desk first. Areas, posts and patrol points must lie inside the settlement's land. Shapes outside it (old worlds) keep working but a route with such a point cannot be extended; the desk marks them in amber. While you hold the scroll, the territory's areas, posts and routes are drawn in the world, with the name of each post and route above it. The scroll also draws the border of the land on the ground (a low yellow wall; a dimmer line marks the padding), and its status line names the settlement, or "Outskirts of" it.

| Input | Effect |
|---|---|
| Right-click a block | Set a corner, centre, post or patrol point, or remove what you aim at |
| Sneak + scroll | Change mode: rectangle, circle, post, patrol, remove (with a guard selected: leave guard mode) |
| Scroll (circle) | Change the radius |
| Left Alt + scroll | Move the top edge, with Sneak the bottom edge (the key can be changed) |
| K | Rename the area, post or route you aim at (the key can be changed) |
| Right-click a guard | Select it: it glows, and its home and roam circle show |
| Right-click a post, route point or area | Send the selected guard there (a post takes one guard) |
| Right-click a horse, donkey, mule or camel | Make the selected guard mount it (it must be saddled, and tamed if it can be tamed) |
| Sneak + right-click a block | Move the selected guard's home (the duty stays) |
| Sneak + scroll, Esc, or a click into the air | Leave guard mode (back to drawing) |
| Sneak + right-click a guard | Open its guard screen (also with an empty hand; a plain right-click opens it too, except with the scroll in hand, which selects the guard) |

- **Posts:** placing one opens a small name box with a default such as "Post 3".
- **Patrol mode:** a territory can have up to 8 routes of up to 32 points each. Click free ground to start a new, named route. Click a point to select it, then each click inserts a point after the selection. Sneak + click a point to finish: the route links back to that point. Points A B C D E F finished at C are walked A B C D E F C B A and then again from A. Finished at A the route is a loop, at the last point it goes there and back. An unfinished route is a loop.
- **Remove mode:** click removes the point you aim at, sneak + click removes the whole route.
- **Sending a guard on a route:** right-click the guard with the scroll to select it, then right-click a point of the route. A patrol guard without a route of its own walks the first route.
- **Ground:** a post or point stands on a standable block: full blocks, stairs, dirt paths, soul sand and similar. Aiming at snow layers, carpets, grass, flowers, ferns or a double plant puts the spot in that block (the lower half of a double plant) instead of above it. It needs room for the guard above it. Bottom slabs, fences and other blocks without a full top, and fluids, are refused as ground.
- **Open routes:** spacing is checked between neighbouring points only. A route that is not joined has no limit from its last point back to its first, and its guard walks that leg in a straight line, which can be long. Joining a route needs the joined point within the spacing limit of the last point.
- **Previews:** posts and points show their air blocks as an outline. Areas outline every standable block inside them, at any height, so tower floors count. Overlapping areas are drawn once, and a hovered area or route is highlighted in Remove mode.

A territory can have several separate areas. Its guards are area guards, post guards or patrols. They chase enemies a
limited distance and then return.

## Helping in a fight

When a guard of a settlement goes for a hostile mob, or a hostile mob hurts a villager there, the nearest free guards of the same settlement come to help. The defaults below are configurable (section `help` of the synced config).

- **Who comes:** home and area guards within 48 blocks (`range`), even past their usual chase limit. Post and patrol guards keep their duty, and guards that follow someone, were told to stay or already fight do not come.
- **How many:** two for a single enemy and one more for each further enemy, up to 6 per fight (`maxHelpers`). Guard Villagers also sends nearby guards on its own, so more can show up.
- **Afterwards** they go back to their home or area. A call ends after 30 seconds (`durationTicks`, 600), or when the enemy dies or gets away.
- Attacks by players do not call for help. `enabled` turns the feature off.

## Retreating from a fight

A guard in a fight that drops below 30% health (`belowPercent`) retreats and goes back to its duty at 70% (`returnPercent`). The settings are in the section `retreat` of the synced config.

- **Where to:** healthy guards of its settlement or leader first, also those in a fight: it stops behind them, away from the enemy. Else a cleric, else the bell of its settlement. All at most 48 blocks away (`maxDistance`). It never runs through enemies. If there is nowhere to go, it backs away. It stays within `leash` (32) blocks of its duty zone (where the retreat began, without a zone): refuges and escape spots inside come first, near the limit it circles back, and once safe it walks back to its zone. It prefers its settlement's land and spots near healthy guards and iron golems. Once safe, it walks on to a cleric or the bell.
- **Following guards** fall back behind the player they follow, or to other guards if they cannot get there, and never run to a village. **Mounted guards** ride away on their horse. The **back guard of a camel** stays on its seat, stops shooting and heals there.
- **Guards on a post** do not retreat.
- **On the way** it does not attack, shoot or answer calls for help. A guard with a shield backs away with the shield up while the enemy is within 6 blocks.
- **Once safe** it drinks a healing or regeneration potion from its pouch, then eats. A guard that is safe but does not heal for a minute goes back to its duty.
- **Cornered,** with an enemy in reach and no way out, it fights that enemy.
- **Giving up:** a guard that does not get to safety within 30 seconds (`giveUpSeconds`) fights again and does not retreat for the same time.
- `enabled` turns the feature off.

## Sending guards

Hold the scroll in your main hand and right-click a guard to select it. The same works from the Select with scroll card on the guard screens.

- **Reach:** placement orders (assign to an area, post or route, move the home) work on any loaded guard, however far. Other scroll orders (Mount, ...) need the guard within 32 blocks of you (`distances.scrollOrderRange`, 4 to 64). Farther guards take all orders at a Scribe's Desk or on their orders screen.
- **Guard mode:** the guard glows. Its home, roam circle and a line to it are drawn; the duty is untouched until you click. An unloaded guard of yours can be selected from its screen, but only to look at its home; it takes no orders until it is loaded.
- **Assign:** right-click a post, a route point or an area. The guard goes there and is deselected. A guard serves all areas of a territory, not one area. If the order is refused, the guard stays selected and the message says why.
- **One guard per post:** a taken post is red and names its guard. Routes and areas take any number. Worlds from older versions keep a double on one post, and nobody new is added until it is free.
- **Move home:** sneak + right-click a block. The duty stays; the home is used when the guard is off duty. The Set home card on the guard screens still takes the guard off duty.
- **Leave:** sneak + scroll, Esc, a click into the air or another hotbar slot. Sneak + right-click a guard opens its orders instead.
- **Unassign:** a card on the guard screens, and on the Territories page. The guard is off duty and goes back to its home. It keeps its owner and settlement. Release is a different thing: it frees the guard from its owner.
- **Numbers:** guards with the same name get a fixed number ("Ulf #2"), per settlement (per owner for personal guards). It shows on screens and in scroll messages, never on the name tag.
- **Highlight:** a card on the guard screens makes the guard glow for `highlightSeconds` (10). Client file `config/guardvillagersgarrison-client.toml`; also under Mods, Guard Villagers: Garrison, Display settings.
- **Follow icon:** a gold arrow above the head of a guard that follows you (only you see it, up to 32 blocks) and next to its row in the lists. `followMarker` in the client file turns both off.
- **Territories page:** posts, routes and the area guards show how many guards they have. Expand one to see them, to Unassign one or to press Assign guard. This needs no scroll, only the right to edit the territory.

## Guard states

- **Stuck:** a guard that fails 5 times in a row to reach its post, area, route or home stays where it gave up, still defends, and tries again every 2 minutes. It is marked "Stuck" on the Guards page, in its orders and on the territory map.
- **Blocked:** a post or route point with no floor or headroom is marked with a red cross on the map until it is repaired or moved.
- **Leader gone:** a following guard whose leader logs out or leaves the dimension holds for 5 minutes, then goes back to its duty.
- **Pulled away:** a guard led away on a lead, or dismounted from a boat or cart (riding its own horse does not count as being a passenger), farther than 160 blocks from its duty stays where it stands; closer it walks back.
- **Empty territories:** a territory with no area, post or route has nothing to guard; guards cannot be assigned to it. Route points may be at most 64 blocks apart (horizontal distance).

These numbers are the defaults (`stuckAfterFailures`, `stuckRetryTicks`, `followHoldTimeoutTicks`, `maxReturnDistance`, `maxPatrolSpacing`); the in-game help shows the values of the current world.

## Commands

All need operator permission (cheats in singleplayer).

- `/garrison territory list [<position>]`: territories of the nearest settlement, shown with its name and centre. Click a command in the list to put it in the chat box.
- `/garrison territory delete <territory> [<position>]`: delete any territory, whoever owns it. This cannot be undone.
  You, or the position, must be inside the settlement. When names look alike, use the ID shown in the list.
  Behind `/execute in <dimension> run`, names are not suggested, because the game only tells us where you stand.
- `/garrison settlement list`: every settlement with name, kind, dimension, centre and number of territories. Click a command in the list to put it in the chat box.
- `/garrison settlement dissolve [<position>]`: shows what dissolving that settlement does and a command ending in `confirm`; only that command dissolves it (territories deleted, guards leave the settlement by the rule under Settlements, Dissolving; names and desk bindings gone, standings and trust kept). This cannot be undone.
- `/garrison settlement owner set <player> [<position>]` / `owner clear [<position>]`: set or remove a settlement's owner (the new owner leaves both lists; clearing empties both).
- `/garrison reputation get|set|add <player> ...`, `/garrison commander grant <player>`
- `/garrison release <guards>`: free guards from their owner, by the same rule as the Release card: a guard goes back to the village the guard was recruited from if that village still exists and has room, otherwise the guard becomes a stray. No emeralds are refunded

## Configuration

`config/guardvillagersgarrison-synced.toml`: reputation, rewards and how fast they shrink, service, chase distances, settlement levels (chunks, guards and reputation per level), whether villages are detected automatically (`autoDetectVillages`), personal guard cap, recruiting and stray values, the camp, guard duty timings, mounted guards and the village buildings. The server sends these values to every player who joins, and the help shows them.

**Per-world copy.** Gameplay values live per world, in `<world>/syncedconfig/guardvillagersgarrison-synced.toml` (singleplayer: `saves/<world>/syncedconfig/`; a server: `<level-name>/syncedconfig/`). A world copies the global file the first time it starts with this version, so the global file is the template for new worlds. **After that the world keeps its own copy: editing the global file later does not reach it.** To change one world, edit its own file (with the game stopped) or use the config screen while in that singleplayer world. To apply a changed global file to an existing world, delete the world's copy; it is copied again at the next start. New options of later versions are added to existing copies with their defaults.

In singleplayer you can also change them in game: Mods, Guard Villagers: Garrison, Config (it saves into the world you are in; on the main menu it only shows defaults and saves nothing). On a remote server, or with LAN open, these values cannot be edited in the screen: edit the file. The last entry of the gameplay settings page, "Guard Villagers (base mod)", opens the base mod's own settings (a separate file, per game instance, not per world; on a server the server's file counts).

Values added since the first version, with their defaults:

| Key | Section | Default | Meaning |
|---|---|---|---|
| `outpostMaxChunks` / `outpostMaxGuards` | `levels` | 16 / 8 | Land and guards of an Outpost |
| `hamletMaxChunks` / `hamletMaxGuards` / `hamletReputation` | `levels` | 36 / 16 / 150 | Hamlet, and the reputation to upgrade to it |
| `villageMaxChunks` / `villageMaxGuards` / `villageReputation` | `levels` | 64 / 32 / 200 | Village |
| `townMaxChunks` / `townMaxGuards` / `townReputation` | `levels` | 100 / 48 / 250 | Town |
| `castleMaxChunks` / `castleMaxGuards` / `castleReputation` | `levels` | 144 / 64 / 300 | Castle |
| `claimLongTripChance` | `distances` | 8 | Stroll rounds per long trip of a home guard over the settlement's land |
| `personalGuardCap` | `guards` | 8 | Personal guards per player |
| `recruitMinReputation` / `recruitBaseCost` / `recruitCostStep` | `guards` | 150 / 8 / 4 | Recruiting a village guard |
| `convertMinReputation` | `guards` | 200 | Converting a villager |
| `strayRecruitCost` | `guards` | 6 | Emeralds for a stray |
| `strayScanTicks` | `guards` | 1200 | How often a stray looks for a village |
| `strayVillageRange` | `guards` | 512 | Blocks a stray looks; 0 turns drifting off |
| `rosterStaleDays` | `data` | 30 | Days before an unseen guard is forgotten |
| `campMaxRadius` | `camp` | 24 | Camp reach in blocks (4 to 64) |
| `campMaxPosts` | `camp` | 2 | Posts per camp (0 to 8) |
| `scrollOrderRange` | `distances` | 32 | How far (in blocks, 4 to 64) a guard may be for scroll orders other than placement orders |
| `ownedSettlementLimit` | `settlements` | 3 | Settlements one player can own: founded, claimed or received (0 to 1000; operators setting an owner ignore it) |
| `claimPrice` | `settlements` | 64 | Emeralds to claim an unowned settlement (0 to 2304; creative players pay nothing) |
| `managersMayRemoveGuards` | `settlements` | false | Whether the owner and whitelisted players may take out or release guards other players moved in |
| `rewardRaidFirst` / `rewardRaidPerLevel` | `reputation` | 40 / 15 | Reputation for a won raid of Bad Omen level I, and for each further level |
| `guardHealth` / `guardHealthHardBonus` | `guards` | 30 / 5 | Maximum guard health, and the extra on Hard |
| `regenDelaySeconds` / `regenIntervalSeconds` | `guards` | 30 / 2 | Seconds without fighting before regeneration, and seconds per regenerated health point (0 = off) |
| `clericRaidHealSeconds` | `support` | 15 | Seconds between a cleric's heals during a raid (0 to 600) |
| `bellBuffSeconds` / `bellBuffLevel` / `bellBuffRadius` | `support` | 15 / 1 / 48 | The bell's Resistance: duration, level, reach |
| `bellBuffHostileRadius` / `bellBuffCooldownSeconds` | `support` | 32 / 60 | Hostile mob distance outside raids, cooldown per bell |
| `avoidPortals` | `duty` | true | Guards walk around nether portal blocks |
| `fletcherArrowsPerDay` | `guards` | 4 | Tipped arrows a ranged guard gets from a fletcher per day (0 to 16, 0 = off) |
| `storePickup` | `guards` | true | Idle guards pick up food and tipped arrows for their pouch |

`rewardRaid` was replaced by `rewardRaidFirst` and `rewardRaidPerLevel`. If you had changed `rewardRaid`, set the new keys again. `decayRaid` is now `decayRaidSameVillage` (default 0.5) and `recoveryRaid` is now `recoveryRaidPerDay` (default 0.2); set them again if you had changed the old ones.

`config/guardvillagersgarrison-client.toml` (this client only): `highlightSeconds` (10, 1 to 60) and `followMarker` (true).

Values from the old `config/guardvillagersgarrison-local.toml` are moved over once, on the first start of this version. The old file is then renamed to `guardvillagersgarrison-local.toml.migrated`.

`config/guardvillagersgarrison-enchantments.toml`: values of the enchantments (Brace, Impaling Charge, Concussive Guard, War Barding and more).

## Known limits

- Orders only reach loaded guards. The desk's Guards page also lists the settlement's members that are not loaded, greyed and read-only, with where they were last seen. Each row says whether the guard is a village guard, owned by a player, a personal guard of yours or a stray.
- A village without a bell can be noticed up to 5 minutes late, because the search is cached (`noVillageCacheTicks`).
- The maps show terrain from chunks your client has loaded or has seen before (it is remembered on your computer). Chunks you have never been near stay blank paper. The land and territory maps cover 2048 x 2048 blocks around the settlement centre, more when the land reaches farther.
- Guards never teleport home. One led away or dismounted more than 160 blocks from its assignment waits there until you fetch it or give it new orders.
- Trust covers all your personal guards; it cannot be limited to some. It gives no rights in a settlement.
- Waystones are accessed through reflection (no dependency) and were checked with Waystones 26.4.0.1 and Balm 26.4.0.3; if the mod's API differs in another version, waystones keep their own names.
- A camp's reach is capped (`campMaxRadius`). Lowering the value keeps existing camps; the next edit is checked against the new value.
- Guards can climb down ladders as well as up, so towers with a ladder are reachable.
- When a territory is deleted, its loaded guards go to the centre of the settlement. Unloaded ones go there too when they load: the deletion is remembered for 30 days (`tombstoneDays`); after that they fall back to the centre of the settlement they belong to, else the centre of the settlement of their territory, else the settlement where they stand.

## Building

Needs JDK 25.

```
./gradlew build              # jar in build/libs, runs unit tests
./gradlew runGameTests       # all game tests, split over 3 servers at once (sources in src/gametest, not in the jar)
./gradlew runGameTestServer  # the same tests one after another, or a few of them, see below
./gradlew runClient
./gradlew runClientBackground  # never takes focus or the mouse, no sound, no pausing, no fullscreen
```

To run only some game tests, set `GARRISON_ONLY` to a regex that matches their whole name, for example `GARRISON_ONLY='stable_.*' ./gradlew runGameTestServer`. `GARRISON_SHARD=2/4` runs the second of four parts. Full runs on one machine wait for each other, also across checkouts.

`runClientBackground` is for automated checks while you work. It has its own worlds and options in `runs/clientBackground`.

To screenshot the UI at two window sizes, put a line such as `m1 myworld` into `runs/clientBackground/uishots.txt` and start `runClientBackground`. The driver (`UiShotDriver`) runs once, writes the pictures and quits.

Guard Villagers is fetched from Modrinth Maven and is never bundled.

## CI

`.github/workflows/build.yml` runs on every pull request to `dev` or `main`, on a GitHub-hosted `ubuntu-latest` runner with JDK 25.
It runs `./gradlew build` (compile and unit tests) and, at the same time, the GameTests in four parts (`GARRISON_SHARD`). The required check `build` passes only if all of them did.
The same code is tested only once: if a run already passed with exactly the same files, a later pull request (normally `dev` to `main`) skips the tests and links to that run. Starting the workflow by hand always tests.
The mod jar is attached to the run as the `guardvillagersgarrison-jar` artifact (Actions run page, "Artifacts"). On failure the run logs are uploaded as `gametest-logs-<part>` or `unit-test-logs`.
`.github/workflows/pr-title.yml` checks that the pull request title is a Conventional Commit.

## Releases and branches

- Feature branches start from `dev` and are squash-merged into `dev`. The PR title is a Conventional Commit, such as `feat: add patrol pairs`.
- `dev` is merged into `main` with a merge commit. `main` is the released code and the default branch.
- [Release Please](https://github.com/googleapis/release-please) opens a release PR on `main`. Merging it creates the tag `vX.Y.Z` and a GitHub Release titled `<mc>-<modver>`, for example `26.4.1-0.1.0`, with the jar attached.
- The release workflow uploads the jar to CurseForge and opens a PR that merges `main` back into `dev`.

Details for maintainers: [docs/RELEASING.md](docs/RELEASING.md).

## Reporting bugs and requesting features

- Bugs and feature requests: [open an issue](https://github.com/linusX1402/guard-villagers-garrison/issues/new/choose) and fill in the form.
- Questions and ideas: [Discussions](https://github.com/linusX1402/guard-villagers-garrison/discussions).
- How to report well and how to contribute: [CONTRIBUTING.md](CONTRIBUTING.md).

## License

MIT, see `LICENSE`.
