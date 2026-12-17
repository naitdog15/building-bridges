# Building Bridges

Compatibility layer for the Temog modpack. Each bridge is a separate module that loads only when the mods it joins are present, and can be switched off in `config/buildingbridges/`.

## End module

Makes The Endergetic Expansion, Enlightend (+ Bug Fixes), Enlightened Somewhere, Unusual End, Blueprint and True Ending behave as one End.

- Main island: Endergetic's look by default, or the vanilla arena (`arena = VANILLA`).
- Boss fight: True Ending's by default, or the ordinary dragon (`fight = STANDARD`).
- Config file: `config/buildingbridges/endergetic-&-true-ending-dragon-fight.toml`.
- Keeps the End biome layout the same on every launch (Blueprint slice order), and keeps the central island free of the other mods' features.

### Fixes for other mods' defects

BB ships its own small files for these; none of them contain another mod's code or assets (details in `LICENSING.md`):

| What | How |
|---|---|
| Unusual End: three tags that fail to load every boot | BB tag files with valid contents (`unusualend:void_tracker_located` now lists `unusualend:gloopy_nest`) |
| Unusual End: 12 models whose parent was never exported (11 in `minecraft:`, one in `unusualend:`) | empty stand-in parent models |
| Enlightend: two item models pointing at textures that do not exist; Bug Fixes: a test item with no model | BB item models that use the block textures / a vanilla stick |
| Endergetic: eetle nests never generate | BB adds End Highlands and Midlands to `#endergetic:has_structure/eetle_nest` (its own source lists Highlands there, commented out). Nests need thick ground, so they stay rare: 1,400 to 7,000 blocks from the centre on the seeds tested |
| Endergetic: four sound events point at files that do not exist | BB `sounds.json` maps them to sounds Endergetic does ship |

Not fixable without copying or editing the other mods' files, so left as they are: structure pieces that write past the chunk edge (Unusual End rocks, Enlightend ooze arches), the Unusual End house painting with absolute coordinates, and Enlightend tree templates with block entities below the world floor. They only log warnings or lose a few blocks.

### Enlightend ore experience

Config: `config/buildingbridges/enlightend-ore-drops.toml`.

Enlightend's ores give no experience when mined; BB adds it, sampled from a vanilla ore so it always matches:

- **Malachite Ore** gives what Coal Ore gives (0 to 2). It already drops its gem (Fortune applies); the ore block only drops with Silk Touch. A Silk Touch ore block can be smelted or blasted into the gem. The gem itself cannot be smelted; it is only used in crafting.
- **Adamantite Node** still drops 3-5 nuggets, and now gives what Nether Gold Ore gives (0 to 1).

Switch both off with `oreExperience`.

### Installing

- Keep True Ending's file name exactly as downloaded (`tru.e-ending-v1.1.0c.jar`). Forge refuses to start if a jar's name begins with the word `true`.
- Needs Forge 1.20.1 (47.x). BB carries its own copy of MixinExtras, so it starts even when no other mod supplies one.
