package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for the Alex's Mobs x Deeper and Darker skreecher limiter bridge, the
 * spawn framework's first shipped consumer (SPEC section 4): natural {@code alexsmobs:skreecher}
 * spawning is confined to the Deeper and Darker Otherside and removed from the overworld deep
 * dark, while every non-natural spawn path (egg, spawner, {@code /summon}, dispenser) and warden
 * summoning are left untouched. The actual rule lives entirely in one data file, {@code
 * data/buildingbridges/spawn/skreecher_otherside_lock.json} (BP-6); this class only exposes the
 * toggles that bridge is allowed to read.
 * Stored in {@code config/buildingbridges/alex-mobs-&-deeper-and-darker-skreecher.toml} -- slug
 * order is alphabetical ({@code alex-mobs} &lt; {@code deeper-and-darker}), per SPEC section 3.8's
 * filename convention.
 * Registered in {@link com.temog.notminelegacy.buildingbridges.BuildingBridges} (BP-7).
 *
 * <p><b>Inert regardless of these values unless BOTH {@code alexsmobs} and {@code deeperdarker}
 * are loaded.</b> That gate lives in the spec file's {@code require_mods}, not here -- this class
 * defines no {@code ModList.isLoaded} check of its own, matching the framework's double-sided
 * gating mandate (a spec whose mod set is not fully loaded is discarded at load time regardless
 * of what any toggle below says).
 *
 * <p>Defines no cross-field invariant, so -- like {@link CrowConfig}, {@link BearConfig} and
 * {@link FireflyConfig} before it, and unlike {@link VultureConfig} / {@link FlyConfig} -- it
 * carries no {@code validate()} / {@code onConfigLoad(ModConfigEvent)} pair. The house rule is
 * "only add a {@code ModConfigEvent} listener when there is an actual cross-field invariant to
 * enforce"; the four toggles below are independent switches, not a system with an inconsistent
 * state to catch. Do not add a listener speculatively -- {@link VultureConfig} and {@link
 * FlyConfig}'s own javadoc both record that calling into a {@code ForgeConfigSpec} value before
 * Forge has finished loading it throws {@code IllegalStateException: Cannot get config value
 * before config is loaded} and fails mod loading outright; the only way to be safe from that trap
 * here is to never read a value in this class's static initializer at all, which is exactly what
 * it does.
 */
public final class SkreecherBridgeConfig {

    private SkreecherBridgeConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.BooleanValue APPLY_DECLARATIVE_REMOVAL;
    public static final ForgeConfigSpec.BooleanValue APPLY_RUNTIME_LOCK;
    public static final ForgeConfigSpec.BooleanValue ADD_OVERCAST_COLUMNS_SPAWN;

    static {
        BUILDER.comment("Alex's Mobs x Deeper and Darker skreecher limiter bridge (SPEC section 3.8.2 / 4).")
                .push("skreecher");

        ENABLED = BUILDER
                .comment("Master toggle for the Skreecher limiter bridge. Inert regardless unless BOTH",
                        "alexsmobs and deeperdarker are loaded.")
                .define("enabled", true);

        APPLY_DECLARATIVE_REMOVAL = BUILDER
                .comment("Remove alexsmobs:skreecher from the biome spawn list of every biome outside the",
                        "Otherside (in practice: minecraft:deep_dark). This is the half other mods and tools",
                        "can see via /data and Jade. Requires a world reload to change.")
                .define("applyDeclarativeRemoval", true);

        APPLY_RUNTIME_LOCK = BUILDER
                .comment("Enforce the dimension lock at runtime for NATURAL and CHUNK_GENERATION spawns.",
                        "This is the authoritative backstop and is hot-reloadable.")
                .define("applyRuntimeLock", true);

        ADD_OVERCAST_COLUMNS_SPAWN = BUILDER
                .comment("Add a skreecher spawn entry to deeperdarker:overcast_columns -- the one Otherside biome",
                        "Deeper and Darker deliberately leaves out of the Alex's Mobs warden-eligibility biome tag,",
                        "and which ships with zero native monster spawns. Default false -- see SPEC section 4.4.",
                        "NOTE: enabling this adds the entry but will not actually produce spawns, because this",
                        "biome's floor is gloomy_sculk and Alex's Mobs requires vanilla sculk underfoot.")
                .define("addOvercastColumnsSpawn", false);

        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}
