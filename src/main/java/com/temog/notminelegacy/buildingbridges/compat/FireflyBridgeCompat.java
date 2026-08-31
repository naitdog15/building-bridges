package com.temog.notminelegacy.buildingbridges.compat;

import net.minecraftforge.fml.ModList;

/**
 * Runtime mod-presence helper for the Building Bridges firefly blanket.
 * Mixin selection still uses the early-safe mixin plugin checks; this class is
 * for normal feature code once Forge's mod list is available.
 */
public final class FireflyBridgeCompat {
    public static final String NATURALIST_MODID = "naturalist";
    public static final String TWILIGHTFOREST_MODID = "twilightforest";
    public static final String VANILLABACKPORT_MODID = "vanillabackport";
    public static final String PARTICULAR_MODID = "particular";
    public static final String SUPPLEMENTARIES_MODID = "supplementaries";
    public static final String BUZZIER_BEES_MODID = "buzzier_bees";
    public static final String QUARK_MODID = "quark";

    private static Boolean naturalistLoaded;
    private static Boolean twilightForestLoaded;
    private static Boolean vanillaBackportLoaded;
    private static Boolean particularLoaded;
    private static Boolean supplementariesLoaded;
    private static Boolean buzzierBeesLoaded;
    private static Boolean quarkLoaded;

    private FireflyBridgeCompat() {}

    public enum Feature {
        NATURALIST_FIREFLY_ENTITY,
        GLOW_GOOP_DEPOSITS,
        GLOW_GOOP_PLACEMENT,
        VANILLA_BACKPORT_BUSHES,
        BUILDING_BRIDGES_BUSHES,
        SUPPLEMENTARIES_FIREFLY_JAR_CAPTURE,
        SUPPLEMENTARIES_BUZZIER_BEE_JAR,
        SUPPLEMENTARIES_BUZZIER_BUG_JARS,
        FIREFLY_TRAILS,
        TWILIGHT_FOREST_FIREFLY_FOREST_SPAWNS,
        CORE_BLANKET,
        FULL_AUDITED_BLANKET
    }

    public static boolean isFeatureAvailable(Feature feature) {
        return switch (feature) {
            case NATURALIST_FIREFLY_ENTITY -> canUseNaturalistFireflies();
            case GLOW_GOOP_DEPOSITS -> canUseGlowGoopDeposits();
            case GLOW_GOOP_PLACEMENT -> canUseGlowGoopPlacement();
            case VANILLA_BACKPORT_BUSHES -> canUseVanillaBackportBushes();
            case BUILDING_BRIDGES_BUSHES -> canUseBuildingBridgesBushes();
            case SUPPLEMENTARIES_FIREFLY_JAR_CAPTURE -> canUseSupplementariesFireflyJarCapture();
            case SUPPLEMENTARIES_BUZZIER_BEE_JAR -> canUseSupplementariesBuzzierBeeJar();
            case SUPPLEMENTARIES_BUZZIER_BUG_JARS -> canUseSupplementariesBuzzierBugJars();
            case FIREFLY_TRAILS -> canUseFireflyTrails();
            case TWILIGHT_FOREST_FIREFLY_FOREST_SPAWNS -> canUseTwilightForestFireflyForestSpawns();
            case CORE_BLANKET -> isCoreBlanketLinked();
            case FULL_AUDITED_BLANKET -> isFullAuditedBlanketLinked();
        };
    }

    public static boolean isNaturalistLoaded() {
        if (naturalistLoaded == null) {
            naturalistLoaded = isLoaded(NATURALIST_MODID);
        }
        return naturalistLoaded;
    }

    public static boolean isTwilightForestLoaded() {
        if (twilightForestLoaded == null) {
            twilightForestLoaded = isLoaded(TWILIGHTFOREST_MODID);
        }
        return twilightForestLoaded;
    }

    public static boolean isVanillaBackportLoaded() {
        if (vanillaBackportLoaded == null) {
            vanillaBackportLoaded = isLoaded(VANILLABACKPORT_MODID);
        }
        return vanillaBackportLoaded;
    }

    public static boolean isParticularLoaded() {
        if (particularLoaded == null) {
            particularLoaded = isLoaded(PARTICULAR_MODID);
        }
        return particularLoaded;
    }

    public static boolean isSupplementariesLoaded() {
        if (supplementariesLoaded == null) {
            supplementariesLoaded = isLoaded(SUPPLEMENTARIES_MODID);
        }
        return supplementariesLoaded;
    }

    public static boolean isBuzzierBeesLoaded() {
        if (buzzierBeesLoaded == null) {
            buzzierBeesLoaded = isLoaded(BUZZIER_BEES_MODID);
        }
        return buzzierBeesLoaded;
    }

    public static boolean isQuarkLoaded() {
        if (quarkLoaded == null) {
            quarkLoaded = isLoaded(QUARK_MODID);
        }
        return quarkLoaded;
    }

    public static boolean canUseNaturalistFireflies() {
        return isNaturalistLoaded();
    }

    public static boolean canUseGlowGoopDeposits() {
        return isNaturalistLoaded() && isTwilightForestLoaded();
    }

    public static boolean canUseGlowGoopPlacement() {
        return canUseGlowGoopDeposits();
    }

    public static boolean canUseVanillaBackportBushes() {
        return isNaturalistLoaded() && isVanillaBackportLoaded();
    }

    public static boolean canUseBuildingBridgesBushes() {
        return isNaturalistLoaded();
    }

    public static boolean canUseSupplementariesFireflyJarCapture() {
        return isNaturalistLoaded() && isTwilightForestLoaded() && isSupplementariesLoaded();
    }

    public static boolean canUseSupplementariesBuzzierBeeJar() {
        return isBuzzierBeesLoaded() && isSupplementariesLoaded();
    }

    public static boolean canUseSupplementariesBuzzierBugJars() {
        return isBuzzierBeesLoaded() && isSupplementariesLoaded();
    }

    public static boolean canUseFireflyTrails() {
        return isNaturalistLoaded() && isParticularLoaded();
    }

    public static boolean canUseTwilightForestFireflyForestSpawns() {
        return isNaturalistLoaded() && isTwilightForestLoaded();
    }

    public static boolean isCoreBlanketLinked() {
        return isNaturalistLoaded() && isTwilightForestLoaded();
    }

    public static boolean isFullAuditedBlanketLinked() {
        return isNaturalistLoaded()
                && isTwilightForestLoaded()
                && isVanillaBackportLoaded()
                && isParticularLoaded();
    }

    public static String describeLoadedFireflyMods() {
        return "naturalist=" + isNaturalistLoaded()
                + ", twilightforest=" + isTwilightForestLoaded()
                + ", vanillabackport=" + isVanillaBackportLoaded()
                + ", particular=" + isParticularLoaded()
                + ", supplementaries=" + isSupplementariesLoaded()
                + ", buzzier_bees=" + isBuzzierBeesLoaded();
    }

    private static boolean isLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }
}
