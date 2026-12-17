package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for the Create Nuclear x Oh No, More Meteors! nuclear weave.
 * Stored in {@code config/buildingbridges/create-nuclear-&-onmm-weave.toml}. Registered whenever both mods are loaded
 * (Enlightend is not needed), and read only at use time or once in the weave's setup; a switch marked "read at game
 * start" needs a restart.
 */
public final class NuclearWeaveConfig {
    private NuclearWeaveConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.DoubleValue CARRIED_LOW;
    public static final ForgeConfigSpec.DoubleValue CARRIED_HIGH;
    public static final ForgeConfigSpec.BooleanValue CRAFTING_CARRY;
    public static final ForgeConfigSpec.BooleanValue CREATIVE_IMMUNE;
    public static final ForgeConfigSpec.BooleanValue VEYRITE_FADE;
    public static final ForgeConfigSpec.BooleanValue SURGE;
    public static final ForgeConfigSpec.DoubleValue RIMERITE_NITRO_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue LEAK;
    public static final ForgeConfigSpec.BooleanValue FALLOUT;
    public static final ForgeConfigSpec.BooleanValue GEAR_ATTUNEMENT;
    public static final ForgeConfigSpec.BooleanValue MOB_EXPOSURE;
    public static final ForgeConfigSpec.BooleanValue METEORIC_ABSORB;
    public static final ForgeConfigSpec.BooleanValue RIMERITE_DAMPER;
    public static final ForgeConfigSpec.BooleanValue CINDRITE_AMP;
    public static final ForgeConfigSpec.BooleanValue FURNACE_OVERDRIVE;
    public static final ForgeConfigSpec.BooleanValue FURNACE_MELT;
    public static final ForgeConfigSpec.BooleanValue BOMB_CINDRITE;
    public static final ForgeConfigSpec.BooleanValue REIGNITION;
    public static final ForgeConfigSpec.BooleanValue CINDRITE_TARGET;
    public static final ForgeConfigSpec.DoubleValue CINDRITE_INSTABILITY;
    public static final ForgeConfigSpec.IntValue CINDRITE_INTERVAL;
    public static final ForgeConfigSpec.ConfigValue<String> CINDRITE_ONLY;
    public static final ForgeConfigSpec.BooleanValue SHELTER_DRAIN;
    public static final ForgeConfigSpec.BooleanValue DRAIN_BUDGET;
    public static final ForgeConfigSpec.IntValue SCAN_BUDGET_PER_TICK;

    static {
        BUILDER.comment("Create Nuclear x Oh No, More Meteors!: the nuclear weave (Veyrite, Rimerite, Cindrite and Meteoric",
                        "materials acting on Create Nuclear's radiation and reactor).",
                        "Needs both mods. The parts that act on Enlightend's irradium sources also need Enlightend and its",
                        "radiation merge (create-nuclear-&-enlightend-radiation.toml).")
                .push("onmmWeave");
        ENABLED = BUILDER
                .comment("false = the weave does nothing. Read at game start: restart after changing it.")
                .define("enabled", true);
        CARRIED_LOW = BUILDER
                .comment("Radiation per carried item in #ohnomoremeteors:radioactive/low (raw Veyrite, Veyrite ingot).",
                        "For scale: Create Nuclear's raw uranium is 3. Read at game start.")
                .defineInRange("carriedLow", 1.0D, 0.0D, 1000.0D);
        CARRIED_HIGH = BUILDER
                .comment("Radiation per carried item in #ohnomoremeteors:radioactive/high (Veyrite block). Read at game start.")
                .defineInRange("carriedHigh", 12.0D, 0.0D, 1000.0D);
        CRAFTING_CARRY = BUILDER
                .comment("true = radioactive items in the 2x2 crafting grid, an open crafting table grid and on the cursor count as carried.")
                .define("craftingCarry", true);
        CREATIVE_IMMUNE = BUILDER
                .comment("true = creative-mode players are immune to the weave's doses. Read at game start.")
                .define("creativeImmune", true);
        VEYRITE_FADE = BUILDER.comment("Veyrite rods fade as they age in a reactor.").define("veyriteFade", true);
        SURGE = BUILDER.comment("A reactor with Veyrite rods surges unpredictably.").define("surge", true);
        RIMERITE_NITRO_MULTIPLIER = BUILDER
                .comment("A Rimerite rod beside a Nitrate rod, or in nitrogen, cools this much harder (not cumulative).")
                .defineInRange("rimeriteNitroMultiplier", 1.45D, 1.0D, 5.0D);
        LEAK = BUILDER.comment("A reactor running Veyrite irradiates players near it.").define("leak", true);
        FALLOUT = BUILDER.comment("Charged Veyrite blocks irradiate players near them. Read at game start.").define("fallout", true);
        GEAR_ATTUNEMENT = BUILDER.comment("Veyrite armour reduces Veyrite-sourced doses.").define("gearAttunement", true);
        MOB_EXPOSURE = BUILDER
                .comment("false = Veyrite fallout and the reactor leak irradiate players only (the default). true = every living",
                        "mob in range takes them too. Used by the lab's server tests, which have no player. Read at game start.")
                .define("mobExposure", false);
        METEORIC_ABSORB = BUILDER.comment("Meteoric rock and alloy beside an irradium source soak up its radiation.").define("meteoricAbsorb", true);
        RIMERITE_DAMPER = BUILDER.comment("Frozen Rimerite beside an irradium source damps its radiation.").define("rimeriteDamper", true);
        CINDRITE_AMP = BUILDER.comment("Heated Cindrite beside an irradium source amplifies its radiation.").define("cindriteAmp", true);
        FURNACE_OVERDRIVE = BUILDER.comment("Heated Cindrite makes a Nuclear Furnace burn its fuel faster.").define("furnaceOverdrive", true);
        FURNACE_MELT = BUILDER.comment("A burning Nuclear Furnace melts the frost of Rimerite beside it.").define("furnaceMelt", true);
        BOMB_CINDRITE = BUILDER.comment("Heated Cindrite near an Irradium Bomb strengthens its burst.").define("bombCindrite", true);
        REIGNITION = BUILDER
                .comment("Heated Cindrite makes irradium blocks nearby unstable: depleted ones can reignite (one tier lower), any",
                        "can explode or sink into the ground. Read at game start.")
                .define("reignition", true);
        CINDRITE_INSTABILITY = BUILDER
                .comment("Multiplies the chance of all three Cindrite events (reignite, explode, sink). 0 turns them off.")
                .defineInRange("cindriteInstability", 1.0D, 0.0D, 1000.0D);
        CINDRITE_INTERVAL = BUILDER
                .comment("Ticks between two Cindrite checks of one irradium block (the lab's server tests shorten it).")
                .defineInRange("cindriteInterval", 100, 5, 24000);
        CINDRITE_ONLY = BUILDER
                .comment("Lab testing: \"\" = all three Cindrite events; \"reignite\", \"explode\" or \"sink\" allows only that one.")
                .define("cindriteOnly", "");
        CINDRITE_TARGET = BUILDER.comment("Heated Cindrite beside a mob strips its Radiation Resistance.").define("cindriteTarget", true);
        SHELTER_DRAIN = BUILDER.comment("Meteoric rock around a mob drains its running radiation faster.").define("shelterDrain", true);
        DRAIN_BUDGET = BUILDER
                .comment("true = depleted irradium and the Meteoric shelter share one per-mob budget, so all extra drain together",
                        "never exceeds the natural decay (total at most twice as fast). false = every depleted block drains",
                        "on its own, as before. Read at game start.")
                .define("drainBudget", true);
        SCAN_BUDGET_PER_TICK = BUILDER
                .comment("Most block reads all weave scans may use together in one server tick, shield rays included; the rest",
                        "wait for a later tick. The minimum fits the largest single scan twice (target scans use the low half).")
                .defineInRange("scanBudgetPerTick", 4096, com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.ScanBudget.MIN_BUDGET, 1_000_000);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}
