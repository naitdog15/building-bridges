package com.temog.notminelegacy.buildingbridges.compat.lso;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.LsoBridgeConfig;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

/**
 * Presence-detection + startup-advisory bridge for the official Legendary Survival Overhaul
 * mod (LSO, Forge modId {@code legendarysurvivaloverhaul}).
 *
 * <p>This is the PRIMARY vehicle for the "Legendary Survival Lite" work (inverted 2026-08-11):
 * the modpack ships the official LSO jar plus this bridge; the {@code legendarysurvivallite}
 * fork is the SECONDARY vehicle, kept behaviourally in sync. LSO reads namespace-gated datapack
 * compat files ({@code data/<namespace>/legendarysurvivaloverhaul/...}) from ANY mod jar on the
 * classpath — not just its own — and this module ships a byte-identical mirror of the fork's
 * hand-authored compat data that way. The LSO-targeting mixins, the block-scan engine and the
 * config repairs all live behind gates in this package; see
 * {@code buildingbridges-lso-bridge.md} for the full picture.
 *
 * <p>LSO is a {@code compileOnly} dependency under the NARROWED import rule (2026-08-11): classes
 * that import LSO must only ever be reachable from behind a {@link ModList}/mixin-plugin gate.
 * This class is the always-loaded entry point — it is touched whether or not LSO exists — so it
 * must NEVER import an LSO class, directly or transitively, exactly like
 * {@link com.temog.notminelegacy.buildingbridges.compat.particleeffects.ParticleEffectsBridge}
 * and {@link com.temog.notminelegacy.buildingbridges.compat.untaggedmobs.UntaggedMobsBridge}.
 *
 * <p>No gameplay behavior lives here — this is a log-only presence/advisory bridge.
 */
public final class LsoBridge {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Official Legendary Survival Overhaul modId. */
    public static final String LSO_MODID = "legendarysurvivaloverhaul";

    /**
     * Duplicate temperature/thirst (Tough As Nails) and limb-damage (First Aid) systems — a
     * hard exclusion per {@code legendarysurvivallite/reference/session_context/2026-08-10/
     * COLLISION_MATRIX.md}: both race LSO's own LivingDamageEvent handler and its own
     * temperature/thirst capabilities. Unsupported together regardless of which LSO vehicle
     * (fork or this bridge) is in play.
     */
    private static final String TOUGH_AS_NAILS_MODID = "toughasnails";
    private static final String FIRST_AID_MODID = "firstaid";

    /**
     * Sinytra Connector's exact Forge-side modId wasn't confirmed during collision research
     * (see COLLISION_MATRIX.md's pick-one/unresolved notes), so both plausible ids are checked.
     */
    private static final String CONNECTOR_MODID_A = "connectormod";
    private static final String CONNECTOR_MODID_B = "connector";

    private static boolean initialized;

    private LsoBridge() {}

    public static boolean isLoaded() {
        return ModList.get().isLoaded(LSO_MODID);
    }

    /**
     * Called from {@code FMLCommonSetupEvent} (enqueueWork), matching the other compat
     * bridges' timing convention (see {@code ParticleEffectsBridge#init()}). No-op when LSO
     * isn't loaded — this whole package stays inert for packs that ship neither LSO nor the
     * Lite fork.
     */
    public static void init() {
        if (initialized) return;
        initialized = true;

        if (!isLoaded()) return;

        LOGGER.info("[BuildingBridges] Legendary Survival Overhaul bridge active — {} detected, primary compat vehicle engaged", LSO_MODID);

        if (LsoBridgeConfig.bridgeEnabled() && LsoBridgeConfig.ADVISORIES_ENABLED.get()) {
            logAdvisories();
        }
    }

    private static void logAdvisories() {
        boolean toughAsNails = ModList.get().isLoaded(TOUGH_AS_NAILS_MODID);
        boolean firstAid = ModList.get().isLoaded(FIRST_AID_MODID);
        if (toughAsNails || firstAid) {
            LOGGER.error("[BuildingBridges] Legendary Survival Overhaul is loaded alongside {} — these duplicate LSO's temperature/thirst and limb-damage systems and are UNSUPPORTED together. Remove one side.",
                    describeDuplicate(toughAsNails, firstAid));
        }

        if (ModList.get().isLoaded(CONNECTOR_MODID_A) || ModList.get().isLoaded(CONNECTOR_MODID_B)) {
            LOGGER.warn("[BuildingBridges] Sinytra Connector is loaded alongside Legendary Survival Overhaul — bridged-Fabric mods risk capability conflicts with LSO's temperature/thirst systems. Test bridged content individually.");
        }
    }

    private static String describeDuplicate(boolean toughAsNails, boolean firstAid) {
        if (toughAsNails && firstAid) return TOUGH_AS_NAILS_MODID + " and " + FIRST_AID_MODID;
        return toughAsNails ? TOUGH_AS_NAILS_MODID : FIRST_AID_MODID;
    }
}
