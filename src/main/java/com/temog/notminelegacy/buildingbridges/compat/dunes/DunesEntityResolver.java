package com.temog.notminelegacy.buildingbridges.compat.dunes;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;

/**
 * Entity token resolution for dunes_spawner_remap. Registries are frozen before worldgen, so
 * results are cached. Fail-open: an empty result means the caller keeps the original id.
 */
public final class DunesEntityResolver {
    private static final Logger LOGGER = LoggerFactory.getLogger(DunesEntityResolver.class);
    private static final ResourceLocation SULFUR_CUBE = new ResourceLocation("minecraft", "sulfur_cube");

    private static volatile Optional<ResourceLocation> parched;
    private static volatile Optional<ResourceLocation> sulfurCube;

    private DunesEntityResolver() {}

    /** First parched.candidates entry whose mod is loaded and whose entity type exists. */
    public static Optional<ResourceLocation> parched() {
        Optional<ResourceLocation> r = parched;
        if (r != null) return r;
        r = Optional.empty();
        try {
            for (String c : DunesRemapConfig.parchedCandidates()) {
                ResourceLocation id = ResourceLocation.tryParse(c);
                if (id == null) continue;
                String ns = id.getNamespace();
                boolean loaded = ns.equals("minecraft") ? ModList.get().isLoaded("vanillabackport")
                        : ModList.get().isLoaded(ns);
                if (loaded && ForgeRegistries.ENTITY_TYPES.containsKey(id)) {
                    r = Optional.of(id);
                    LOGGER.info("[BuildingBridges] dunes_spawner_remap: $parched resolves to {}", id);
                    break;
                }
            }
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] $parched resolution failed, keeping originals", e);
        }
        parched = r;
        return r;
    }

    /** minecraft:sulfur_cube when Vanilla Backport is loaded and the type exists. */
    public static Optional<ResourceLocation> sulfurCube() {
        Optional<ResourceLocation> r = sulfurCube;
        if (r != null) return r;
        r = Optional.empty();
        try {
            if (ModList.get().isLoaded("vanillabackport") && ForgeRegistries.ENTITY_TYPES.containsKey(SULFUR_CUBE)) {
                r = Optional.of(SULFUR_CUBE);
            }
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] $sulfur_cube resolution failed, keeping originals", e);
        }
        sulfurCube = r;
        return r;
    }

    /** A plain id, if it parses and exists in the entity registry. */
    public static Optional<ResourceLocation> plain(String raw) {
        try {
            ResourceLocation id = ResourceLocation.tryParse(raw);
            if (id != null && ForgeRegistries.ENTITY_TYPES.containsKey(id)) return Optional.of(id);
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] entity lookup failed for '{}'", raw, e);
        }
        return Optional.empty();
    }
}
