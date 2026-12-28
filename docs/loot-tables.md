# Loot tables for the garrison buildings

Checked against Minecraft 26.4.1 / NeoForge 26.4.1.3-beta.

## How it works

A chest (or barrel, or any other container that can carry a loot table) in a structure template stores the loot table
in its block entity data under the key **`LootTable`** (26.x still uses this name, see `RandomizableContainer.LOOT_TABLE_TAG`;
the optional seed is `LootTableSeed`). When world generation places the template, the chest keeps the tag and is filled
the first time a player opens it (or a hopper pulls from it), like every vanilla village chest.

Loot table files live in the data folder **`loot_table`** (singular since 1.21):

```
src/main/resources/data/guardvillagersgarrison/loot_table/chests/village/barracks.json
src/main/resources/data/guardvillagersgarrison/loot_table/chests/village/guard_tower.json
src/main/resources/data/guardvillagersgarrison/loot_table/chests/village/armoury.json
```

The id of a file is its path without `loot_table/` and `.json`, for example
`guardvillagersgarrison:chests/village/armoury`.

## What is already wired

### Chests and barrels: native loot tables

The importer (`tools/structures/GenStructures.java --import`, see [Changing the loot or a building](#changing-the-loot-or-a-building))
strips every item from the chests and barrels of the saved buildings and gives each one a `LootTable` by rule (type,
floor and style; the coordinates do not matter). "Upper floor" means template `y >= jigsawY + 3`.

| Container | Table (`guardvillagersgarrison:` ...) |
|---|---|
| chest or trapped chest, any building | `chests/village/<style>/<type>` |
| barrel, barracks, upper floor (loft) | `barrels/village/<style>/barracks_loft` |
| barrel, barracks, ground floor | `barrels/village/<style>/barracks` (no template has one today) |
| barrel, guard tower | `barrels/village/<style>/guard_tower` |
| barrel, armoury | `barrels/village/<style>/armoury` |
| chest, plains stable | `chests/village/plains/stable` |
| barrel, plains stable, ground floor | `barrels/village/plains/stable` |
| barrel, plains stable, upper floor | `barrels/village/plains/stable_loft` |
| decorated pot | `pots/village/decorated_pot` |

`<style>` is `plains`, `desert`, `savanna`, `taiga` or `snowy`; `<type>` is `barracks`, `guard_tower` or `armoury`.
A container is filled the vanilla way when a player first opens it.

**Wrappers, bases and addons.** The 35 per-style tables above are thin wrappers written by
`tools/loot/GenLootTables.java` (`java tools/loot/GenLootTables.java [output root]` in the repository root; idempotent: it rewrites the committed files unchanged). Each wrapper
has up to three pools:

1. `loot_table` → the base table of the container kind: `chests/village/{barracks,guard_tower,armoury}.json`
   (hand-written, kept so unopened chests of old worlds keep working) or
   `barrels/village/{barracks_loft,barracks,guard_tower,armoury}.json` (generated; snowy loft barrels use
   `barrels/village/barracks_loft_snowy.json` instead);
2. `loot_table` → `village/tipped_arrows/<style>`, against empty: chests 40%, guard tower and armoury barrels 20%,
   barracks barrels 0% (`ARROW_CHANCE` in the generator);
3. snowy only: `loot_table` → `village/snowy_extras` (ice balls, snowballs, ice), 35% (`SNOWY_EXTRAS_CHANCE`).

To change what a kind of container holds, edit its base table or the addon. To change the arrow or snowy chances, edit
the generator and run it again. In short: barracks chests hold food, arrows, wool and a little gear; guard tower chests
arrows, bread, string and sometimes a bow, crossbow or spyglass; armoury chests iron, coal, leather, arrows and a chance
of a weapon or chainmail piece. Barracks lofts hold the user's list (wheat, bread, string, potatoes, poisonous potatoes,
carrots, leather, wool, a candle; in snowy villages raw and cooked cod and salmon replace the crops); tower barrels arrows, flint, feathers, sticks, string, bread, rarely a lantern or a
spyglass; armoury barrels iron nuggets, coal, flint, sticks, leather, feathers, iron and copper ingots. The loot stays
modest: these are village buildings, not dungeons.

**Plains stable.** Only plains villages have a stable. Its tables are not wrappers (no tipped arrows):

| Table | Contents |
|---|---|
| `barrels/village/plains/stable` | 1 to 2 rolls, no food: iron nuggets, coal, charcoal, raw iron, flint, sticks, iron ingot, iron chain, nothing |
| `barrels/village/plains/stable_loft` | one roll, equal weights: the plains `barracks_loft`, `guard_tower` or `armoury` barrel |
| `chests/village/plains/stable` (hand-written) | 2 to 4 rolls of stable goods; 25% a saddle; 30% horse armour (leather 4, copper 3, gold 2, iron 2), 10% of those with Galloping, Leaping, Fording or War Barding I |
| `pots/village/decorated_pot` (one stack per pot) | enchanted book 3%, splash potion of strength or swiftness 5%, emeralds 5%, clutter 42%, nothing 45% |

The shelves of a stable stay empty (`BuildingDecor.hasShelfLoot`). Armoury barrels and barracks and armoury chests of
all styles also have a chance of a random enchanted book (`BOOK_CHANCE` in the generator).

**Tipped arrows per style** (1 roll, 2 to 6 arrows): vanilla where a vanilla archer of that biome exists, proposals for
the rest. Only arrows with harmful effects: no Healing or other arrows with positive effects (decided 2026-12-25).

| Style | Arrows (weights) | Source |
|---|---|---|
| snowy | Slowness | vanilla: the Stray shoots Slowness (`Stray.getArrow`) |
| desert | Weakness | vanilla: the Parched, the desert skeleton, shoots Weakness (`Parched.getArrow`) |
| taiga | Slowness 6, Poison 2 | proposal |
| savanna | Weakness 6, Harming 2 | proposal |
| plains | Slowness 4, Poison 4 | proposal |

No vanilla mob shoots Freezing arrows in 26.4 (the Frostbite freezes in melee and throws ice balls), so snowy gets no
Freezing arrows.

**No torches** in any table of this mod. The GameTest `container_loot_no_torches` rolls every chest, barrel, addon,
shelf and armour stand table 50 times and fails on a torch.

### Shelves, chiseled bookshelves, armour stands and beds: the decor processor

Shelves and chiseled bookshelves have no loot table support in 26.4, and armour stands and beds are no containers. So
`worldgen/BuildingDecorProcessor` (structure processor `guardvillagersgarrison:building_decor`) decorates them while
world generation places one of the 15 buildings. `SinglePoolElementSettingsMixin` appends it to the place settings of
exactly these 15 templates (`guardvillagersgarrison:village/<style>/<type>`); streets and vanilla pieces never get it.
The pure decisions (template match, seeds, bed colour, slots) are in `worldgen/BuildingDecor`.

| What | Table or rule |
|---|---|
| `<wood>_shelf`, barracks | `shelves/village/barracks` (weapons, arrows, a shield); snowy barracks: `shelves/village/barracks_snowy` (cod, salmon, cooked fish) |
| `<wood>_shelf`, armoury | `shelves/village/armoury` (swords, crossbows, rarely a healing, strength or swiftness potion) |
| `<wood>_shelf`, guard tower | `shelves/village/guard_tower` (arrows, bread, lantern, map, spyglass; mostly empty) |
| chiseled bookshelf | `shelves/village/chiseled_bookshelf`: 6 rolls of empty, book, writable book and level 1 enchanted books (Sharpness, Smite, Unbreaking, Protection, Quick Charge, Piercing, Lunge, Power, Projectile Protection) |
| armour stand | `equipment/village/armour_stand`: one pool per slot (head, chest, legs, feet) of empty 10, leather 8, copper 5, golden 3, chainmail 3, iron 2 |
| coloured bed | the bed palette below |

- Shelves: up to 3 stacks in random distinct slots. Empty rolls leave slots empty, so some shelves stay empty.
- Chiseled bookshelves: only items of `#minecraft:bookshelf_books`, one per slot; every `slot_N_occupied` block state
  is set to exactly the filled slots.
- Armour stands: only stands without their own gear; the result goes into the stand's `equipment` map. Some stay bare.
- Every roll uses the `minecraft:chest` context with `ORIGIN` and is seeded from the world seed and the block's (or the
  stand's) position, so a building looks the same in every chunk call that places a part of it.
- Nothing here may break world generation: on any error the block or entity is left as it was and the log says
  `Garrison building decor failed` or `Garrison armour stand decor failed`.

**Bed palettes.** One roll per building, seeded from the world seed and the piece's origin, so both halves of a bed agree
even when they land in different chunks. 50% keep the template's colours; otherwise every coloured bed of the building
gets one colour from the style's palette that the template does not already use. `minecraft:straw_bed` never changes.

| Style | Palette (read from the vanilla village houses of that style) |
|---|---|
| plains | white, yellow |
| desert | lime, green, cyan |
| savanna | orange, red |
| taiga | purple, blue |
| snowy | blue, white, red |

### Changing the loot or a building

- Loot only: edit the JSON (or the generator, then run it) and rebuild, or `/reload` in a running dev game after
  `./gradlew processResources`. The templates only store the table ids, so no reimport is needed.
- A building: edit it in the test world and reimport, see [Editing a building](test-world.md#editing-a-building).
- In-game check of everything on this page: `/garrisondev lootcheck` with `LootCheckDriver`, see
  [Checking the loot and decor](test-world.md#checking-the-loot-and-decor).

## The JSON format (26.x)

26.x renamed two keys: functions are `"modifier"` (one object or a list) and conditions are `"condition"` (one
object). Worked example, a smaller variant of the armoury table:

```json
{
  "type": "minecraft:chest",
  "pools": [
    {
      "rolls": { "type": "minecraft:uniform", "min": 3, "max": 6 },
      "entries": [
        { "type": "minecraft:item", "name": "minecraft:iron_ingot", "weight": 15,
          "modifier": { "type": "minecraft:set_count", "count": { "type": "minecraft:uniform", "min": 1, "max": 4 } } },
        { "type": "minecraft:item", "name": "minecraft:coal", "weight": 10,
          "modifier": { "type": "minecraft:set_count", "count": { "type": "minecraft:uniform", "min": 2, "max": 6 } } },
        { "type": "minecraft:item", "name": "minecraft:emerald", "weight": 3 }
      ]
    },
    {
      "rolls": 1,
      "entries": [
        { "type": "minecraft:empty", "weight": 4 },
        { "type": "minecraft:item", "name": "minecraft:chainmail_helmet", "weight": 2 },
        { "type": "minecraft:item", "name": "minecraft:iron_sword", "weight": 2,
          "modifier": {
            "type": "minecraft:set_enchantments",
            "enchantments": { "minecraft:sharpness": 1 },
            "condition": { "type": "minecraft:random_chance", "chance": 0.25 }
          } },
        { "type": "minecraft:item", "name": "minecraft:iron_spear", "weight": 1 }
      ]
    }
  ]
}
```

Each pool rolls `rolls` times and picks entries by `weight`; `minecraft:empty` is "nothing". Vanilla's own village
tables (`data/minecraft/loot_table/chests/village/village_weaponsmith.json` in the Minecraft jar) are good templates.
You can also reuse a vanilla table directly: set the chest's tag to `minecraft:chests/village/village_weaponsmith`.

## Setting a table by hand in game

- On a chest in the world: look at it and run
  `/data merge block <x> <y> <z> {LootTable:"guardvillagersgarrison:chests/village/armoury"}`.
  Do not open the chest afterwards before saving the structure, or it gets filled and loses the tag.
- To check a table without a chest: `/loot give @s loot guardvillagersgarrison:chests/village/armoury`, or spawn a
  test chest: `/setblock ~ ~ ~ chest{LootTable:"guardvillagersgarrison:chests/village/armoury"}`.
- Chests and barrels in a saved building need no table set by hand: the importer strips their items (opened or not)
  and sets the table by rule (see above). Shelves and chiseled bookshelves are emptied on import; the decor processor
  fills them at worldgen.

## Related: guard equipment tables

Guards roll their gear from loot tables of the base mod's type `guardvillagers:slot` (each entry ends with a
`guardvillagers:slot` modifier that puts the item into a slot):

- `data/guardvillagers/loot_table/entities/guard_armor.json`: ordinary guards. The addon overrides the base mod's file
  with a copy that adds an iron spear (weight 10 next to sword, crossbow, bow and axe at 25 each).
- `data/guardvillagersgarrison/loot_table/entities/building_guard.json`: the 2 guards of each garrison building (iron
  and chainmail armour pieces, sword, crossbow or spear, sometimes a shield, sometimes Protection I, Sharpness I,
  Quick Charge I or Unbreaking I).
