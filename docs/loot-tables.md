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

`tools/structures/GenStructures.java` gives every chest of a building the loot table of its type (`CHEST_LOOT` near
`write()`), unless the chest already has its own `LootTable` or items (from a hand build). Barrels stay empty
decoration. Today: barracks 2 chests, guard tower 1 chest (ground floor), armoury 2 chests. The three starter tables
above are deliberately modest (food, arrows, iron, a small chance of one piece of gear).

To change the loot, edit the JSON and rebuild (or `/reload` in a running dev game after `./gradlew processResources`).
No regeneration of the templates is needed, because the chest only stores the table's id.

To give barrels loot as well, or a different table to one chest, change `assignLoot()` in the generator (for example
match `minecraft:barrel` too, or look at the coordinates) and run `java tools/structures/GenStructures.java`.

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
- In a hand build that you save with a structure block and copy to `tools/structures/hand_built/`, a chest that
  already has a `LootTable` keeps it; the generator only fills in chests without one. A chest that was opened (and so
  filled) is saved with its items, and the generator keeps those items; empty it before saving, then the generator
  sets the loot table again.

## Related: guard equipment tables

Guards roll their gear from loot tables of the base mod's type `guardvillagers:slot` (each entry ends with a
`guardvillagers:slot` modifier that puts the item into a slot):

- `data/guardvillagers/loot_table/entities/guard_armor.json`: ordinary guards. The addon overrides the base mod's file
  with a copy that adds an iron spear (weight 10 next to sword, crossbow, bow and axe at 25 each).
- `data/guardvillagersgarrison/loot_table/entities/building_guard.json`: the 2 guards of each garrison building (iron
  and chainmail armour pieces, sword, crossbow or spear, sometimes a shield, sometimes Protection I, Sharpness I,
  Quick Charge I or Unbreaking I).
