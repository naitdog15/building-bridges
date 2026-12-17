# Licensing and third-party notices

Building Bridges: All Rights Reserved (see `mod_license` in `gradle.properties`).

## Bundled in the BB jar

| Component | Licence | How |
|---|---|---|
| MixinExtras 0.4.1 (LlamaLad7) | MIT | embedded with Forge jarJar (`META-INF/jarjar/`). Forge uses the newest copy offered by any mod. |

## Not bundled

BB does not contain, copy or redistribute any code, texture, model, sound or data file from these mods. It refers to their registry ids and file paths only, and runs only when they are installed.

| Mod | Licence | Note |
|---|---|---|
| The Endergetic Expansion, Blueprint | Abnormals License 1.0 | Forbids publishing or distributing copies; modpacks may include an unmodified public copy. BB therefore ships no Endergetic files. Its four missing sound events are remapped to sounds Endergetic already ships; the four missing `.ogg` files do not exist in the upstream source either. |
| Enlightend, Enlightend Bug Fixes | All Rights Reserved | ids and paths only |
| Unusual End | listed as All Rights Reserved in its jar, GPL-3.0-or-later on Modrinth | treated as All Rights Reserved |
| Enlightened Somewhere | GPL | nothing copied |
| True Ending | custom licence, no text in the jar | nothing copied; its function and tag names are referenced for interop |

## Enlightend ore experience (BB's own code, no overlap with Enlightend's files)

- Java only: `events/EnlightendOreExperience.java` and `config/EnlightendOreDropsConfig.java`. They read Enlightend's block ids and the experience ranges of vanilla Coal Ore and Nether Gold Ore at runtime. No data files.

## Files BB ships that sit at another mod's path

These are BB's own minimal files and replace the other mod's same-named file only when BB loads after it (`ordering="AFTER"` in `mods.toml`):

- `assets/endergetic/sounds.json` (four events, `replace: true`)
- `assets/enlightened_end/models/item/cerulean_vine_tip.json`, `cerulean_bush_top.json`
- `assets/enlightendbugfix/models/item/gametest_modular_tool.json` (a stand-in model for Bug Fixes' test item; adds a file, replaces nothing)
- `data/unusualend/tags/worldgen/structure/void_tracker_located.json`
- `data/minecraft/tags/worldgen/structure/void_tracker_located.json`
- `data/blueprint/tags/trim_material/generates_overrides.json`
- `data/true_ending/tags/blocks/{permeable,stops_laser}.json` and `entity_types/misc.json` (additive; `replace: false`)
- `data/endergetic/tags/worldgen/biome/has_structure/eetle_nest.json` (additive; End Highlands and Midlands)
- `assets/minecraft/models/{chorus_cane,blooming_chorus_cane,chorus_cane_flower,warped_lantern,side_healing_lantern,spirit_mask,small_warped_squash,plush,pedestral_filled,pedestral,citrine_candle}.json` and `assets/unusualend/models/block/cracked_small_eggs.json` (empty stand-ins)
