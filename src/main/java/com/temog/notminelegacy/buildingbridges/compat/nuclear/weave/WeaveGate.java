package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.CreateNuclearHooks;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge;
import com.temog.notminelegacy.buildingbridges.config.NuclearWeaveConfig;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraftforge.fml.ModList;

/**
 * Gate of the Create Nuclear x Oh No, More Meteors! weave. {@link #modsPresent()} is the loading gate (both mods
 * installed: config, events and pack are registered). {@link #active()} is the working gate (the config switch was
 * on at game start and Create Nuclear's hooks resolved). {@link #enlightend()} adds the Enlightend radiation merge,
 * for the parts that act on Enlightend's sources. The weave never reads the merge config: that file does not exist
 * without Enlightend.
 */
public final class WeaveGate {
    private static final Logger LOGGER = LogManager.getLogger("BuildingBridges/Weave");
    public static final String CREATE_NUCLEAR = "createnuclear";
    public static final String ONMM = "ohnomoremeteors";

    private static volatile boolean active;
    private static volatile boolean creativeImmune = true;
    private static volatile boolean drainBudget;
    private static volatile boolean craftingCarry;
    private static volatile int scanBudget = 4096;
    private static volatile boolean veyriteFade = true;
    private static volatile boolean surge = true;
    private static volatile float nitroMultiplier = 1.45F;
    private static volatile boolean fallout = true;
    private static volatile boolean leak = true;
    private static volatile boolean gearAttunement = true;
    private static volatile boolean mobExposure;
    private static volatile boolean cindriteTarget = true;
    private static volatile boolean instability = true;
    private static volatile boolean shelter = true;

    private WeaveGate() {}

    public static boolean modsPresent() {
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded(CREATE_NUCLEAR) && mods.isLoaded(ONMM);
    }

    /** True when the weave is live. Set once in {@link #setup()}, so a config change while the game runs never leaves it half on. */
    public static boolean active() {
        return active;
    }

    /** The weave parts that act on Enlightend's sources: the weave plus the Create Nuclear x Enlightend merge. */
    public static boolean enlightend() {
        return active && NuclearBridge.active();
    }

    public static boolean creativeImmune() {
        return active && creativeImmune;
    }

    /** True when depleted irradium and the shelter share the per-mob drain budget. */
    public static boolean drainBudget() {
        return active && drainBudget;
    }

    public static boolean craftingCarry() {
        return active && craftingCarry;
    }

    public static boolean veyriteFade() {
        return active && veyriteFade;
    }

    public static boolean surge() {
        return active && surge;
    }

    /** Charged Veyrite blocks irradiate whoever stands near them (and silence ONMM's own Poison floor). */
    public static boolean fallout() {
        return active && fallout;
    }

    public static boolean leak() {
        return active && leak;
    }

    public static boolean gearAttunement() {
        return active && gearAttunement;
    }

    /** Heated Cindrite near a mob strips its Radiation Resistance. */
    /** The Meteoric shelter drain; it rides on the shared drain budget, so it needs that too. */
    public static boolean shelter() {
        return active && shelter && drainBudget;
    }

    public static boolean cindriteTarget() {
        return active && cindriteTarget;
    }

    /** Heated Cindrite makes irradium blocks reignite, explode or sink (an Enlightend part). */
    public static boolean instability() {
        return enlightend() && instability;
    }

    /** True when fallout and the leak also reach non-player mobs (off by default). */
    public static boolean mobExposure() {
        return mobExposure;
    }

    /** The Rimerite cooling multiplier beside a Nitrate rod or in nitrogen. */
    public static float nitroMultiplier() {
        return nitroMultiplier;
    }

    public static int scanBudget() {
        return scanBudget;
    }

    /** Common setup, on the main thread, after {@code NuclearBridge.setup()}. Call only when both mods are loaded. */
    public static void setup() {
        try {
            setupInner();
        } finally {
            // Config menu: the weave is latched here for the whole JVM, so record what is actually in effect.
            com.temog.notminelegacy.buildingbridges.configui.BridgeLatches.record("create-nuclear-onmm-weave", active);
        }
    }

    private static void setupInner() {
        if (!NuclearWeaveConfig.ENABLED.get()) {
            LOGGER.info("Create Nuclear x Oh No, More Meteors! weave is switched off in the config");
            return;
        }
        if (!CreateNuclearHooks.init()) {
            return;
        }
        boolean registered = CreateNuclearHooks.registerItemTag(itemTag("radioactive/low"), NuclearWeaveConfig.CARRIED_LOW.get());
        registered &= CreateNuclearHooks.registerItemTag(itemTag("radioactive/high"), NuclearWeaveConfig.CARRIED_HIGH.get());
        if (!registered) {
            LOGGER.warn("Carried Veyrite could not be registered with Create Nuclear; weave off");
            return;
        }
        creativeImmune = NuclearWeaveConfig.CREATIVE_IMMUNE.get();
        drainBudget = NuclearWeaveConfig.DRAIN_BUDGET.get();
        craftingCarry = NuclearWeaveConfig.CRAFTING_CARRY.get();
        scanBudget = NuclearWeaveConfig.SCAN_BUDGET_PER_TICK.get();
        veyriteFade = NuclearWeaveConfig.VEYRITE_FADE.get();
        surge = NuclearWeaveConfig.SURGE.get();
        nitroMultiplier = NuclearWeaveConfig.RIMERITE_NITRO_MULTIPLIER.get().floatValue();
        fallout = NuclearWeaveConfig.FALLOUT.get();
        leak = NuclearWeaveConfig.LEAK.get();
        gearAttunement = NuclearWeaveConfig.GEAR_ATTUNEMENT.get();
        mobExposure = NuclearWeaveConfig.MOB_EXPOSURE.get();
        cindriteTarget = NuclearWeaveConfig.CINDRITE_TARGET.get();
        instability = NuclearWeaveConfig.REIGNITION.get();
        shelter = NuclearWeaveConfig.SHELTER_DRAIN.get();
        active = true;
        OnmmEvents.subscribe();
        LOGGER.info("Create Nuclear x Oh No, More Meteors! weave ready (Enlightend parts {})",
                NuclearBridge.active() ? "on" : "off");
    }

    private static TagKey<Item> itemTag(String path) {
        return TagKey.create(Registries.ITEM, new ResourceLocation(ONMM, path));
    }
}
