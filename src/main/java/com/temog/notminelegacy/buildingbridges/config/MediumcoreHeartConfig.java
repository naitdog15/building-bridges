package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for the Mediumcore x Baubley Heart Canisters bridge.
 * Stored in {@code config/buildingbridges/mediumcore-&-baubley-heart-canisters.toml}.
 */
public final class MediumcoreHeartConfig {
    private MediumcoreHeartConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.DoubleValue RED_HEART_HP;
    public static final ForgeConfigSpec.DoubleValue RED_HEART_HEAL_HP;
    public static final ForgeConfigSpec.DoubleValue YELLOW_HEART_HP;
    public static final ForgeConfigSpec.DoubleValue GREEN_HEART_HP;
    public static final ForgeConfigSpec.DoubleValue BLUE_HEART_HP;
    public static final ForgeConfigSpec.IntValue TEMP_HEARTS_CAP;

    static {
        BUILDER.comment("Eating a Baubley Heart Canisters heart also gives back max health Mediumcore took.",
                "Only Mediumcore's own loss is restored: never above what it took, never touching canisters,",
                "amulets, Aether life shards, Legendary Survival Overhaul or any other max-health source.",
                "The golden apples no longer restore Mediumcore max health (datapack tag override).")
                .push("hearts");
        ENABLED = BUILDER.comment("Master switch for the heart restore. The hearts still heal as usual when off.")
                .define("enabled", true);
        RED_HEART_HP = BUILDER.comment("Max health (HP, 2 = one heart) a red heart gives back of what Mediumcore took (never more than was taken, never above the original max).",
                "A new key name on purpose: the old 'redHeartRestoreHp' (0 = heal only) in existing files is no longer read.")
                .defineInRange("redHeartMaxHealthHp", 2.0D, 0.0D, 40.0D);
        RED_HEART_HEAL_HP = BUILDER.comment("Health (HP) a red heart heals in total ONLY while max health is missing (Mediumcore took some): 2 = one heart, it fills the heart it just gave back.",
                "When no max health is missing it heals to full, as the heart itself does. A red heart is not eaten when nothing is missing and health is full.")
                .defineInRange("redHeartHealHp", 2.0D, 0.0D, 40.0D);
        YELLOW_HEART_HP = BUILDER.comment("Max health (HP, 2 = one heart) a yellow heart gives (restores Mediumcore-lost max health first; the rest becomes temporary hearts).")
                .defineInRange("yellowHeartRestoreHp", 2.0D, 0.0D, 40.0D);
        GREEN_HEART_HP = BUILDER.comment("Max health (HP, 2 = one heart) a green heart restores.")
                .defineInRange("greenHeartRestoreHp", 4.0D, 0.0D, 40.0D);
        BLUE_HEART_HP = BUILDER.comment("Max health (HP, 2 = one heart) a blue heart gives. 0 = heal only.")
                .defineInRange("blueHeartRestoreHp", 6.0D, 0.0D, 40.0D);
        TEMP_HEARTS_CAP = BUILDER.comment("Most temporary hearts a player can hold at once (10 = 20 HP). Temporary hearts are spent before normal health,",
                "are never refilled by healing, and are lost on death.")
                .defineInRange("temporaryHeartsCap", 10, 0, 40);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}
