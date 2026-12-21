package com.temog.notminelegacy.buildingbridges.config;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Naturalist + Twilight Forest + Particular firefly bridge settings.
 * (The bush section also bridges Vanilla Backport's firefly bush.)
 * Stored in {@code config/buildingbridges/naturalist-&-twilight-forest-&-particular-fireflies.toml}.
 *
 * <p>The goop seeder is server-side: live Naturalist firefly entities
 * periodically deposit Glow Goop (re-skinned twilightforest:firefly) blocks
 * onto nearby solid faces. The particle trail is client-side cosmetic:
 * Naturalist firefly entities emit particular:firefly particles around
 * themselves.
 */
public final class FireflyConfig {
    private FireflyConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;
    public static final String FILE = "buildingbridges/naturalist-&-twilight-forest-&-particular-fireflies.toml";

    public static final ForgeConfigSpec.BooleanValue MASTER_ENABLED;

    public static final ForgeConfigSpec.BooleanValue SEEDER_ENABLED;
    public static final ForgeConfigSpec.IntValue SEEDER_DWELL_TICKS;
    public static final ForgeConfigSpec.DoubleValue HABITAT_RADIUS;

    public static final ForgeConfigSpec.BooleanValue TRAIL_ENABLED;
    public static final ForgeConfigSpec.IntValue TRAIL_INTERVAL_TICKS;
    public static final ForgeConfigSpec.DoubleValue TRAIL_MAX_DISTANCE_BLOCKS;

    public static final ForgeConfigSpec.IntValue GOO_GLOW_SKY_LIGHT_MAX;

    public static final ForgeConfigSpec.BooleanValue PLACEMENT_ENABLED;

    public static final ForgeConfigSpec.BooleanValue NIGHT_EJECTION_ENABLED;
    public static final ForgeConfigSpec.DoubleValue NIGHT_EJECTION_CHANCE;
    public static final ForgeConfigSpec.DoubleValue NIGHT_STAY_CHANCE;
    public static final ForgeConfigSpec.DoubleValue NIGHT_HIDE_CHANCE;

    static {
        BUILDER.comment("Master switch for the whole firefly bridge.").push("master");
        MASTER_ENABLED = BUILDER
                .comment("Master switch for the whole bridge. When off, the goop seeder and habitat goal, the particle trail,",
                        "glow goop placement, firefly bush ejection and the night hide roll all stop, and the Twilight Forest",
                        "goo block lights as in Twilight Forest alone. Sub-settings are kept. Applies live.")
                .define("enabled", true);
        BUILDER.pop();

        BUILDER.comment("Naturalist + Twilight Forest + Particular firefly bridge.").push("fireflies");

        BUILDER.comment("Server-side: Naturalist firefly entities deposit Glow Goop blocks on nearby surfaces.")
                .push("seeder");

        SEEDER_ENABLED = BUILDER
                .comment("Master switch for the goop deposit seeder.")
                .define("enabled", true);

        SEEDER_DWELL_TICKS = BUILDER
                .comment("How many ticks a firefly must stay in the same block — adjacent to a sturdy face,",
                        "with no existing deposit there — before it leaves a Glow Goop block.",
                        "20 ticks = 1 second. Lower = quicker deposits when fireflies hover; higher = more selective.")
                .defineInRange("dwellTicks", 40, 1, 6000);

        HABITAT_RADIUS = BUILDER
                .comment("Block radius around the firefly's home deposit it prefers to stay within (habitat).",
                        "Once outside this radius the firefly navigates back; vanilla wander resumes inside.",
                        "Set to 0 to disable the habitat goal entirely.")
                .defineInRange("habitatRadius", 30.0D, 0.0D, 256.0D);

        BUILDER.pop();

        BUILDER.comment("Goo block light emission: suppressed when the area is already bright.")
                .push("glow");

        GOO_GLOW_SKY_LIGHT_MAX = BUILDER
                .comment("Sky-light level above which the goo block stops emitting block light.",
                        "Sky light is 0 in caves and fully sealed rooms; 15 in open daylight.",
                        "Default 7: glows underground, in enclosed rooms, and at night outdoors.",
                        "Set to 15 to always emit; set to 0 to only emit in fully enclosed spaces.")
                .defineInRange("gooGlowSkyLightMax", 7, 0, 15);

        BUILDER.pop();

        BUILDER.comment("Client-side: cosmetic particular:firefly particle trail around live fireflies.")
                .push("trail");

        TRAIL_ENABLED = BUILDER
                .comment("Master switch for the particle trail.")
                .define("enabled", true);

        TRAIL_INTERVAL_TICKS = BUILDER
                .comment("Ticks between trail particle emissions per firefly entity.",
                        "Lower values produce a denser trail.")
                .defineInRange("intervalTicks", 8, 1, 200);

        TRAIL_MAX_DISTANCE_BLOCKS = BUILDER
                .comment("Maximum distance from the player at which trail particles will spawn.",
                        "Far-away fireflies skip particle emission to save client performance.")
                .defineInRange("maxDistanceBlocks", 64.0D, 1.0D, 256.0D);

        BUILDER.pop();

        BUILDER.comment("Right-click placement: glow_goop in hand places a Glow Goop deposit (re-skinned twilightforest:firefly).")
                .push("placement");

        PLACEMENT_ENABLED = BUILDER
                .comment("If true, right-clicking a block while holding naturalist:glow_goop places a Glow Goop deposit",
                        "instead of triggering Naturalist's default glow_goop block placement.")
                .define("enabled", true);

        BUILDER.pop();

        BUILDER.comment("Firefly bush behavior: night-time random ejection + night hide gating.")
                .push("bush");

        NIGHT_EJECTION_ENABLED = BUILDER
                .comment("If true, firefly bushes randomly eject their hiding firefly during the night.")
                .define("nightEjectionEnabled", true);

        NIGHT_EJECTION_CHANCE = BUILDER
                .comment("Per-random-tick chance during night that a firefly bush ejects its firefly and reverts to the source plant.",
                        "Random ticks fire roughly once per ~5-30 seconds per block depending on randomTickSpeed.")
                .defineInRange("nightEjectionChance", 0.85D, 0.0D, 1.0D);

        NIGHT_STAY_CHANCE = BUILDER
                .comment("Per-random-tick chance the firefly decides to stay in the bush for this tick rather than ejecting,",
                        "even when the night ejection chance would otherwise succeed. Bee-hive style — fireflies sometimes",
                        "just stay home for the night.")
                .defineInRange("nightStayChance", 0.02D, 0.0D, 1.0D);

        NIGHT_HIDE_CHANCE = BUILDER
                .comment("Chance a Naturalist firefly will even attempt to hide during the night.",
                        "During day this gate is bypassed (always allowed; standard sun-burn behavior).")
                .defineInRange("nightHideChance", 0.05D, 0.0D, 1.0D);

        BUILDER.pop();

        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    /** True while the firefly bridge is switched on. Fail-open: true until the config has loaded. Never read at construction. */
    public static boolean bridgeEnabled() {
        return BridgeFlags.isOn(SPEC, MASTER_ENABLED);
    }

    /** Same, for code that runs on the client: reads the server's value on a dedicated or LAN server, the local file otherwise. */
    public static boolean bridgeEnabledMirrored() {
        return BridgeFlags.isOnMirrored(FILE, SPEC, MASTER_ENABLED);
    }
}
