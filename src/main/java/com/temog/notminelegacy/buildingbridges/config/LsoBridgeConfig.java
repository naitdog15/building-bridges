package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for the Legendary Survival Overhaul (LSO) primary bridge.
 * Stored in {@code config/buildingbridges/legendarysurvivaloverhaul-advisories.toml}.
 * Registered in {@link com.temog.notminelegacy.buildingbridges.BuildingBridges}.
 *
 * <p>This bridge is the PRIMARY vehicle for the "Legendary Survival Lite" work: the modpack
 * ships the official LSO jar (modId {@code legendarysurvivaloverhaul}) plus this bridge as the
 * primary vehicle. The source fork ({@code legendarysurvivallite}, also modId
 * {@code legendarysurvivaloverhaul}) is SECONDARY, kept behaviourally in sync so either can ship
 * if permission permits. See
 * {@link com.temog.notminelegacy.buildingbridges.compat.lso.LsoBridge},
 * {@link com.temog.notminelegacy.buildingbridges.compat.lso.LsoIntegration} and
 * {@code buildingbridges-lso-bridge.md} for the full picture. Sections: {@code advisories}
 * (presence-detection warnings, WS-A), {@code sereneseasons} (coverage audit, WS-B),
 * {@code performance} (temperature-scan mitigations, WS-C), {@code client} (low-hydration blur
 * under shader packs, WS-D), {@code gamerules} (vanilla-gamerule overwrite opt-out, WS-D),
 * {@code lsoconfig} (repairs to LSO's OWN config declarations — read at mixin time through
 * {@link com.temog.notminelegacy.buildingbridges.compat.lso.LsoEarlyConfig}, NOT through this spec;
 * see that section's comment).
 */
public final class LsoBridgeConfig {
    private LsoBridgeConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ADVISORIES_ENABLED;

    // --- sereneseasons ---
    public static final ForgeConfigSpec.BooleanValue SS_COVERAGE_AUDIT;

    // --- performance ---
    public static final ForgeConfigSpec.BooleanValue PERF_BLOCK_SCAN_CACHE;
    public static final ForgeConfigSpec.BooleanValue PERF_BLOCK_SCAN_PRE_REJECT;
    public static final ForgeConfigSpec.BooleanValue PERF_TICK_STAGGERING;

    // --- client ---
    public static final ForgeConfigSpec.BooleanValue CLIENT_LOW_HYDRATION_BLUR_WITH_SHADERS;

    // --- gamerules ---
    public static final ForgeConfigSpec.BooleanValue GAMERULE_MANAGE_NATURAL_REGENERATION;

    // --- lsoconfig ---
    // DECLARATION-ONLY (see the section comment in the static block below). Nothing in the bridge
    // calls .get() on these four: they gate mixins that run while LSO's own Config class is
    // initialising, which is BEFORE this spec is loaded, so a .get() there throws
    // IllegalStateException and takes startup down. LsoEarlyConfig re-reads the same toml directly
    // with NightConfig instead. They are declared here purely so the file GENERATES with proper
    // comments and defaults — one file, two readers, not two sources of truth. Do not
    // "deduplicate" this by deleting either side.
    public static final ForgeConfigSpec.BooleanValue LSOCONFIG_FIX_IN_WATER_DISTANCE_KEY;
    public static final ForgeConfigSpec.BooleanValue LSOCONFIG_OVERRIDE_PERFORMANCE_DEFAULTS;
    public static final ForgeConfigSpec.BooleanValue LSOCONFIG_FIX_INVALID_LIST_DEFAULTS;
    public static final ForgeConfigSpec.BooleanValue LSOCONFIG_RELAX_IDENTIFIER_VALIDATORS;

    static {
        BUILDER.comment("Legendary Survival Overhaul (LSO) bridge — the modpack's PRIMARY LSO vehicle.",
                "This section: startup advisories only — logging, no gameplay behavior.")
                .push("advisories");

        ADVISORIES_ENABLED = BUILDER
                .comment("Log startup advisories about mods known to conflict with Legendary Survival Overhaul.",
                        "toughasnails / firstaid (duplicate temperature+thirst / limb-damage systems) log as ERROR.",
                        "Sinytra Connector (bridged-Fabric capability-conflict risk) logs as WARN.",
                        "Disabling this only silences the messages — it never changes any behavior.")
                .define("enabled", true);

        BUILDER.pop();

        BUILDER.comment("Serene Seasons integration diagnostics (WS-B).",
                "Log-only — never changes gameplay.")
                .push("sereneseasons");

        // Requires a restart (or /reload, per the server-start + /reload hook it's spec'd
        // against) to take effect — this is evaluated once when dimensions/biomes/tags are
        // available, not read on every temperature tick, so a live config-file edit alone
        // does not retrigger it.
        SS_COVERAGE_AUDIT = BUILDER
                .comment("On server start (and /reload), with LSO and Serene Seasons both loaded, log a",
                        "startup report of dimensions/biomes Serene Seasons does not cover (uncovered",
                        "biomes silently fall back to a uniform \"default season\"). Log-only, no gameplay change.",
                        "Requires a server start or /reload to re-evaluate — not rebaked on a bare config-file edit.")
                .define("coverageAudit", true);

        BUILDER.pop();

        BUILDER.comment("Performance mitigations for LSO's temperature scan (WS-C).",
                "Behaviour-preserving by construction — see buildingbridges-lso-bridge.md / BRIDGE_PLAN.md for the reasoning.")
                .push("performance");

        // Common config is NOT rebaked on file reload — toggling this needs a restart. The
        // cache itself is also invalidated on datapack reload (a separate, always-on code
        // path), independent of this toggle.
        PERF_BLOCK_SCAN_CACHE = BUILDER
                .comment("Cache per-Block temperature data (identity-keyed) instead of re-resolving a",
                        "ResourceLocation registry key on every BFS-visited block. Invalidated on datapack",
                        "reload. Requires a restart to take effect.")
                .define("blockScanCache", true);

        // Requires a restart to take effect (read once to decide whether the pre-rejection
        // branch is compiled into the scan path).
        PERF_BLOCK_SCAN_PRE_REJECT = BUILDER
                .comment("Cheaply reject the whole block-influence BFS scan up front when nothing in range",
                        "can possibly contribute (no temperature-bearing block in the candidate area).",
                        "OFF BY DEFAULT and opt-in: LSO's own BFS reuses one cumulative offset vector across",
                        "its nested direction loops, so when a spread point's origin direction skips half of",
                        "an axis pair the residue does not cancel and a single step can land several blocks",
                        "away on one axis while being charged for one. The scan's true reach is therefore not",
                        "bounded by the influence distance, and no cheap area test can prove a source is absent.",
                        "Enabling this trades a small chance of missing a real heat/cold source for the saved scan.",
                        "Requires a restart to take effect.")
                .define("blockScanPreReject", false);

        // Requires a restart to take effect (the per-player offset is derived once).
        PERF_TICK_STAGGERING = BUILDER
                .comment("Stagger TemperatureCapability#tickUpdate's expensive branch across players",
                        "(deterministic per-player offset) instead of every player landing it on the same",
                        "absolute tick. Behaviour-neutral in aggregate — smooths the spike, changes no result.",
                        "Requires a restart to take effect.")
                .define("tickStaggering", true);

        BUILDER.pop();

        BUILDER.comment("Client-only rendering behavior for LSO's low-hydration blur (WS-D).")
                .push("client");

        // Requires a restart to take effect — the shader-pack detector installs its poll hook
        // once during client setup.
        CLIENT_LOW_HYDRATION_BLUR_WITH_SHADERS = BUILDER
                .comment("Whether LSO's low-hydration screen blur is allowed to activate while an Oculus/Iris",
                        "shader pack is in use. Default false = SUPPRESSED under shaders (the blur's reflective",
                        "PostChain hijack breaks under shader packs); true restores LSO's default behavior.",
                        "Requires a restart to take effect.")
                .define("lowHydrationBlurWithShaders", false);

        BUILDER.pop();

        BUILDER.comment("Whether LSO is allowed to manage vanilla gamerules (WS-D).")
                .push("gamerules");

        // LSO writes the rule only from its LevelEvent.Load handler, so a changed value here
        // cannot take effect until the next level load — reload the world or restart the server.
        GAMERULE_MANAGE_NATURAL_REGENERATION = BUILDER
                .comment("Whether Legendary Survival Overhaul may keep OVERWRITING the vanilla naturalRegeneration",
                        "gamerule on every level load. LSO writes its own \"Natural Regeneration Enabled\" setting",
                        "(LSO default: false) into the gamerule, discarding whatever the world or the server owner",
                        "set — it does not merely force regeneration on.",
                        "Default true = LSO's unmodified behavior. False = LSO never touches the gamerule at all,",
                        "leaving it to /gamerule, the world's own value and any other mod managing it; LSO's",
                        "\"Natural Regeneration Enabled\" setting then does nothing.",
                        "Requires a world reload / server restart to take effect.")
                .define("manageNaturalRegenerationGamerule", true);

        BUILDER.pop();

        BUILDER.comment("Repairs applied to Legendary Survival Overhaul's OWN config declarations (WS-E).",
                "HOW THESE ARE READ — this is not the usual arrangement, do not \"fix\" it:",
                "the mixins that apply these fire while LSO's Config class is initialising, which happens",
                "BEFORE BuildingBridges' config is loaded (mods.toml orders BuildingBridges after LSO), and",
                "a ForgeConfigSpec value read before its config loads throws. The four keys below are",
                "therefore read by LsoEarlyConfig, which parses THIS SAME FILE directly with NightConfig.",
                "They are declared here only so the file generates with these comments and defaults.",
                "Consequence: on a FIRST launch this file does not exist yet, so the defaults apply and an",
                "edited value only takes effect from the NEXT launch. Every key here is restart-only.",
                "NOTE these four DEVIATE from this file's usual \"defaults preserve LSO's behavior\" rule:",
                "all four default true because they repair genuine upstream bugs.")
                .push("lsoconfig");

        // Restart-only: LSO's Config spec is built exactly once, during LSO's mod construction.
        LSOCONFIG_FIX_IN_WATER_DISTANCE_KEY = BUILDER
                .comment("Repair an upstream key collision. LSO declares two DIFFERENT fields under the same",
                        "config path \"Temperature Influence Outside Distance Multiplier\" — the in-water",
                        "multiplier and the outside multiplier — so the in-water field is unreachable and",
                        "silently reads the outside value. True renames the in-water declaration to its intended",
                        "\"Temperature Influence In Water Distance Multiplier\" key, restoring its own 0.25 default.",
                        "CHANGES GAMEPLAY: underwater heat/cold reach halves (0.5 -> 0.25 of the maximum",
                        "distance) on any config that had been riding the merged key.",
                        "Expect Forge to correct and rewrite an existing LSO config once, adding the new key.",
                        "Requires a restart to take effect.")
                .define("fixInWaterDistanceKey", true);

        // Restart-only, and it only ever changes DEFAULTS — never an existing file's values.
        LSOCONFIG_OVERRIDE_PERFORMANCE_DEFAULTS = BUILDER
                .comment("Replace four of LSO's shipped defaults with cheaper values:",
                        "  Temperature Influence Maximum Distance  20 -> 8",
                        "  Temperature Tick Time                   20 -> 60",
                        "  Routine Packet Sync                     30 -> 120",
                        "  Wetness Tick Timer                      10 -> 30",
                        "DEFAULTS ONLY. An LSO config file that already exists keeps whatever values it holds,",
                        "so this affects newly generated configs (and any of these keys added fresh). Set false",
                        "to leave LSO's own defaults alone.",
                        "Requires a restart to take effect.")
                .define("overridePerformanceDefaults", true);

        // Restart-only. Pure crash/hang prevention — no gameplay change with those mods absent.
        LSOCONFIG_FIX_INVALID_LIST_DEFAULTS = BUILDER
                .comment("Strip ids belonging to OPTIONAL mods out of three of LSO's shipped list defaults:",
                        "\"Wetness Immunity Mounts\" (Alex's Caves / Immersive Machinery entities) and the two",
                        "effect lists \"Passive Limb Regeneration On Effects\" / \"First Aid Supplies Boosted On",
                        "Effects\" (farmersdelight:comfort). LSO validates those defaults against the LIVE",
                        "registries, so with the referenced mods absent the default can never pass LSO's own",
                        "validator and Forge rewrites then re-reads the file in a loop. Vanilla entries are kept.",
                        "If you do have those mods and want the entries, add them back to LSO's config by hand.",
                        "Requires a restart to take effect.")
                .define("fixInvalidListDefaults", true);

        // Restart-only. Broader than the key above: it also covers ids the user typed themselves.
        LSOCONFIG_RELAX_IDENTIFIER_VALIDATORS = BUILDER
                .comment("Loosen LSO's own entity/effect id validators from \"must be present in the live",
                        "registry\" to \"must be a syntactically valid resource location\". Without this, an id",
                        "for a mod that is not currently installed is rejected and rewritten out on every",
                        "launch — the same rewrite loop as the key above, but for hand-authored entries rather",
                        "than LSO's shipped defaults. Consumers already skip ids that do not resolve.",
                        "Requires a restart to take effect.")
                .define("relaxIdentifierValidators", true);

        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}
