package com.temog.notminelegacy.buildingbridges.compat.nekomasfixed;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.NekomasBackportConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * BR-05 — startup audit of the Vanilla Backport content Nekoma's Fixed's {@code BackportedContent}
 * class expects to find registered under {@code minecraft:}.
 *
 * <p>Nekoma's Fixed never checks whether {@code vanillabackport} is loaded before reading its own
 * {@code BackportedContent} handles — it checks each {@code RegistryObject#isPresent()} instead, so
 * an id Vanilla Backport doesn't register just leaves the matching feature quietly inert. This is the
 * case a {@code ModList.isLoaded} gate can never catch on its own: both mods report loaded and the
 * content still isn't there. This class says the gap out loud instead of leaving it to be discovered
 * in play.
 *
 * <p><b>Verified against {@code vanillabackport-forge-1.20.1-1.1.5.1.jar}</b> (its own lang file and
 * class list, no decompiling): that build ships {@code minecraft:open_eyeblossom},
 * {@code minecraft:resin_clump} and {@code minecraft:happy_ghast}, but ships neither
 * {@code minecraft:copper_nugget} nor {@code minecraft:iron_spear} nor any of the four
 * {@code minecraft:copper_helmet/chestplate/leggings/boots} armour pieces. The probe list below
 * mirrors Nekoma's Fixed's own {@code BackportedContent} field set (the four items plus the one
 * entity type) with one addition: the four copper armour pieces, which aren't
 * {@code BackportedContent} fields at all but are exactly what Nekoma's Fixed's own
 * {@code nekomasfixed:copper_armour} tag names as optional members alongside its own copper crown —
 * see that tag and {@code NekomasFixedConfig#COPPER_ARMOUR_SET}. Don't grow this list further
 * without a matching Nekoma's Fixed expectation behind the new id.
 *
 * <p><b>Read-only and advisory-only, on purpose.</b> This class never imports a Nekoma's Fixed or
 * Vanilla Backport type, never registers anything, and never touches either mod's config — it only
 * calls {@code ForgeRegistries.ITEMS}/{@code ENTITY_TYPES.containsKey} against hardcoded
 * {@code minecraft:} ids and logs what it finds. It also never claims to know WHY an id is missing:
 * the confirmed Vanilla Backport {@code CommonConfig} flag names (pulled from that jar's own
 * constant pool, not from decompiled behaviour) cover things like {@code hasResin} and
 * {@code hasBushes} but include nothing that looks like it would gate copper armour or spears —
 * on the 1.1.5.1 build those five ids simply aren't in the jar as content at all, config or no
 * config. The log text says "check", never "this flag did it".
 *
 * <p>Because nothing here imports either mod, this class is safe to classload unconditionally, but
 * it is only ever reached from behind the double {@code ModList} gate at its call site in common
 * setup (mirrors {@code ChestVariantBridge#init()}'s lifecycle point — after
 * {@code FMLCommonSetupEvent} registries are frozen, so the {@code containsKey} checks below are
 * reliable) — see that call site for the activation log line this feature reports under.
 */
public final class NekomasBackportAudit {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final String NEKOMASFIXED_MODID = "nekomasfixed";
    private static final String VANILLA_BACKPORT_MODID = "vanillabackport";
    private static final String NAMESPACE = "minecraft";

    private static boolean initialized;

    private NekomasBackportAudit() {}

    /**
     * Called from {@code FMLCommonSetupEvent} (enqueueWork), after the item/entity-type registries
     * are frozen. No-op unless both {@code nekomasfixed} and {@code vanillabackport} are loaded —
     * checked again here as belt-and-braces even though the call site already gates on both, same
     * defensive style as {@code LsoBridge#init()}.
     */
    public static void init() {
        if (initialized) return;
        initialized = true;

        if (!ModList.get().isLoaded(NEKOMASFIXED_MODID) || !ModList.get().isLoaded(VANILLA_BACKPORT_MODID)) {
            return;
        }
        if (!NekomasBackportConfig.ENABLE_STARTUP_AUDIT.get()) {
            return;
        }

        try {
            runAudit();
        } catch (Exception | LinkageError failure) {
            LOGGER.error("[BuildingBridges] Nekoma's Fixed x Vanilla Backport content audit failed to run — this is diagnostics only, no gameplay behaviour depends on it.", failure);
        }
    }

    private static void runAudit() {
        boolean openEyeblossom = itemPresent("open_eyeblossom");
        boolean resinClump = itemPresent("resin_clump");
        boolean happyGhast = entityPresent("happy_ghast");
        boolean copperNugget = itemPresent("copper_nugget");
        boolean ironSpear = itemPresent("iron_spear");
        boolean copperHelmet = itemPresent("copper_helmet");
        boolean copperChestplate = itemPresent("copper_chestplate");
        boolean copperLeggings = itemPresent("copper_leggings");
        boolean copperBoots = itemPresent("copper_boots");
        int copperArmourPresent = countTrue(copperHelmet, copperChestplate, copperLeggings, copperBoots);

        LOGGER.info("[BuildingBridges] Nekoma's Fixed x Vanilla Backport content audit — open_eyeblossom={}, resin_clump={}, happy_ghast={}, copper_nugget={}, iron_spear={}, copper armour pieces={}/4",
                openEyeblossom, resinClump, happyGhast, copperNugget, ironSpear, copperArmourPresent);

        // Expect-present on a healthy Vanilla Backport install. Only warns if the actual build
        // deviates from that — a much older/newer or config-stripped VB than the 1.1.5.1 baseline
        // this audit was written against.
        if (!openEyeblossom) {
            warnMissingNoFlag("minecraft:open_eyeblossom", "eyeblossomMoobloom",
                    "the eyeblossom Moobloom variant's food-effect hookup has no eyeblossom item to read");
        }
        if (!resinClump) {
            warnMissing("minecraft:resin_clump", "backportedSlingshotAmmo",
                    "the resin-clump slingshot round is inert (copper-nugget round is checked separately below)",
                    "hasResin");
        }
        if (!happyGhast) {
            warnMissingNoFlag("minecraft:happy_ghast", "harnesses",
                    "the custom ghast-harness texture hookup (GhastHarnessTextures) has no happy ghast entity to render onto");
        }

        // Expect-absent on Vanilla Backport 1.1.5.1 — confirmed missing from that jar entirely
        // (not merely config-gated), reported here so the gap doesn't have to be rediscovered by
        // someone wondering why a "loaded" feature does nothing.
        if (!copperNugget) {
            warnMissingNoFlag("minecraft:copper_nugget", "backportedSlingshotAmmo",
                    "the copper-nugget slingshot round is inert (resin-clump round is checked separately above)");
        }
        if (!ironSpear) {
            warnMissingNoFlag("minecraft:iron_spear", "spearInteractions",
                    "the dispenser-stab and pillager-equip spear layer has no spear item to act on");
        }
        if (copperArmourPresent < 4) {
            List<String> missing = new ArrayList<>(4);
            if (!copperHelmet) missing.add("minecraft:copper_helmet");
            if (!copperChestplate) missing.add("minecraft:copper_chestplate");
            if (!copperLeggings) missing.add("minecraft:copper_leggings");
            if (!copperBoots) missing.add("minecraft:copper_boots");
            LOGGER.warn("[BuildingBridges] Nekoma's Fixed x Vanilla Backport content audit — {} of 4 Vanilla Backport copper armour pieces missing ({}): Nekoma's Fixed's copperArmourSet config toggle governs a set bonus that, with these absent, has nothing to count besides Nekoma's Fixed's own copper crown — its nekomasfixed:copper_armour tag lists all four minecraft:copper_* pieces as optional members and today resolves to the crown alone. Check whether a newer Vanilla Backport build adds this armour before assuming a config flag disabled it: none was confirmed for this content in the 1.1.5.1 jar's CommonConfig constant pool, which suggests it isn't shipped on this build at all rather than toggled off.",
                    missing.size(), String.join(", ", missing));
        }
    }

    /** Missing id where a plausible Vanilla Backport {@code CommonConfig} flag is confirmed to exist. */
    private static void warnMissing(String id, String nfConfigKey, String consequence, String vbFlagToCheck) {
        LOGGER.warn("[BuildingBridges] Nekoma's Fixed x Vanilla Backport content audit — {} not found in this Vanilla Backport build: {}. Check Nekoma's Fixed's {} config toggle and Vanilla Backport's {} config flag — naming that flag is a \"check this\", not a confirmed cause; it's read off Vanilla Backport's own config constant pool, not decompiled behaviour.",
                id, consequence, nfConfigKey, vbFlagToCheck);
    }

    /** Missing id where no matching Vanilla Backport config flag was found at all — likely absent from this build's content, not toggled off. */
    private static void warnMissingNoFlag(String id, String nfConfigKey, String consequence) {
        LOGGER.warn("[BuildingBridges] Nekoma's Fixed x Vanilla Backport content audit — {} not found in this Vanilla Backport build: {}. Check Nekoma's Fixed's {} config toggle; no matching Vanilla Backport CommonConfig flag was found for this id, so this looks like content this Vanilla Backport build doesn't ship at all rather than something toggled off — worth checking for a newer Vanilla Backport version.",
                id, consequence, nfConfigKey);
    }

    private static boolean itemPresent(String path) {
        return ForgeRegistries.ITEMS.containsKey(new ResourceLocation(NAMESPACE, path));
    }

    private static boolean entityPresent(String path) {
        return ForgeRegistries.ENTITY_TYPES.containsKey(new ResourceLocation(NAMESPACE, path));
    }

    private static int countTrue(boolean... values) {
        int n = 0;
        for (boolean value : values) {
            if (value) n++;
        }
        return n;
    }
}
