package com.temog.notminelegacy.buildingbridges.compat.particleeffects;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Presence-detection bridge for the Modrinth "Particle Effects" mod (Forge modId
 * {@code particle_effects}). That mod is client-side-only and reskins vanilla particle
 * textures via its own resource pack layering — it exposes no Java API of its own, so
 * there is nothing to hook into. This class exists purely so other modules can ask
 * "is it safe to assume an enhanced particle texture is available for effect X yet",
 * without any of them taking a hard compile-time dependency on {@code particle_effects}
 * or on each other.
 *
 * Mirrors {@link com.temog.notminelegacy.buildingbridges.compat.chestvariants.ChestVariantBridge}:
 * per-consumer "chains" of owning module ids are registered up front, each link checked
 * with {@link ModList#isLoaded}, and a clear enabled/skipped summary is logged at
 * {@code FMLCommonSetupEvent} time. Nothing here references optional-mod classes —
 * detection is purely modId-string based, so a missing mod can never crash any dist.
 *
 * Intentionally minimal: this class is registry + query only. No texture-swapping or
 * rendering logic lives here — consumers (e.g.
 * {@link com.temog.notminelegacy.remnantstars.core.client.particle.BlightBurstParticle.Provider})
 * gate their own enhanced-texture selection behind {@link #isEnhancementActive(String)}.
 */
public final class ParticleEffectsBridge {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Verified from the mod's own gradle.properties on GitHub. */
    public static final String PARTICLE_EFFECTS_MODID = "particle_effects";

    /** Core module every chain implicitly runs through, per this pack's own layering. */
    private static final String CORE_MODID = "notminelegacy";
    private static final String BRIDGE_MODID = "buildingbridges";

    /** effectKey -> ordered list of owning module ids that must all be loaded. */
    private static final Map<String, List<String>> TRACKED_EFFECTS = new LinkedHashMap<>();
    private static final List<String> ENABLED_CHAINS = new ArrayList<>();
    private static final List<String> SKIPPED_CHAINS = new ArrayList<>();
    private static boolean initialized;

    private ParticleEffectsBridge() {}

    static {
        chain("masquerade_swirl", CORE_MODID, BRIDGE_MODID, "mixedblessings");
        chain("vertigo_swirl", CORE_MODID, BRIDGE_MODID, "mixedblessings");
        chain("blight_burst", CORE_MODID, BRIDGE_MODID, "remnantstars");
        // Ambient Blight swirl. Unlike the three above, the particle type AND the particle class
        // are both owned by BuildingBridges itself (see BuildingBridgesParticles /
        // client.particle.BlightSwirlParticle) — remnantstars only supplies the effect that
        // triggers it — but the chain still lists remnantstars because a Blight swirl is
        // meaningless without the Blight effect existing.
        chain("blight_swirl", CORE_MODID, BRIDGE_MODID, "remnantstars");
        // Ambient Immobilized swirl. Same shape as blight_swirl (particle type + class both
        // owned by BuildingBridges — see BuildingBridgesParticles / client.particle.
        // ImmobilizedSwirlParticle), but the owning effect module here is mixedblessings rather
        // than remnantstars, since Immobilized was migrated out to MixedBlessings per this
        // project's module ownership rule ("new pack-specific status effects -> MixedBlessings").
        chain("immobilized", CORE_MODID, BRIDGE_MODID, "mixedblessings");
    }

    private static void chain(String effectKey, String... owningModIds) {
        TRACKED_EFFECTS.put(effectKey, List.of(owningModIds));
    }

    /**
     * Evaluates every registered effect chain and logs the enabled/skipped summary.
     * Called from FMLCommonSetupEvent (enqueueWork), matching ChestVariantBridge's
     * timing convention — not strictly required here (no registry reads involved),
     * but kept consistent so all compat bridges initialise from the same lifecycle
     * point.
     */
    public static void init() {
        if (initialized) return;
        initialized = true;

        for (Map.Entry<String, List<String>> entry : TRACKED_EFFECTS.entrySet()) {
            String effectKey = entry.getKey();
            if (isChainComplete(entry.getValue())) {
                ENABLED_CHAINS.add(effectKey);
            } else {
                SKIPPED_CHAINS.add(effectKey);
            }
        }

        LOGGER.info("[BuildingBridges] Particle Effects bridge — particle_effects mod {}; effect chains complete: {}, incomplete (owning module missing): {}",
                isParticleEffectsLoaded() ? "loaded" : "not loaded",
                ENABLED_CHAINS, SKIPPED_CHAINS);
    }

    private static boolean isChainComplete(List<String> owningModIds) {
        for (String modId : owningModIds) {
            if (!ModList.get().isLoaded(modId)) {
                return false;
            }
        }
        return true;
    }

    public static boolean isParticleEffectsLoaded() {
        return ModList.get().isLoaded(PARTICLE_EFFECTS_MODID);
    }

    /**
     * True only when {@code effectKey}'s full owning-module chain is present AND the
     * Particle Effects mod itself is loaded. A complete chain with Particle Effects
     * absent means the bridge is present-but-inactive for that effect — not an error.
     * Consumed client-side by effect-specific particle providers (e.g.
     * {@code BlightBurstParticle.Provider}) to pick between a base and enhanced
     * texture-variant {@link net.minecraft.client.particle.SpriteSet}.
     */
    public static boolean isEnhancementActive(String effectKey) {
        List<String> owningModIds = TRACKED_EFFECTS.get(effectKey);
        return owningModIds != null && isChainComplete(owningModIds) && isParticleEffectsLoaded();
    }

    public static List<String> enabledChains() {
        return List.copyOf(ENABLED_CHAINS);
    }

    public static List<String> skippedChains() {
        return List.copyOf(SKIPPED_CHAINS);
    }
}
