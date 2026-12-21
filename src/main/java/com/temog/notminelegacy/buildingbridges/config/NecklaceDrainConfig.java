package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for the Wildscapes Illusionist Necklace durability drain.
 * Stored in {@code config/buildingbridges/wildscapes-illusionist-necklace.toml}; registered only when Wildscapes is loaded.
 */
public final class NecklaceDrainConfig {
    private NecklaceDrainConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.IntValue ACTIVATION_COST;
    public static final ForgeConfigSpec.IntValue BASE_DRAIN_PER_SECOND;
    public static final ForgeConfigSpec.IntValue STEP_SECONDS;
    public static final ForgeConfigSpec.IntValue MAX_DRAIN_PER_SECOND;
    public static final ForgeConfigSpec.IntValue RESET_AFTER_SECONDS;

    static {
        BUILDER.comment("The longer a player stays invisible with the Illusionist Necklace, the faster it wears out.",
                "Wildscapes itself takes 1 durability per second (its own 'drainTicks' setting, 20 by default); this adds to that.",
                "The necklace never drops below 1 durability left from this: like Wildscapes' own rule, it stops working instead of breaking.",
                "Creative and spectator players are not charged. The extra damage goes through the normal durability rules, so Unbreaking",
                "still helps and Mending still repairs. Wildscapes' own settings and the repair rules are not changed.")
                .push("Illusionist Necklace");
        ENABLED = BUILDER.comment("Master switch. Off = Wildscapes' own 1 durability per second only.")
                .define("Enabled", true);
        ACTIVATION_COST = BUILDER.comment("Durability taken at once every time the necklace turns on (starts sneaking with it held). 0 = none.")
                .defineInRange("Activation Cost", 8, 0, 432);
        BASE_DRAIN_PER_SECOND = BUILDER.comment("Total durability per second at the start of a streak, Wildscapes' own 1 per second included.",
                "2 = Wildscapes' 1 plus 1 extra from this mod.")
                .defineInRange("Base Drain Per Second", 2, 1, 64);
        STEP_SECONDS = BUILDER.comment("The rate goes up by 1 per second after every this many seconds of unbroken use.")
                .defineInRange("Step Seconds", 8, 1, 600);
        MAX_DRAIN_PER_SECOND = BUILDER.comment("The rate stops rising here (durability per second, Wildscapes' own included).")
                .defineInRange("Max Drain Per Second", 8, 1, 64);
        RESET_AFTER_SECONDS = BUILDER.comment("Seconds without using the necklace before the streak is forgotten and the rate starts over.",
                "A shorter break keeps the streak, but turning the necklace on again still pays the activation cost.")
                .defineInRange("Reset After Seconds", 5, 1, 600);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}
