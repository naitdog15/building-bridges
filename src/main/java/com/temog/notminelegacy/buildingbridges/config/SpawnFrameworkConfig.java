package com.temog.notminelegacy.buildingbridges.config;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/**
 * Forge COMMON config for BuildingBridges' own universal spawn framework
 * ({@link com.temog.notminelegacy.buildingbridges.spawn}) -- the data-driven system that reads
 * {@code data/buildingbridges/spawn/*.json} specs and edits/vetoes natural mob spawning.
 * Stored in {@code config/buildingbridges/spawn-framework.toml}.
 * Registered in {@link com.temog.notminelegacy.buildingbridges.BuildingBridges} (BP-7).
 *
 * <p>Mod-agnostic and always active (SPEC section 3.8), so the filename drops the usual
 * "-&amp;-" mod-slug pairing -- the same single-mod shape {@code legendarysurvivaloverhaul-
 * advisories.toml} already uses, not a two-mod bridge file like {@link CrowConfig}'s.
 *
 * <p>Every value here is read by the spawn framework itself (BP-1's {@code SpawnLoader}, BP-2's
 * {@code BuildingBridgesSpawnBiomeModifier} and BP-3's {@code SpawnGuardEvents}), never by this
 * class -- {@code disabledFeatures} is matched against each surviving spec's {@code feature}
 * string in {@code SpawnLoader.apply()}, and {@code runtimeGuardEnabled} folds into {@code
 * RuntimeIndex.armed} so a disabled guard costs the same one-volatile-read-and-branch as an
 * empty one (SPEC section 3.4.3). None of that reading happens here, and it must not: this class
 * only ever calls {@code define(...)} inside its static initializer (see below).
 *
 * <p>Defines no cross-field invariant, so -- like {@link CrowConfig}, {@link BearConfig} and
 * {@link FireflyConfig} before it, and unlike {@link VultureConfig} / {@link FlyConfig} -- it
 * carries no {@code validate()} / {@code onConfigLoad(ModConfigEvent)} pair. The house rule is
 * "only add a {@code ModConfigEvent} listener when there is an actual cross-field invariant to
 * enforce"; every value on this spec stands alone, so no listener is wired up for it. Do not add
 * one speculatively -- {@link VultureConfig} and {@link FlyConfig}'s own javadoc both record that
 * calling into a {@code ForgeConfigSpec} value before Forge has finished loading it throws
 * {@code IllegalStateException: Cannot get config value before config is loaded} and fails mod
 * loading outright; the only way to be safe from that trap here is to never read a value in this
 * class's static initializer at all, which is exactly what it does.
 */
public final class SpawnFrameworkConfig {

    private SpawnFrameworkConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.BooleanValue RUNTIME_GUARD_ENABLED;
    public static final ForgeConfigSpec.BooleanValue STARTUP_REPORT;
    public static final ForgeConfigSpec.BooleanValue WARN_ON_DECLARATIVE_DRIFT;
    public static final ForgeConfigSpec.BooleanValue VERBOSE_MODIFIER_LOGGING;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> DISABLED_FEATURES;

    static {
        BUILDER.comment("Whole-bridge switch for the universal spawn framework.").push("master");
        ENABLED = BUILDER
                .comment("Master switch for the whole bridge. When off, no spawn spec is loaded: the runtime guard",
                        "stays disarmed and no declarative spawn edit is registered. Takes effect on the next datapack",
                        "reload (runtime guard) or world reload (biome spawn edits already baked into the world).")
                .define("enabled", true);
        BUILDER.pop();

        BUILDER.comment("BuildingBridges universal spawn framework settings (SPEC section 3.8.1).",
                "Mod-agnostic -- these apply regardless of which optional mods are loaded.")
                .push("spawn_framework");

        RUNTIME_GUARD_ENABLED = BUILDER
                .comment("Master switch for the runtime spawn guard (lock/deny operations).",
                        "When false the guard never arms and costs one volatile read per spawn check.",
                        "Declarative operations (add/remove/weight/count/cost) are unaffected -- they are",
                        "baked into biome data at world load and cannot be toggled at runtime.")
                .define("runtimeGuardEnabled", true);

        STARTUP_REPORT = BUILDER
                .comment("Log a one-time INFO report at ServerStartedEvent: specs loaded, specs discarded by",
                        "require_mods, per-spec reload scope, and a read-back probe confirming each add/remove",
                        "actually won against other mods' biome modifiers.")
                .define("startupReport", true);

        WARN_ON_DECLARATIVE_DRIFT = BUILDER
                .comment("Log a WARN when a datapack /reload changes declarative rules, which cannot take effect",
                        "until the world is reloaded. Strongly recommended: without it the no-op is silent.")
                .define("warnOnDeclarativeDrift", true);

        VERBOSE_MODIFIER_LOGGING = BUILDER
                .comment("Per-spec DEBUG logging during biome-modifier application. Off by default: this runs",
                        "once per biome per phase and is noisy on a large biome registry.")
                .define("verboseModifierLogging", false);

        DISABLED_FEATURES = BUILDER
                .comment("\"feature\" ids to force-disable without editing their JSON files. Useful for bisecting",
                        "a spawn problem in a live pack.")
                .defineListAllowEmpty("disabledFeatures", List.of(),
                        value -> value instanceof String string && !string.isEmpty());

        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    /** True when the whole bridge is on. Fail-open before the config has loaded. */
    public static boolean bridgeEnabled() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }
}
