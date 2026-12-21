package com.temog.notminelegacy.buildingbridges.config;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Config for the Nekoma's Fixed x New Trials wildfire bridge (BR-02 {@code wildfire-trial-rewards}
 * + BR-03 {@code wildfire-breeze-drops}). Stored in
 * {@code config/buildingbridges/nekomas-fixed-&-new-trials-wildfire.toml}, two sections because
 * both features bridge the same mod pair — same "one file, new {@code [section]}" rule
 * {@link com.temog.notminelegacy.buildingbridges.config.ShibaArmorConfig} and every other paired
 * bridge config already follows.
 *
 * <p>Both {@code NekomasTrialRewardLoot} and {@code NekomasWildfireDropLoot} read these fields
 * fresh inside their {@code LootTableLoadEvent} handler on every fire — the table reloads on every
 * datapack refresh, so nothing here is ever baked into a local field.
 *
 * <p><b>Why NF's tables, not ntrials' own.</b> NF's {@code NetherFortressPiecesCastleEntranceMixin}
 * places an {@code ntrials:trial_spawner} pointed at {@code nekomasfixed:spawners/wildfire} /
 * {@code _wildfire_ominous}, and NF ships the normal table completely empty
 * ({@code {"type":"minecraft:chest","pools":[]}}) — verified against the shipped jar, not assumed.
 * This class exists to let that arena actually pay out when both mods are present, without ever
 * touching NF's own JSON.
 */
public final class NekomasTrialsConfig {

    private NekomasTrialsConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public  static final ForgeConfigSpec SPEC;

    // ── master ──────────────────────────────────────────────────────────────

    public static final ForgeConfigSpec.BooleanValue ENABLED;

    // ── wildfire_arena (BR-02) ──────────────────────────────────────────────

    public static final ForgeConfigSpec.BooleanValue ENABLE_TRIAL_KEY_REWARDS;
    public static final ForgeConfigSpec.IntValue TRIAL_KEY_COUNT;
    public static final ForgeConfigSpec.IntValue OMINOUS_TRIAL_KEY_COUNT;

    // ── wildfire_drops (BR-03) ───────────────────────────────────────────────

    public static final ForgeConfigSpec.BooleanValue ENABLE_BREEZE_ROD;
    public static final ForgeConfigSpec.DoubleValue BREEZE_ROD_CHANCE;
    public static final ForgeConfigSpec.DoubleValue BREEZE_ROD_LOOTING_BOOST;

    static {
        BUILDER.comment("Whole-bridge switch for the Wildfire arena rewards and the Wildfire drops.").push("master");
        ENABLED = BUILDER
                .comment("Master switch for the whole bridge. When off, the Wildfire arena gets no trial keys and the",
                         "Wildfire gets no breeze rod drop, whatever the sections below say. Your other settings are kept.",
                         "Takes effect the next time loot tables load (world load or /reload).")
                .define("enabled", true);
        BUILDER.pop();

        // Nekoma's Fixed fortress Wildfire arena x New Trials bridge. No-op in every section
        // below when either nekomasfixed or ntrials is absent.
        BUILDER.comment("BR-02: fills NF's fortress trial-spawner reward tables, which ship empty",
                         "(normal) or key-less (ominous), with New Trials keys.").push("wildfire_arena");

        ENABLE_TRIAL_KEY_REWARDS = BUILDER
                .comment("Master toggle. When false, neither spawner table below is touched and",
                         "the fortress arena stays exactly as Nekoma's Fixed ships it.")
                .define("enableTrialKeyRewards", true);

        TRIAL_KEY_COUNT = BUILDER
                .comment("How many ntrials:trial_key items the normal (non-ominous) fortress",
                         "spawner grants on top of NF's own (currently empty) reward table.")
                .defineInRange("trialKeyCount", 1, 1, 4);

        OMINOUS_TRIAL_KEY_COUNT = BUILDER
                .comment("How many ntrials:ominous_trial_key items the ominous fortress spawner",
                         "grants, in addition to NF's own nether heart / netherite scrap / crown",
                         "smithing template rewards.")
                .defineInRange("ominousTrialKeyCount", 1, 1, 4);

        BUILDER.pop();

        BUILDER.comment("BR-03: gives NF's fortress Wildfire a chance to drop a New Trials breeze",
                         "rod, matching ntrials' own killed-by-player + looting shape.").push("wildfire_drops");

        ENABLE_BREEZE_ROD = BUILDER
                .comment("Master toggle. When false, the Wildfire's own loot table",
                         "(nekomasfixed:entities/wildfire) is left untouched.")
                .define("enableBreezeRod", true);

        BREEZE_ROD_CHANCE = BUILDER
                .comment("Base chance (0.0-1.0) a player-killed Wildfire drops one",
                         "ntrials:breeze_rod, before the looting boost below. Deliberately",
                         "conservative -- the Wildfire is a set-piece fortress mob, not a farmable",
                         "one. Default 0.5 matches ntrials' own breeze.json mean at looting 0.")
                .defineInRange("breezeRodChance", 0.5, 0.0, 1.0);

        BREEZE_ROD_LOOTING_BOOST = BUILDER
                .comment("Chance added per level of Looting on the killing weapon, on top of",
                         "breezeRodChance. Deliberately stingier at high looting than ntrials' own",
                         "breeze -- this is a second, rarer rod source, not a replacement farm.")
                .defineInRange("breezeRodLootingBoost", 0.1, 0.0, 1.0);

        BUILDER.pop();

        SPEC = BUILDER.build();
    }

    /** Whole-bridge switch. Fail-open (true) while the config is not loaded. */
    public static boolean bridgeEnabled() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }

    /** Arena key rewards: bridge master AND the arena section toggle. */
    public static boolean trialKeyRewardsActive() {
        return bridgeEnabled() && ENABLE_TRIAL_KEY_REWARDS.get();
    }

    /** Breeze rod drop: bridge master AND the drops section toggle. */
    public static boolean breezeRodActive() {
        return bridgeEnabled() && ENABLE_BREEZE_ROD.get();
    }
}
