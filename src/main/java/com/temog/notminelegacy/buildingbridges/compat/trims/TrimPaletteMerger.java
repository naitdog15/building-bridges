package com.temog.notminelegacy.buildingbridges.compat.trims;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.mixin.client.TrimPalettedPermutationsAccessor;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * The cross-mod armor-trim palette merge, moved from Remnant Stars' {@code TrimPaletteMixin}.
 * CLIENT ONLY: reached solely from {@code mixin.client.TrimPaletteMergeMixin}.
 *
 * <p>Merge semantics are identical to Remnant Stars':
 * <ol>
 *   <li>Union every permutation of every {@code paletted_permutations} source in this atlas whose
 *       palette key is {@code trims/color_palettes/trim_palette} (first seen wins per name).</li>
 *   <li>Scan every namespace for {@code textures/trims/color_palettes/*.png}; each file not named
 *       {@code trim_palette} and not ending {@code _darker} becomes material {@code <file name>}
 *       -> {@code <namespace>:trims/color_palettes/<file name>} unless the name is already known.</li>
 *   <li>Write the merged set into every such source of the atlas (only names it is missing).</li>
 * </ol>
 * Idempotent: a second pass (Remnant Stars' copy, or a reload) finds nothing to add.
 *
 * <p>Note (REPORT F1): discovered palettes are named by FILE name, not trim_material asset_name;
 * a material whose asset_name differs from its palette file name must declare its own permutation
 * (the Dunes does this for electrum in its own blocks/armor_trims atlas files; BB's former
 * {@code trims_dunes_client} pack was removed on 2026-11-12).
 */
public final class TrimPaletteMerger {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** The palette key used by all vanilla and modded trim paletted_permutations sources. */
    private static final ResourceLocation TRIM_PALETTE_KEY = new ResourceLocation("trims/color_palettes/trim_palette");

    /** Palette PNG folder (no trailing slash: listResources rejects it). */
    private static final String PALETTE_PREFIX = "textures/trims/color_palettes";

    private TrimPaletteMerger() {}

    public static void merge(ResourceManager manager, ResourceLocation atlas, List<SpriteSource> sources) {
        try {
            if (!TrimBridgeConfig.isEnabled(TrimBridgeConfig.PALETTE_MERGE)) {
                return;
            }
            doMerge(manager, atlas, sources);
        } catch (RuntimeException e) {
            // Never break atlas loading over the bridge; the atlas just keeps its declared sprites.
            LOGGER.error("[BuildingBridges] Trim palette merge failed for atlas {}", atlas, e);
        }
    }

    private static void doMerge(ResourceManager manager, ResourceLocation atlas, List<SpriteSource> sources) {
        // 1. Union of every material across every trim source of this atlas.
        Map<String, ResourceLocation> allMaterials = new HashMap<>();
        int trimSources = 0;
        for (SpriteSource source : sources) {
            if (source instanceof TrimPalettedPermutationsAccessor pp
                    && TRIM_PALETTE_KEY.equals(pp.buildingbridges$getPaletteKey())) {
                trimSources++;
                for (Map.Entry<String, ResourceLocation> e : pp.buildingbridges$getPermutations().entrySet()) {
                    allMaterials.putIfAbsent(e.getKey(), e.getValue());
                }
            }
        }
        if (trimSources == 0) {
            return; // not a trim atlas
        }

        // 2. Discover palette PNGs no source declared, in every namespace.
        int discoveredNew = 0;
        for (String namespace : manager.getNamespaces()) {
            Map<ResourceLocation, Resource> found = manager.listResources(PALETTE_PREFIX,
                    rl -> rl.getNamespace().equals(namespace) && rl.getPath().endsWith(".png"));
            for (ResourceLocation texturePath : found.keySet()) {
                String path = texturePath.getPath();
                String name = path.substring(PALETTE_PREFIX.length() + 1, path.length() - ".png".length());
                if (name.equals("trim_palette") || name.endsWith("_darker")) {
                    continue;
                }
                if (!allMaterials.containsKey(name)) {
                    allMaterials.put(name, new ResourceLocation(texturePath.getNamespace(), "trims/color_palettes/" + name));
                    discoveredNew++;
                }
            }
        }

        // 3. Cross-pollinate: every trim source gets every material it is missing.
        int updatedSources = 0;
        TreeSet<String> injected = new TreeSet<>();
        for (SpriteSource source : sources) {
            if (source instanceof TrimPalettedPermutationsAccessor pp
                    && TRIM_PALETTE_KEY.equals(pp.buildingbridges$getPaletteKey())) {
                Map<String, ResourceLocation> map = new HashMap<>(pp.buildingbridges$getPermutations());
                boolean modified = false;
                for (Map.Entry<String, ResourceLocation> e : allMaterials.entrySet()) {
                    if (!map.containsKey(e.getKey())) {
                        map.put(e.getKey(), e.getValue());
                        injected.add(e.getKey());
                        modified = true;
                    }
                }
                if (modified) {
                    pp.buildingbridges$setPermutations(map);
                    updatedSources++;
                }
            }
        }

        // 4. Audit line, logged every time (not only when this pass changed something), so it still
        //    reports the full merged set while Remnant Stars' copy runs first and leaves nothing to add.
        if (TrimBridgeConfig.isEnabled(TrimBridgeConfig.AUDIT_LOG)) {
            LOGGER.info("[BuildingBridges] Trim palette audit {}: {} material(s) across {} trim source(s); "
                            + "{} source(s) updated, {} newly discovered, injected [{}]; merged [{}]",
                    atlas, allMaterials.size(), trimSources, updatedSources, discoveredNew,
                    String.join(", ", injected), String.join(", ", new TreeSet<>(allMaterials.keySet())));
        }
    }
}
