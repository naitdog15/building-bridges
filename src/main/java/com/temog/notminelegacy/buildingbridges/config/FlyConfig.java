package com.temog.notminelegacy.buildingbridges.config;

import com.mojang.logging.LogUtils;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.event.config.ModConfigEvent;

import org.slf4j.Logger;

/**
 * Config for the corpse-fly bridge (Alex's Mobs {@code alexsmobs:fly} spawning/scattering near
 * whatremains {@code CorpseEntity} corpses), added by BuildingBridges as part of LB-06. Stored in
 * {@code config/buildingbridges/alex-mobs-&-what-remains-corpse-flies.toml}.
 *
 * <p>{@code WhatRemainsFlyCorpseEvents} reads these values directly via {@code FIELD.get()} at
 * each use site — the same no-cache pattern {@link VultureConfig}, {@link BearConfig} and
 * {@link FireflyConfig} already use — there are no baked/cached fields here.
 *
 * <p><b>Ownership split (mirrors {@link VultureConfig}'s own javadoc reasoning exactly).</b> Every
 * knob in this class is a BRIDGE-BEHAVIOUR knob — it governs what the fly itself does (whether it
 * ever spawns, how eagerly, how many, how far away, how it reacts to a landing vulture) — so it
 * lives here in BuildingBridges' config, next to the goal classes that are the only things that
 * ever read it. {@code WhatRemainsConfig.flyDecayBonusPerFly} deliberately stays where it is and
 * is NOT duplicated or moved here: it describes what a landed fly does <i>to the corpse</i> (an
 * extra decay-speed multiplier), a whatremains-owned effect that ticks independently of anything
 * in this class, exactly the same category distinction {@link VultureConfig}'s javadoc draws
 * between its own bird-behaviour knobs and {@code WhatRemainsConfig}'s corpse-effect knobs.
 *
 * <p><b>FRESH / SKELETAL / COLLAPSE deliberately have NO config key</b> and stay hardcoded at
 * {@code 0.0} in {@code WhatRemainsFlyCorpseEvents#baseSpawnChance}. This is not an oversight —
 * {@code CorpseFlyAccessibility#isAccessible} already rejects a corpse in any of those three
 * stages upstream, before {@code baseSpawnChance} is ever consulted, so a configurable non-zero
 * value at one of those stages could never actually fire and would only mislead a user editing
 * the TOML into thinking it does something. Exposing a key here would contradict that gate rather
 * than complement it.
 *
 * <p><b>{@code spawnChanceMidDecay} and {@code spawnChanceLateDecay} are now two independent
 * keys.</b> Before LB-06 both stages shared one hardcoded {@code 0.18} value; splitting them is
 * what makes the per-stage spawn curve genuinely reshapeable, which is the point of exposing a
 * "full" config surface for this feature at all (see the scope note below for what "full" does
 * and does not mean here).
 *
 * <p><b>R2-9 SCOPE NOTE — this config covers the SPAWN surface plus the vulture-landing scatter
 * ONLY.</b> {@code AMFlyCorpseAttractionGoal}'s attraction-range/hover/leash/retarget/landing
 * constants and {@code AMFlyCorpseFleeGoal}'s trigger-radius/safe-distance constants remain
 * hardcoded and are deliberately OUT OF SCOPE for LB-06 — the user's own framing when choosing
 * "full config" was the spawn surface ("reduce fly spawning ... make the value configurable",
 * "per-stage chances, cap, check interval, crowd multiplier, spawn radius"), not every numeric
 * constant touching a fly anywhere in the codebase. Recording that here so a future reader sees
 * the omission as a deliberate scope boundary rather than something left unfinished.
 */
public final class FlyConfig {

    private FlyConfig() {}

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    // ── Whole-bridge master switch (config UI) ───────────────────────────────

    /**
     * Whole-bridge master switch, edited from the in-game config menu. When false the bridge does
     * nothing: no flies are spawned near corpses, the vulture-landing scatter never fires, and the
     * corpse attraction and flee goals never run. Read at use time through {@link #bridgeEnabled()}.
     * The per-feature keys below are never written by it, so turning it back on restores them.
     */
    public static final ForgeConfigSpec.BooleanValue MASTER_ENABLED;

    // ── Master gate ───────────────────────────────────────────────────────────

    /**
     * Whether corpse-attracted flies are allowed to SPAWN at all — gates fly-minting only (the
     * per-stage spawn roll and the crowd-join reinforcement roll below). Flies already present
     * near a corpse for unrelated reasons (a native AM spawn, a player-summoned one) are
     * unaffected.
     *
     * <p><b>Finding 4 correction — this does NOT also gate the vulture-landing scatter further
     * down this class.</b> An earlier version of this javadoc claimed it did; it does not, and the
     * corrected behaviour below is the intended one, not a bug to fix. Spawning ("mint a new fly")
     * and the scatter ("startle a fly that already exists") are a different thing about a
     * different population, each with its own independent toggle —
     * {@link #VULTURE_LANDING_SCATTER_ENABLED} is the scatter's own gate and is the only switch
     * {@code VultureLandingScatter} consults. Setting this field false still lets an already-
     * spawned fly flee a landing vulture, by design. <b>Do not "fix" this by chaining the two
     * gates together</b> (e.g. having the scatter also check this field) — that would remove a
     * degree of control the two independent toggles deliberately provide. true = default.
     */
    public static final ForgeConfigSpec.BooleanValue ENABLE_FLY_CORPSE_SPAWNING;

    // ── Spawn chance ──────────────────────────────────────────────────────────
    // Per-decay-stage base chance (before the environment multiplier below) that a fresh fly
    // spawn roll succeeds on a given SPAWN_CHECK_INTERVAL_TICKS check -- see
    // WhatRemainsFlyCorpseEvents#baseSpawnChance. FRESH/SKELETAL/COLLAPSE have no key -- see this
    // class's javadoc for why a configurable value there would contradict CorpseFlyAccessibility.

    /**
     * Base spawn-roll chance per check while a corpse is in {@code EARLY_DECAY}. Halved from the
     * pre-LB-06 default of {@code 0.05} — LB-06's user-requested reduction (D1) was "roughly half"
     * across every stage, not just the mid/late peak. 0.02 = default.
     */
    public static final ForgeConfigSpec.DoubleValue SPAWN_CHANCE_EARLY_DECAY;

    /**
     * Base spawn-roll chance per check while a corpse is in {@code MID_DECAY}. Previously shared
     * one hardcoded value ({@code 0.18}) with {@link #SPAWN_CHANCE_LATE_DECAY} — now an
     * independent key (see this class's javadoc) — and halved to LB-06's requested reduction.
     * 0.08 = default.
     */
    public static final ForgeConfigSpec.DoubleValue SPAWN_CHANCE_MID_DECAY;

    /**
     * Base spawn-roll chance per check while a corpse is in {@code LATE_DECAY}. Previously shared
     * one hardcoded value ({@code 0.18}) with {@link #SPAWN_CHANCE_MID_DECAY} — now an
     * independent key (see this class's javadoc) — and halved to LB-06's requested reduction.
     * Defaulted equal to {@code spawnChanceMidDecay} for now since the user asked for a shared
     * reduction, not a reshaped curve — the two keys existing independently is what makes a future
     * reshape possible without further code changes. 0.08 = default.
     */
    public static final ForgeConfigSpec.DoubleValue SPAWN_CHANCE_LATE_DECAY;

    /**
     * Base spawn-roll chance per check while a corpse is in {@code ADVANCED_DECAY} (the renamed
     * old SKELETAL stage — still has real flesh remnants, past the peak carrion-fly window).
     * Halved from the pre-LB-06 default of {@code 0.02}. 0.01 = default.
     */
    public static final ForgeConfigSpec.DoubleValue SPAWN_CHANCE_ADVANCED_DECAY;

    // ── Spawn limits ──────────────────────────────────────────────────────────

    /**
     * Hard cap on flies counted within {@link #SPAWN_COUNT_RADIUS} of a corpse before spawning
     * stops entirely for that corpse — a presence cap, not a per-check chance. Reduced from the
     * pre-LB-06 default of {@code 6} per D1's "roughly half" spawn reduction. 4 = default.
     */
    public static final ForgeConfigSpec.IntValue MAX_FLIES_PER_CORPSE;

    /**
     * Ticks between spawn-roll checks for a given corpse (each corpse's own check is spread across
     * the interval by its entity id — see {@code WhatRemainsFlyCorpseEvents#onServerTick} — not a
     * single shared clock every tracked corpse fires on at once). 100 = default (5 s).
     *
     * <p><b>Minimum is 1, never 0 — this is load-bearing, not a cosmetic floor.</b> This value is
     * consumed inside {@code Math.floorMod(tickCounter + corpse.getId(), spawnCheckIntervalTicks)}
     * on the server tick path; {@code Math.floorMod} with a zero divisor throws
     * {@code ArithmeticException}, which would crash the server tick loop for as long as any
     * corpse remained tracked. {@code defineInRange}'s floor of {@code 1} below exists specifically
     * to prevent that, not merely to keep the interval "reasonable."
     */
    public static final ForgeConfigSpec.IntValue SPAWN_CHECK_INTERVAL_TICKS;

    /**
     * How many times the seed spawn chance the "crowd join" chance is, once
     * {@code CorpseEntity#hasAttractedFlyCrowd()} latches — reinforcements arrive faster than the
     * first scout did. Reduced from the pre-LB-06 default of {@code 2.5} to the user's explicit
     * number (D2) — a smaller multiplier means a called-in crowd still fills in noticeably slower
     * than before, in proportion with the lower base rates above. 1.75 = default.
     */
    public static final ForgeConfigSpec.DoubleValue CROWD_JOIN_MULTIPLIER;

    // ── Spawn placement ───────────────────────────────────────────────────────
    // Where a newly spawned fly actually appears relative to the corpse, and the radius used to
    // count existing flies against MAX_FLIES_PER_CORPSE.

    /**
     * Radius (blocks) around a corpse within which existing flies are counted against
     * {@link #MAX_FLIES_PER_CORPSE}. 6.0 = default.
     */
    public static final ForgeConfigSpec.DoubleValue SPAWN_COUNT_RADIUS;

    /**
     * Minimum distance (blocks) from the corpse a newly spawned fly may appear. Floors the
     * placement annulus so a fly is never conjured directly on top of the corpse itself.
     * 1.5 = default.
     */
    public static final ForgeConfigSpec.DoubleValue MIN_SPAWN_DISTANCE;

    /**
     * Absolute ceiling (blocks) on how far from the corpse a newly spawned fly may appear, even at
     * the widest {@code spawnRangeFraction * attractionRange} the current decay stage allows —
     * keeps a spawned fly reading as "near this specific body" rather than "somewhere vaguely in
     * the area." <b>Must be at least {@link #MIN_SPAWN_DISTANCE}</b>, or the placement annulus
     * this and {@code minSpawnDistance} describe is inverted/empty; a violating configuration is
     * clamped (never crashed) by {@link #validate()} — read the runtime-safe value via
     * {@link #getEffectiveMaxSpawnDistance()} rather than calling {@code .get()} on this field
     * directly. 7.0 = default.
     */
    public static final ForgeConfigSpec.DoubleValue MAX_SPAWN_DISTANCE;

    /**
     * Fraction of the current decay stage's {@code AMFlyCorpseAttractionGoal#attractionRange} used
     * as the placement annulus's outer edge (before the {@link #MAX_SPAWN_DISTANCE} ceiling is
     * applied) — a freshly-spawned fly always lands within its own catchment range and immediately
     * has somewhere to go, scaled to how far this particular corpse can actually pull a fly in
     * from. 0.35 = default.
     */
    public static final ForgeConfigSpec.DoubleValue SPAWN_RANGE_FRACTION;

    // ── Environment multipliers ───────────────────────────────────────────────
    // Applied on top of the base per-stage chance for corpses in a style that's still technically
    // decaying but less appetizing than ordinary rot. Nether/frost/lava-char/ocean styles are
    // fully excluded upstream by CorpseFlyAccessibility#isAccessible and are never scaled here.

    /**
     * Spawn-chance multiplier for a corpse with a meaningfully present desert-sun scorch style —
     * sun-dried flesh is far less appealing to carrion flies than ordinary rot. 0.4 = default.
     */
    public static final ForgeConfigSpec.DoubleValue DESERT_SPAWN_MULTIPLIER;

    /**
     * Spawn-chance multiplier for a corpse with a meaningfully present calcify (cave-mineralizing)
     * level — less unappealing than the desert case, but still noticeably reduced versus ordinary
     * rot. 0.5 = default.
     */
    public static final ForgeConfigSpec.DoubleValue CAVE_SPAWN_MULTIPLIER;

    // ── Vulture-landing scatter (D4, LB-06 §4.3) ─────────────────────────────
    // A vulture landing to feed startles nearby corpse flies into a hard flee; they return and
    // re-land normally even with the vulture still perched, and each new landing re-triggers.
    // There is deliberately no landing suppression on the fly side -- see AMFlyCorpseAttractionGoal.

    /**
     * Whether a vulture landing (entering PERCHED) on a corpse scatters nearby corpse flies at
     * all. When false, flies never react to a landing vulture — they neither flee nor are in any
     * way prevented from continuing to approach/land normally. true = default.
     */
    public static final ForgeConfigSpec.BooleanValue VULTURE_LANDING_SCATTER_ENABLED;

    /**
     * Radius (blocks) around the corpse within which corpse-attracted flies are startled by a
     * vulture's landing. Deliberately close to {@link #SPAWN_COUNT_RADIUS} rather than the
     * vulture's own much larger circling-detection range — this only needs to cover flies already
     * engaged with (or about to land on) the same corpse, not every fly anywhere near the vulture's
     * long-range approach path. 8.0 = default.
     */
    public static final ForgeConfigSpec.DoubleValue VULTURE_LANDING_SCATTER_RADIUS;

    // ── Static initialiser ────────────────────────────────────────────────────

    static {
        BUILDER.comment("Whole-bridge master switch.").push("master");
        MASTER_ENABLED = BUILDER
                .comment("Master switch for the whole bridge. When off, no corpse flies spawn, a landing",
                        "vulture no longer scatters them, and flies stop being drawn to or fleeing from",
                        "corpses (they act like stock Alex's Mobs flies). Takes effect immediately.",
                        "true = default.")
                .define("enabled", true);
        BUILDER.pop();

        BUILDER.comment("Alex's Mobs corpse-fly + whatremains corpse-fly bridge settings (LB-06).")
                .push("fly");

        ENABLE_FLY_CORPSE_SPAWNING = BUILDER
                .comment("Gate for fly SPAWNING only -- when false, no new flies are minted near a",
                        "corpse; flies already present for unrelated reasons are unaffected. Does",
                        "NOT also gate the vulture-landing scatter below -- that startles flies that",
                        "already exist and is governed independently by its own",
                        "vultureLandingScatterEnabled toggle (see this field's javadoc, Finding 4).",
                        "true = default.")
                .define("enableFlyCorpseSpawning", true);

        // Spawn chance
        BUILDER.comment("Per-decay-stage base spawn-roll chance, before the environment",
                        "multiplier. FRESH/SKELETAL/COLLAPSE have no key here -- see this class's",
                        "javadoc for why a configurable value at those stages would contradict",
                        "CorpseFlyAccessibility, which already rejects them upstream.")
                .push("spawnChance");

        SPAWN_CHANCE_EARLY_DECAY = BUILDER
                .comment("Base spawn-roll chance per check during EARLY_DECAY. Halved from the",
                        "pre-LB-06 default of 0.05. 0.02 = default.")
                .defineInRange("spawnChanceEarlyDecay", 0.02, 0.0, 1.0);

        SPAWN_CHANCE_MID_DECAY = BUILDER
                .comment("Base spawn-roll chance per check during MID_DECAY. Was shared with",
                        "spawnChanceLateDecay as one hardcoded 0.18 value before LB-06; now an",
                        "independent key so the stage curve is genuinely reshapeable. Halved from",
                        "that prior shared default. 0.08 = default.")
                .defineInRange("spawnChanceMidDecay", 0.08, 0.0, 1.0);

        SPAWN_CHANCE_LATE_DECAY = BUILDER
                .comment("Base spawn-roll chance per check during LATE_DECAY. Was shared with",
                        "spawnChanceMidDecay as one hardcoded 0.18 value before LB-06; now an",
                        "independent key so the stage curve is genuinely reshapeable. Halved from",
                        "that prior shared default. 0.08 = default.")
                .defineInRange("spawnChanceLateDecay", 0.08, 0.0, 1.0);

        SPAWN_CHANCE_ADVANCED_DECAY = BUILDER
                .comment("Base spawn-roll chance per check during ADVANCED_DECAY (the renamed old",
                        "SKELETAL stage -- still has real flesh remnants, past the peak carrion-fly",
                        "window). Halved from the pre-LB-06 default of 0.02. 0.01 = default.")
                .defineInRange("spawnChanceAdvancedDecay", 0.01, 0.0, 1.0);

        BUILDER.pop();

        // Spawn limits
        BUILDER.comment("Caps and pacing on how many flies a corpse can attract and how often it",
                        "rolls to try.")
                .push("spawnLimits");

        MAX_FLIES_PER_CORPSE = BUILDER
                .comment("Hard cap on flies counted within spawnCountRadius of a corpse before",
                        "spawning stops entirely for that corpse. Reduced from the pre-LB-06",
                        "default of 6. 4 = default.")
                .defineInRange("maxFliesPerCorpse", 4, 0, 64);

        SPAWN_CHECK_INTERVAL_TICKS = BUILDER
                .comment("Ticks between spawn-roll checks for a given corpse (spread across the",
                        "interval by entity id, not a single shared clock every corpse fires on at",
                        "once). 100 = default (5 s).",
                        "",
                        "MINIMUM IS 1, NEVER 0 -- this value is consumed inside",
                        "Math.floorMod(tickCounter + corpse.getId(), spawnCheckIntervalTicks) on the",
                        "server tick path, and Math.floorMod with a zero divisor throws",
                        "ArithmeticException, crashing the server tick loop for as long as any",
                        "corpse remains tracked. The range floor below exists specifically to",
                        "prevent that, not merely to keep the interval reasonable.")
                .defineInRange("spawnCheckIntervalTicks", 100, 1, 1200);

        CROWD_JOIN_MULTIPLIER = BUILDER
                .comment("How many times the seed spawn chance the 'crowd join' chance is once a",
                        "corpse has attracted its first settled fly -- reinforcements arrive faster",
                        "than the first scout did. Reduced from the pre-LB-06 default of 2.5 to the",
                        "user's explicit interviewed number (D2). 1.75 = default.")
                .defineInRange("crowdJoinMultiplier", 1.75, 1.0, 10.0);

        BUILDER.pop();

        // Spawn placement
        BUILDER.comment("Where a newly spawned fly actually appears relative to the corpse.")
                .push("spawnPlacement");

        SPAWN_COUNT_RADIUS = BUILDER
                .comment("Radius (blocks) around a corpse within which existing flies are counted",
                        "against maxFliesPerCorpse. 6.0 = default.")
                .defineInRange("spawnCountRadius", 6.0, 1.0, 32.0);

        MIN_SPAWN_DISTANCE = BUILDER
                .comment("Minimum distance (blocks) from the corpse a newly spawned fly may",
                        "appear -- floors the placement annulus so a fly is never conjured directly",
                        "on top of the corpse. 1.5 = default.")
                .defineInRange("minSpawnDistance", 1.5, 0.5, 16.0);

        MAX_SPAWN_DISTANCE = BUILDER
                .comment("Absolute ceiling (blocks) on how far from the corpse a newly spawned fly",
                        "may appear, even at the widest spawnRangeFraction * attractionRange the",
                        "current decay stage allows. MUST be at least minSpawnDistance -- a",
                        "violating value is clamped at runtime (see",
                        "FlyConfig#getEffectiveMaxSpawnDistance()), never crashed. 7.0 = default.")
                .defineInRange("maxSpawnDistance", 7.0, 1.0, 32.0);

        SPAWN_RANGE_FRACTION = BUILDER
                .comment("Fraction of the current decay stage's attraction range used as the",
                        "placement annulus's outer edge (before the maxSpawnDistance ceiling",
                        "applies) -- a freshly spawned fly always lands within its own catchment.",
                        "0.35 = default.")
                .defineInRange("spawnRangeFraction", 0.35, 0.05, 1.0);

        BUILDER.pop();

        // Environment multipliers
        BUILDER.comment("Spawn-chance multipliers for decay styles that are still technically",
                        "decaying but less appetizing than ordinary rot. Nether/frost/lava-char/",
                        "ocean styles are fully excluded upstream by CorpseFlyAccessibility and are",
                        "never scaled here.")
                .push("environmentMultipliers");

        DESERT_SPAWN_MULTIPLIER = BUILDER
                .comment("Spawn-chance multiplier for a corpse with a meaningfully present",
                        "desert-sun scorch style -- sun-dried flesh is far less appealing to",
                        "carrion flies than ordinary rot. 0.4 = default.")
                .defineInRange("desertSpawnMultiplier", 0.4, 0.0, 1.0);

        CAVE_SPAWN_MULTIPLIER = BUILDER
                .comment("Spawn-chance multiplier for a corpse with a meaningfully present calcify",
                        "(cave-mineralizing) level -- less unappealing than the desert case, but",
                        "still noticeably reduced versus ordinary rot. 0.5 = default.")
                .defineInRange("caveSpawnMultiplier", 0.5, 0.0, 1.0);

        BUILDER.pop();

        // Vulture-landing scatter
        BUILDER.comment("D4: a vulture landing to feed startles nearby corpse flies into a hard",
                        "flee; they return and re-land normally even with the vulture still",
                        "perched, and each new landing re-triggers. Deliberately NO landing",
                        "suppression on the fly side -- see AMFlyCorpseAttractionGoal's javadoc.")
                .push("vultureLandingScatter");

        VULTURE_LANDING_SCATTER_ENABLED = BUILDER
                .comment("Whether a vulture landing (entering PERCHED) on a corpse scatters nearby",
                        "corpse flies at all. When false, flies never react to a landing vulture --",
                        "they neither flee nor are in any way prevented from continuing to",
                        "approach/land normally. true = default.")
                .define("vultureLandingScatterEnabled", true);

        VULTURE_LANDING_SCATTER_RADIUS = BUILDER
                .comment("Radius (blocks) around the corpse within which corpse-attracted flies are",
                        "startled by a vulture's landing. Deliberately close to spawnCountRadius",
                        "rather than the vulture's own much larger circling-detection range -- this",
                        "only needs to cover flies already engaged with (or about to land on) the",
                        "same corpse. 8.0 = default.")
                .defineInRange("vultureLandingScatterRadius", 8.0, 1.0, 32.0);

        BUILDER.pop();

        BUILDER.pop(); // fly
        SPEC = BUILDER.build();
    }

    /** True unless the whole-bridge master switch is off. Fail-open until the config has loaded. */
    public static boolean bridgeEnabled() {
        return BridgeFlags.isOn(SPEC, MASTER_ENABLED);
    }

    // ── Config invariants ─────────────────────────────────────────────────────

    /**
     * Enforces this config's one cross-field invariant, never throwing — a violating value is
     * logged as a WARN and clamped only in {@link #getEffectiveMaxSpawnDistance()}, since
     * {@code ForgeConfigSpec.ConfigValue} has no supported way to rewrite the backing config file
     * from within the mod (same approach as {@link VultureConfig#validate()}).
     *
     * <ul>
     *   <li>{@link #MAX_SPAWN_DISTANCE} must be at least {@link #MIN_SPAWN_DISTANCE} — otherwise
     *   the placement annulus {@code WhatRemainsFlyCorpseEvents#findSafeNearbyPosition} draws from
     *   is inverted (an empty or negative-width range), which would either throw when sampling a
     *   random distance in {@code [minSpawnDistance, maxSpawnDistance)} or silently misplace every
     *   spawned fly. See {@link #getEffectiveMaxSpawnDistance()}.
     * </ul>
     *
     * <p><b>Must not be called before the config has actually loaded</b> — every check here reads
     * a {@code ForgeConfigSpec.ConfigValue} via {@code .get()}, and Forge throws
     * {@code IllegalStateException: Cannot get config value before config is loaded} for any such
     * read that happens earlier. {@code VultureConfig.validate()} was once called eagerly from the
     * mod constructor and crashed {@code runClient} outright this exact way — use
     * {@link #onConfigLoad(ModConfigEvent)} rather than invoking this directly, and never call it
     * from registration-time code.
     */
    public static void validate() {
        double minDist = MIN_SPAWN_DISTANCE.get();
        double maxDist = MAX_SPAWN_DISTANCE.get();

        if (maxDist < minDist) {
            LOGGER.warn("[FlyConfig] maxSpawnDistance ({}) is smaller than minSpawnDistance ({}) "
                            + "-- the fly-spawn placement annulus would be inverted. Clamping the "
                            + "EFFECTIVE value to {} for this session (the on-disk config is left "
                            + "untouched) -- edit maxSpawnDistance above minSpawnDistance to silence "
                            + "this.",
                    maxDist, minDist, getEffectiveMaxSpawnDistance());
        }
    }

    /**
     * Mod-event-bus hook that runs {@link #validate()} at the only point it is legal to: once
     * Forge has actually loaded (or hot-reloaded) this spec.
     *
     * <p>Registered from {@code BuildingBridges}'s constructor as
     * {@code modEventBus.addListener(FlyConfig::onConfigLoad)}. Listening on the
     * {@link ModConfigEvent} PARENT type deliberately catches both
     * {@code ModConfigEvent.Loading} and {@code ModConfigEvent.Reloading}, so editing the TOML at
     * runtime re-runs the invariant warning instead of leaving a stale one from startup.
     *
     * <p>The spec identity check matters: this listener is on the mod bus, so it fires for
     * <em>every</em> config BuildingBridges registers (bears, cockroaches, fireflies, vultures,
     * this one, …), and without it we would re-validate — and re-log — on each of them.
     *
     * <p>Calling {@link #validate()} eagerly at registration time throws
     * {@code IllegalStateException: Cannot get config value before config is loaded} — see
     * {@link VultureConfig#onConfigLoad(ModConfigEvent)}'s javadoc, which records the exact same
     * lesson learned the hard way for that class. Do not move the call back to registration time.
     */
    public static void onConfigLoad(final ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC) {
            validate();
        }
    }

    /**
     * The maxSpawnDistance value actually safe to use at runtime — always at least
     * {@link #MIN_SPAWN_DISTANCE}, even when the user's config file violates that invariant.
     * Consumers must read the placement ceiling through this getter rather than calling
     * {@code MAX_SPAWN_DISTANCE.get()} directly.
     */
    public static double getEffectiveMaxSpawnDistance() {
        double minDist = MIN_SPAWN_DISTANCE.get();
        double maxDist = MAX_SPAWN_DISTANCE.get();
        return maxDist >= minDist ? maxDist : minDist;
    }
}
