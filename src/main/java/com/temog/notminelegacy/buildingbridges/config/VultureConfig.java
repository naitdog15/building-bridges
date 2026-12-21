package com.temog.notminelegacy.buildingbridges.config;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.event.config.ModConfigEvent;

import org.slf4j.Logger;

/**
 * Config for the Vulture Corpse AI bridge (Naturalist {@code naturalist:vulture} +
 * Alex's Mobs {@code alexsmobs:soul_vulture}), added by BuildingBridges.
 * Stored in {@code config/buildingbridges/alex-mobs-&-naturalist-vultures.toml}.
 *
 * <p>Both species share one state machine shape (circle the dying player, then the corpse;
 * descend; perch; feed; flush back into orbit rather than fleeing) but never share a goal
 * instance — see the Vulture Corpse AI plan (section 3) for the full architecture. This class
 * only defines the tunable surface; the goals themselves ({@code NaturalistVultureCorpseGoal},
 * {@code AMSoulVultureCorpseGoal}) read these values directly via {@code FIELD.get()}, the same
 * pattern {@link BearConfig} and {@link FireflyConfig} already use — there are no baked/cached
 * fields here.
 *
 * <p><b>Deliberately does NOT own every vulture-feeding knob.</b> This class keeps only BIRD
 * BEHAVIOUR — circling, flush radii, disturbance sensitivity, the Nether gate, cycle/descent
 * timing — because the goal
 * classes are the only things that ever read it. The knobs describing what feeding does <i>to the
 * corpse</i> (whether it may be fed on at all, the per-corpse feeder/food/gore caps, the food
 * consume/gore drop chances, the leash range for pruning a lease) instead live in
 * {@code com.temog.notminelegacy.whatremains.WhatRemainsConfig}, beside its existing
 * {@code flyDecayBonusPerFly}/{@code vultureDecayBonusPerVulture}. That split is not
 * cosmetic — {@code CorpseEntity} is whatremains' central class and loads whenever the module
 * loads, so it can never hard-import anything under {@code buildingbridges} (see CLAUDE.md's
 * module-dependency switchboard rule: whatremains may only optionally be depended ON by
 * BuildingBridges, never the reverse). {@code CorpseEntity#consumeCarrionFood}/
 * {@code #dropVultureGore} therefore read {@code WhatRemainsConfig} fields directly, and this
 * class's {@link #ENABLE_CORPSE_FEEDING} and {@link #CORPSE_DETECT_RANGE} are kept here
 * deliberately duplicated — this copy gates whether a bird ever attempts to approach/land at all,
 * while whatremains' copies gate what actually happens to the corpse once one does — the two
 * goal classes still read these two directly.
 */
public final class VultureConfig {

    private VultureConfig() {}

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    /**
     * Whole-bridge master switch (config UI). When false, every BB vulture goal declines to start
     * and stops at its next check, so vultures fall back to native Alex's Mobs / Naturalist
     * behaviour. Distinct from {@link #ENABLE_CORPSE_FEEDING}, which gates only the feeding attempt.
     * Read through {@link #bridgeEnabled()} at use time (never at construction).
     */
    public static final ForgeConfigSpec.BooleanValue MASTER_ENABLED;

    // ── Circling ──────────────────────────────────────────────────────────────
    // Governs how a vulture acquires a target (a dying player, then that player's corpse once
    // they die) and orbits it before ever attempting to land.

    /**
     * Player health (in half-hearts, vanilla HP scale) at or below which nearby vultures begin
     * circling that player. Mirrors Naturalist's own native low-health item-theft trigger
     * ({@code health <= 6}), so a dying player is circled by the same threshold that already
     * makes them a theft target — the two behaviours read as one coherent "vultures notice you're
     * dying" moment rather than two unrelated thresholds. 6.0 = 3 hearts (default).
     */
    public static final ForgeConfigSpec.DoubleValue CIRCLE_TRIGGER_HEALTH;

    /**
     * Blocks radius a vulture scans to find a circling target — a living low-health player, or a
     * corpse in {@code FRESH..ADVANCED_DECAY} ({@code CorpseVultureAccessibility#isCircleable}).
     * 100.0 = default — deliberately "very high" per the design intent: a vulture anywhere in the
     * loaded area should notice a dying player or a corpse and drift over, arriving as a lingering,
     * ominous presence rather than never noticing at all. Larger values let vultures notice targets
     * from further away, at a higher per-scan cost for the corpse acquisition sweep specifically —
     * see {@code NaturalistVultureCorpseGoal#ACQUIRE_SCAN_INTERVAL}'s javadoc, which was widened
     * alongside this default precisely because the acquisition AABB sweep (not the cheap nearest-
     * player lookup) scales with this value. The long-range approach itself is intentionally flown
     * at a slower speed than local orbit/descent flight for the same "linger, don't attract" reason
     * — see {@code NaturalistVultureCorpseGoal#LONG_APPROACH_SPEED}.
     *
     * <p><b>Must be at least the circling orbit's own geometric distance</b> (derived from
     * {@link #CIRCLE_RADIUS}/{@link #CIRCLE_ALTITUDE}), or both goal classes' per-tick
     * revalidation invalidates the instant a bird reaches its own orbit and it can never actually
     * circle — a violating config is clamped (never crashed) by {@link #validate()}. Read the
     * runtime-safe value via {@link #getEffectiveCorpseDetectRange()} rather than calling
     * {@code .get()} on this field directly.
     */
    public static final ForgeConfigSpec.DoubleValue CORPSE_DETECT_RANGE;

    /** Horizontal radius (in blocks) of the circling orbit around the target. 7.0 = default. */
    public static final ForgeConfigSpec.DoubleValue CIRCLE_RADIUS;

    /**
     * Height (in blocks) above the target the circling orbit is flown at. Kept well clear of
     * ground obstacles so the orbit itself never needs a path solve — the orbit point is driven
     * directly via {@code MoveControl.setWantedPosition}, not {@code navigation.moveTo}.
     * 8.0 = default.
     */
    public static final ForgeConfigSpec.DoubleValue CIRCLE_ALTITUDE;

    /**
     * Minimum full orbits a vulture must complete around its target before it will attempt to
     * descend and land. Purely cosmetic pacing — it exists so a vulture doesn't dive on the very
     * first tick it notices a target, which would read as instant rather than circling behaviour.
     * 2 = default. 0 = descend immediately once eligible.
     */
    public static final ForgeConfigSpec.IntValue MIN_CIRCLES_BEFORE_DESCENT;

    /**
     * Ticks a single descent attempt is given before it's abandoned and the vulture returns to
     * circling instead. {@code CorpseVultureAccessibility} is a coarse eligibility filter, not a
     * real path solve, so direct flight toward a corpse can occasionally snag on geometry —
     * this timeout is the stuck-recovery backstop (plan section 5). 200 = default (10 s).
     */
    public static final ForgeConfigSpec.IntValue DESCENT_TIMEOUT_TICKS;

    // ── Feeding ───────────────────────────────────────────────────────────────
    // What happens once a vulture has landed and perched on an eligible corpse.

    /**
     * The BIRD-SIDE half of the two deliberately separate feeding gates (plan section 9b; see also
     * {@code WhatRemainsConfig#enableVultureCorpseFeeding}'s own javadoc for the corpse-side half).
     * This switch governs whether a vulture ever ATTEMPTS the feeding behaviour at all — when
     * false, the state goals never call {@code reserveFeedingSlot}/{@code consumeCarrionFood}/
     * {@code dropVultureGore}, but vultures may still circle and land near a corpse (that pacing is
     * this same class's circling/flush settings, unaffected by this switch). The separate CORPSE-
     * SIDE gate, {@code WhatRemainsConfig.enableVultureCorpseFeeding}, governs what a feeding
     * attempt actually does TO THE CORPSE (lease grants, decay acceleration, consumption, gore) —
     * it is checked independently by {@code CorpseEntity} itself, so a bird can still attempt to
     * feed with only THIS switch on and get refused at every effect if the corpse-side switch is
     * off, and vice versa a bird with this switch off never even tries regardless of the corpse-side
     * switch. Turn off BOTH for a full disable. Consumption is additionally gated on the
     * {@code mobGriefing} gamerule at the point of use, since eating from a player's stored
     * inventory is griefing in practice — this switch does not replace that check. true = default.
     */
    public static final ForgeConfigSpec.BooleanValue ENABLE_CORPSE_FEEDING;

    /**
     * Ticks per completed feeding cycle while perched on an eligible corpse. Each completed cycle
     * lets the corpse itself (see {@code CorpseEntity#consumeCarrionFood}/{@code #dropVultureGore},
     * driven by {@code WhatRemainsConfig.vultureFoodConsumeChance}/{@code vultureGoreDropChance})
     * roll consumption and gore once, and always advances corpse decay for as long as the feeder
     * holds its reservation, regardless of either roll's outcome. 120 = default (6 s).
     */
    public static final ForgeConfigSpec.IntValue FEED_CYCLE_TICKS;

    // ── Beak feeding ──────────────────────────────────────────────────────────
    // How long a Naturalist vulture actually holds a real, visible food item in its beak before
    // swallowing it — read by BOTH NaturalistVultureCorpseGoal (perched, on-corpse eating, plan a)
    // and the separate NaturalistVultureBeakFeedGoal (carried-food landing after an interrupted
    // meal, plan c), so "how long does chewing take" is tuned in exactly one place regardless of
    // where the bird happens to be eating.

    /**
     * Ticks a vulture holds real, visible food in its beak (see {@code
     * NaturalistVultureCorpseGoal#beginBeakEating}/{@code NaturalistVultureBeakFeedGoal}) before
     * the item is actually consumed — deliberately "a small period of time," and deliberately FAR
     * below Naturalist's own native auto-eat threshold on {@code Vulture.aiStep()} (600 ticks/30s
     * to silently consume, with a 10% per-tick chance from 560 ticks to just play the eating sound
     * and particle burst without consuming). This feature works around that native timer entirely
     * by resetting its private {@code ticksSinceEaten} clock to 0 the instant it places (or
     * refreshes, every tick while airborne carrying food) a beak-food stack — see {@code
     * VultureTicksSinceEatenAccessor}'s javadoc for the full race this prevents. The 400 ceiling
     * below is a belt-and-braces margin comfortably under that native ~560-tick window, not the
     * primary defence, so even an unusually slow real-world path to a landing spot can never let
     * the two timers race. 60 = default (3s).
     */
    public static final ForgeConfigSpec.IntValue BEAK_FOOD_EAT_TICKS;

    // ── Flush ─────────────────────────────────────────────────────────────────
    // A vulture never flees a corpse — it flushes back into orbit when the player gets too close,
    // then resumes feeding once the player has cleared out for long enough.

    /**
     * Blocks radius around a corpse within which a nearby player flushes a feeding
     * {@code naturalist:vulture} back into its circling orbit. 6.0 = default. Naturalist vultures
     * are the more skittish of the two species, so this is intentionally larger than
     * {@link #SOUL_FLUSH_RADIUS}.
     */
    public static final ForgeConfigSpec.DoubleValue NAT_FLUSH_RADIUS;

    /**
     * Blocks radius around a corpse within which a nearby player flushes a feeding
     * {@code alexsmobs:soul_vulture} back into its circling orbit. 2.5 = default. Soul Vultures
     * are Nether undead and tolerate a much closer approach than the overworld species — they
     * answer an intruding player with a single corpse-defence swoop-bite instead of backing off
     * early (see {@link #SOUL_SWOOP_DAMAGE}).
     */
    public static final ForgeConfigSpec.DoubleValue SOUL_FLUSH_RADIUS;

    /**
     * Blocks a player must retreat beyond a corpse for feeding to be allowed to resume at all.
     * <b>Must always be strictly greater than both {@link #NAT_FLUSH_RADIUS} and
     * {@link #SOUL_FLUSH_RADIUS}</b> — otherwise a player standing just outside one flush radius
     * could still be standing inside this "still too close" zone, and feeding could never resume.
     * This invariant is enforced (and a violating config clamped, never crashed) by
     * {@link #validate()} — read the runtime-safe value via
     * {@link #getEffectiveClearAreaRadius()} rather than calling {@code .get()} on this field
     * directly. 12.0 = default.
     */
    public static final ForgeConfigSpec.DoubleValue CLEAR_AREA_RADIUS;

    /**
     * Consecutive ticks a player must remain outside {@link #getEffectiveClearAreaRadius()}
     * before flushed vultures are allowed to resume feeding on the corpse. 60 = default (3 s).
     */
    public static final ForgeConfigSpec.IntValue CLEAR_AREA_TICKS;

    // ── Disturbance ───────────────────────────────────────────────────────────
    // What counts as a nearby player actively DISTURBING a landed/feeding vulture, as opposed to
    // merely being present. Deliberately a richer signal than bare proximity (NAT_FLUSH_RADIUS/
    // SOUL_FLUSH_RADIUS above are just "how close is too close") -- see
    // NaturalistVultureCorpseGoal#updateDisturbanceTracking()'s javadoc for the full defect
    // history this replaces: a bare "moved a tiny amount and isn't crouching" test flushed a
    // landed bird on almost any player movement, including mouse-look-adjacent drift, a settling
    // slab edge, or a single knockback tick.

    /**
     * Minimum per-tick displacement (blocks) of the nearest player that counts as real locomotion
     * rather than drift/jitter — mouse-look does not move a player's position at all, but standing
     * on a settling slab edge, a brief knockback nudge, or floating-point noise in repeated
     * position reads can produce a small non-zero delta every tick. 0.15 sits below vanilla
     * walking speed (~0.22 blocks/tick, ~4.3 blocks/s) but comfortably above that kind of noise,
     * so ordinary walking always registers while standing-still noise never does. 0.15 = default.
     */
    public static final ForgeConfigSpec.DoubleValue DISTURBANCE_MOVE_THRESHOLD;

    /**
     * Consecutive "net qualifying" ticks of disturbance required before a player is actually
     * treated as disturbing the corpse — one qualifying tick is deliberately not enough on its
     * own, so a single twitchy tick (a stray sprint-step, a lag spike in position updates) can
     * never by itself flush a landed bird. Builds by 1 per qualifying tick and drains by
     * {@link #DISTURBANCE_DECAY_PER_TICK} per non-qualifying tick, so genuinely brief blips decay
     * away before they can accumulate. 8 = default (0.4 s of sustained, non-trivial movement
     * toward the corpse).
     */
    public static final ForgeConfigSpec.IntValue DISTURBANCE_SUSTAIN_TICKS;

    /**
     * How many ticks' worth of accumulated disturbance drain away on each tick the nearest player
     * is NOT currently qualifying (see {@link #DISTURBANCE_SUSTAIN_TICKS}). Deliberately faster
     * than the +1-per-tick build rate, so genuinely intermittent movement (a player who pauses,
     * glances away, then resumes) never slowly ratchets up to a flush the way a flat 1:1 rate
     * would — disturbance has to actually be sustained, not just eventually add up. 2 = default.
     */
    public static final ForgeConfigSpec.IntValue DISTURBANCE_DECAY_PER_TICK;

    /**
     * Fraction of the species' own flush radius (see {@link #NAT_FLUSH_RADIUS}/
     * {@link #SOUL_FLUSH_RADIUS}) within which the nearest player is close enough that ANY
     * qualifying movement counts as disturbing, regardless of direction or speed — a player
     * shifting their weight or backing away while standing right next to a perched bird is still
     * disturbing it. Beyond this fraction, movement must also be an actual approach (see
     * {@link #DISTURBANCE_EDGE_BAND_FRACTION}). 0.4 = default (the innermost 40% of the flush
     * radius).
     */
    public static final ForgeConfigSpec.DoubleValue DISTURBANCE_INNER_BAND_FRACTION;

    /**
     * Fraction of the species' own flush radius beyond which an approaching player must ALSO be
     * sprinting to count as disturbing — right at the edge of the flush radius, only a genuinely
     * committed, fast approach should register, or a player merely walking past or drifting near
     * the boundary would flush a bird that was never actually under threat. Between
     * {@link #DISTURBANCE_INNER_BAND_FRACTION} and this fraction, a normal-speed approach is
     * enough. <b>Must be at least {@code disturbanceInnerBandFraction}</b> — a violating config is
     * clamped (never crashed) by {@link #validate()}; read the runtime-safe value via
     * {@link #getEffectiveDisturbanceEdgeBandFraction()}. 0.75 = default.
     */
    public static final ForgeConfigSpec.DoubleValue DISTURBANCE_EDGE_BAND_FRACTION;

    // ── Landed call (purring) ────────────────────────────────────────────────
    // A repeating short vocalisation played on a jittered interval while EITHER species is landed
    // (PERCHED/FEEDING/EATING for naturalist:vulture, PERCHED/FEEDING for alexsmobs:soul_vulture)
    // — see VultureLandedCallScheduler for the mechanism. Native idle ambient calls are NOT fully
    // suppressed while landed: the scheduler picks exactly one of purr (75%) or the species' own
    // native Mob#playAmbientSound() (25%) on every expiry, so a landed bird's calls read as mostly
    // purring with the occasional native squawk still slipping through, per the user-interviewed
    // 75:25 spec (the ratio itself is a fixed design decision, not config-exposed — see
    // VultureLandedCallScheduler#PURR_CHANCE).

    /**
     * Minimum ticks between landed-call resolutions. <b>Must comfortably exceed the longest purr
     * clip's playback duration after the scheduler's own runtime pitch variation</b> (see
     * {@code VultureLandedCallScheduler#tick}'s pitch range), or successive one-shots can overlap
     * themselves. The generated purr clips run roughly 1-2 s (~20-40 ticks) uncompressed, and a
     * lower playback pitch lengthens actual playback time further, so 100 (5 s) leaves generous
     * headroom rather than tuning right up against the clip length. 100 = default.
     */
    public static final ForgeConfigSpec.IntValue LANDED_CALL_INTERVAL_MIN_TICKS;

    /**
     * Maximum ticks between landed-call resolutions — the jittered interval's upper bound, and
     * also (by reusing this same [min, max] draw for the very first landed call, see
     * {@code VultureLandedCallScheduler#enterLanded}) the effective ceiling on the "initial
     * randomised delay" that keeps several birds landing on the same corpse from calling in
     * lockstep: each bird draws independently from its own {@code Mob#getRandom()} stream, so no
     * separate config knob is needed purely for that first delay. <b>Must be at least
     * {@link #LANDED_CALL_INTERVAL_MIN_TICKS}</b> — a violating value is clamped (never crashed)
     * by {@link #validate()}; read the runtime-safe value via
     * {@link #getEffectiveLandedCallIntervalMaxTicks()}. 300 (15 s) = default.
     */
    public static final ForgeConfigSpec.IntValue LANDED_CALL_INTERVAL_MAX_TICKS;

    /**
     * Playback volume for {@code naturalist:vulture}'s landed purr. Kept separate from
     * {@link #SOUL_VULTURE_PURR_VOLUME} because the two source families measure very differently
     * (the Naturalist source sits at RMS ~0.069 with 81% of its energy in a narrow 1-2 kHz band,
     * versus the Soul Vulture sources' louder, brighter, more scattered spectra) — tuning one
     * species' level should never silently drag the other's along with it. 1.0 = default.
     */
    public static final ForgeConfigSpec.DoubleValue VULTURE_PURR_VOLUME;

    /**
     * Playback volume for {@code alexsmobs:soul_vulture}'s landed purr — see
     * {@link #VULTURE_PURR_VOLUME}'s javadoc for why this is a separate knob rather than one
     * shared value. Defaulted slightly below the Naturalist volume: the Soul Vulture source
     * material already reads louder and brighter pre-mix (measured RMS up to 0.14 versus
     * Naturalist's 0.069) and is deliberately kept harsher/less filtered ("do NOT low-pass the
     * Soul Vulture variants as aggressively as the Naturalist ones" — that grit is what gives it
     * its own dry, rasping soul-hiss style), so an equal volume setting would make it the more
     * intrusive of the two even though it is meant to read as a quieter, drier presence around a
     * Nether corpse. 0.85 = default.
     */
    public static final ForgeConfigSpec.DoubleValue SOUL_VULTURE_PURR_VOLUME;

    // ── Soul Vulture ──────────────────────────────────────────────────────────
    // Alex's Mobs alexsmobs:soul_vulture-specific behaviour. Nether-only by design (spec S1) —
    // no spawn-placement changes are made by this feature; this only gates the corpse-feeding
    // goal itself.

    /**
     * Damage dealt by a Soul Vulture's single corpse-defence swoop-bite, thrown once when a
     * player intrudes past {@link #SOUL_FLUSH_RADIUS} before the vulture resumes circling —
     * never a sustained attack, and never reused for the native {@code AITackleMelee} combat
     * behaviour, which is left untouched. 3.0 = default (1.5 hearts).
     */
    public static final ForgeConfigSpec.DoubleValue SOUL_SWOOP_DAMAGE;

    /**
     * Ticks between corpse-defence swoop-bites from the same Soul Vulture. 160 = default (8 s).
     */
    public static final ForgeConfigSpec.IntValue SOUL_SWOOP_COOLDOWN_TICKS;

    /**
     * When true, the Soul Vulture corpse-feeding goal only ever activates in the Nether
     * ({@code level.dimension() == Level.NETHER}). Default spawn placement already keeps Soul
     * Vultures Nether-bound, but spawn eggs, {@code /summon}, and Alex's Mobs config edits can
     * put one anywhere — this is an explicit belt-and-braces gate, independently overridable in
     * case a modpack deliberately relocates the species. true = default.
     */
    public static final ForgeConfigSpec.BooleanValue SOUL_VULTURE_NETHER_ONLY;

    // ── Static initialiser ────────────────────────────────────────────────────

    static {
        BUILDER.comment("Master switch for the Vulture Corpse AI bridge.").push("master");
        MASTER_ENABLED = BUILDER
                .comment("Master switch for the whole bridge. When off, the bridge's vulture goals",
                        "(circling, landing, feeding, flushing, beak-food eating) stop and vultures",
                        "behave as in the base mods. Takes effect live; your other settings are kept.")
                .define("enabled", true);
        BUILDER.pop();

        BUILDER.comment("Alex's Mobs Soul Vulture + Naturalist Vulture corpse-AI bridge settings.")
                .push("vulture");

        // Circling
        BUILDER.comment("Target acquisition and pre-landing orbit behaviour.").push("circling");

        CIRCLE_TRIGGER_HEALTH = BUILDER
                .comment("Player health (half-hearts) at or below which nearby vultures start",
                        "circling that player. Mirrors Naturalist's own native low-health item-theft",
                        "trigger (health <= 6) so both behaviours read as one moment. 6.0 = default.")
                .defineInRange("circleTriggerHealth", 6.0, 0.0, 20.0);

        CORPSE_DETECT_RANGE = BUILDER
                .comment("Blocks radius a vulture scans to find a circling target — a living",
                        "low-health player, or a corpse in FRESH..ADVANCED_DECAY. 100.0 = default",
                        "(deliberately very high -- a vulture anywhere loaded should notice and",
                        "drift over, arriving as a lingering presence rather than never noticing).",
                        "Must be at least the circling orbit's own geometric distance (roughly",
                        "sqrt(circleRadius^2 + circleAltitude^2), plus margin) or the bird's own",
                        "revalidation check fails the instant it reaches its own orbit and it can",
                        "never actually circle -- a too-small value is clamped at runtime, see",
                        "VultureConfig#getEffectiveCorpseDetectRange(). Ceiling raised to 200 to",
                        "leave headroom above the new default for further tuning.")
                .defineInRange("corpseDetectRange", 100.0, 4.0, 200.0);

        CIRCLE_RADIUS = BUILDER
                .comment("Horizontal radius (blocks) of the circling orbit around the target.",
                        "7.0 = default.")
                .defineInRange("circleRadius", 7.0, 1.0, 32.0);

        CIRCLE_ALTITUDE = BUILDER
                .comment("Height (blocks) above the target the circling orbit is flown at.",
                        "8.0 = default.")
                .defineInRange("circleAltitude", 8.0, 1.0, 64.0);

        MIN_CIRCLES_BEFORE_DESCENT = BUILDER
                .comment("Minimum full orbits before a vulture will attempt to descend and land.",
                        "Purely cosmetic pacing. 2 = default. 0 = descend immediately once eligible.")
                .defineInRange("minCirclesBeforeDescent", 2, 0, 20);

        DESCENT_TIMEOUT_TICKS = BUILDER
                .comment("Ticks a single descent attempt is given before it's abandoned and the",
                        "vulture returns to circling instead — the stuck-recovery backstop for",
                        "direct flight snagging on geometry. 200 = default (10 s).")
                .defineInRange("descentTimeoutTicks", 200, 20, 2400);

        BUILDER.pop();

        // Feeding
        BUILDER.comment("Behaviour once perched on an eligible corpse.").push("feeding");

        ENABLE_CORPSE_FEEDING = BUILDER
                .comment("The BIRD-SIDE gate: whether a vulture ever ATTEMPTS the feeding behaviour",
                        "at all (lease reservation, consumption, gore). Vultures may still circle",
                        "and land when false -- only the feeding attempt itself is skipped. This is",
                        "one of TWO deliberately separate layers (plan section 9b): the other,",
                        "separate CORPSE-SIDE gate is WhatRemainsConfig.enableVultureCorpseFeeding,",
                        "which independently governs what a feeding attempt actually does TO THE",
                        "CORPSE (lease grants, decay acceleration, consumption, gore) -- CorpseEntity",
                        "checks that one itself regardless of this switch. Turning off only one",
                        "switch still leaves the other layer able to act; turn off BOTH for a full",
                        "disable. Consumption is ALSO gated on the mobGriefing gamerule at the point",
                        "of use — this switch does not replace that check. true = default.")
                .define("enableCorpseFeeding", true);

        FEED_CYCLE_TICKS = BUILDER
                .comment("Ticks per completed feeding cycle while perched. Each completed cycle",
                        "lets the corpse itself roll consumption/gore (see WhatRemainsConfig's",
                        "vultureFoodConsumeChance/vultureGoreDropChance) and always advances decay",
                        "regardless of either roll's outcome. 120 = default (6 s).")
                .defineInRange("feedCycleTicks", 120, 20, 2400);

        BUILDER.pop();

        // Beak feeding
        BUILDER.comment("How long a vulture holds real, visible food in its beak before",
                        "swallowing it -- read both while perched on a corpse and while landed",
                        "elsewhere after an interrupted meal.")
                .push("beakFeeding");

        BEAK_FOOD_EAT_TICKS = BUILDER
                .comment("Ticks a vulture holds real, visible beak food before it is consumed --",
                        "far below Naturalist's own native ~560-600 tick (28-30s) auto-eat window,",
                        "which this feature resets to 0 whenever it places/refreshes beak food so",
                        "the two timers never race. Ceiling capped at 400 to keep a comfortable",
                        "margin below that native window even in a worst case. 60 = default (3s).")
                .defineInRange("beakFoodEatTicks", 60, 20, 400);

        BUILDER.pop();

        // Flush
        BUILDER.comment("Flush-back-to-circling behaviour when a player gets too close to a",
                        "feeding vulture. Vultures never flee a corpse — only flush and re-circle.")
                .push("flush");

        NAT_FLUSH_RADIUS = BUILDER
                .comment("Blocks radius around a corpse within which a nearby player flushes a",
                        "feeding naturalist:vulture back into its orbit. 6.0 = default.")
                .defineInRange("natFlushRadius", 6.0, 0.5, 64.0);

        SOUL_FLUSH_RADIUS = BUILDER
                .comment("Blocks radius around a corpse within which a nearby player flushes a",
                        "feeding alexsmobs:soul_vulture back into its orbit. Soul Vultures tolerate",
                        "a much closer approach and answer an intruder with one swoop-bite instead",
                        "of backing off early. 2.5 = default.")
                .defineInRange("soulFlushRadius", 2.5, 0.5, 64.0);

        CLEAR_AREA_RADIUS = BUILDER
                .comment("Blocks a player must retreat beyond a corpse for feeding to be allowed",
                        "to resume. MUST be strictly greater than both natFlushRadius and",
                        "soulFlushRadius, or feeding could never resume — a violating value here is",
                        "clamped at runtime (see VultureConfig#validate()), never crashed on.",
                        "12.0 = default.")
                .defineInRange("clearAreaRadius", 12.0, 1.0, 128.0);

        CLEAR_AREA_TICKS = BUILDER
                .comment("Consecutive ticks a player must remain outside the clear-area radius",
                        "before flushed vultures resume feeding. 60 = default (3 s).")
                .defineInRange("clearAreaTicks", 60, 1, 2400);

        BUILDER.pop();

        // Disturbance
        BUILDER.comment("What counts as a nearby player actively DISTURBING a landed/feeding",
                        "vulture, as opposed to merely being present -- see",
                        "NaturalistVultureCorpseGoal#updateDisturbanceTracking()'s javadoc.")
                .push("disturbance");

        DISTURBANCE_MOVE_THRESHOLD = BUILDER
                .comment("Minimum per-tick player displacement (blocks) that counts as real",
                        "locomotion rather than drift/jitter. Below vanilla walking speed",
                        "(~0.22 blocks/tick) but above settling/noise jitter. 0.15 = default.")
                .defineInRange("disturbanceMoveThreshold", 0.15, 0.01, 1.0);

        DISTURBANCE_SUSTAIN_TICKS = BUILDER
                .comment("Consecutive net qualifying ticks required before a player is treated as",
                        "actually disturbing the corpse. One qualifying tick is not enough --",
                        "builds by 1/tick, drains by disturbanceDecayPerTick/tick when not",
                        "qualifying. 8 = default (0.4 s of sustained movement).")
                .defineInRange("disturbanceSustainTicks", 8, 1, 200);

        DISTURBANCE_DECAY_PER_TICK = BUILDER
                .comment("Ticks of accumulated disturbance drained per non-qualifying tick.",
                        "Deliberately faster than the 1/tick build rate so intermittent movement",
                        "never slowly ratchets up to a flush. 2 = default.")
                .defineInRange("disturbanceDecayPerTick", 2, 1, 50);

        DISTURBANCE_INNER_BAND_FRACTION = BUILDER
                .comment("Fraction of the species' own flush radius within which ANY qualifying",
                        "movement counts as disturbing, regardless of direction. 0.4 = default.")
                .defineInRange("disturbanceInnerBandFraction", 0.4, 0.0, 1.0);

        DISTURBANCE_EDGE_BAND_FRACTION = BUILDER
                .comment("Fraction of the species' own flush radius beyond which an approaching",
                        "player must ALSO be sprinting to count as disturbing. Between the inner",
                        "band and this fraction, a normal-speed approach is enough. Must be at",
                        "least disturbanceInnerBandFraction -- a violating value is clamped at",
                        "runtime (see VultureConfig#validate()), never crashed. 0.75 = default.")
                .defineInRange("disturbanceEdgeBandFraction", 0.75, 0.0, 1.0);

        BUILDER.pop();

        // Landed call (purring)
        BUILDER.comment("Landed-state 'purring' vocalisation shared by both species -- see",
                        "VultureLandedCallScheduler. Native idle ambient calls are not fully",
                        "suppressed while landed; each expiry picks purr (75%) or the native call",
                        "(25%) -- that ratio itself is a fixed design decision, not config-exposed.")
                .push("landedCall");

        LANDED_CALL_INTERVAL_MIN_TICKS = BUILDER
                .comment("Minimum ticks between landed-call resolutions. Must comfortably exceed",
                        "the longest purr clip's playback duration after runtime pitch variation,",
                        "or successive one-shots can overlap themselves -- the longest generated",
                        "clip is ~2.0 s (40 ticks), and the pitch jitter tops out at 1.08x, so 60",
                        "leaves roughly a second of clearance. 60 = default (3 s).",
                        "",
                        "Deliberately DENSER than vanilla's own ambient cadence (~4-20 s). A bird",
                        "that vocalises every 5-15 s reads as calling occasionally; purring is",
                        "supposed to read as a near-continuous presence while it feeds, and the",
                        "clip is only 1-2 s of that window. Raise this if the purring feels naggy",
                        "rather than atmospheric.")
                .defineInRange("landedCallIntervalMinTicks", 60, 20, 2400);

        LANDED_CALL_INTERVAL_MAX_TICKS = BUILDER
                .comment("Maximum ticks between landed-call resolutions -- also doubles as the",
                        "ceiling on the very first call's randomised delay after landing, so",
                        "several birds landing together don't call in lockstep. Must be at least",
                        "landedCallIntervalMinTicks -- a violating value is clamped at runtime",
                        "(see VultureConfig#getEffectiveLandedCallIntervalMaxTicks()), never",
                        "crashed. 160 = default (8 s), giving a 3-8 s spread around a ~5.5 s mean.")
                .defineInRange("landedCallIntervalMaxTicks", 160, 20, 4800);

        VULTURE_PURR_VOLUME = BUILDER
                .comment("Playback volume for naturalist:vulture's landed purr. Separate from",
                        "soulVulturePurrVolume because the two source families measure very",
                        "differently -- see VultureConfig#SOUL_VULTURE_PURR_VOLUME's own comment.",
                        "1.0 = default.")
                .defineInRange("vulturePurrVolume", 1.0, 0.0, 4.0);

        SOUL_VULTURE_PURR_VOLUME = BUILDER
                .comment("Playback volume for alexsmobs:soul_vulture's landed purr. Defaulted",
                        "slightly below vulturePurrVolume: the Soul Vulture source material",
                        "already reads louder/brighter and is deliberately kept less filtered (a",
                        "dry rasping hiss, not a low-passed purr), so an equal setting would make",
                        "it the more intrusive of the two despite being meant to read as the",
                        "quieter Nether presence. 0.85 = default.")
                .defineInRange("soulVulturePurrVolume", 0.85, 0.0, 4.0);

        BUILDER.pop();

        // Soul Vulture
        BUILDER.comment("alexsmobs:soul_vulture-specific settings. Nether-only by design (no",
                        "spawn-placement changes are made — this only gates the corpse-feeding goal).")
                .push("soulVulture");

        SOUL_SWOOP_DAMAGE = BUILDER
                .comment("Damage dealt by a Soul Vulture's single corpse-defence swoop-bite when a",
                        "player intrudes past soulFlushRadius. Never a sustained attack, and never",
                        "reused for the native AITackleMelee combat behaviour. 3.0 = default.")
                .defineInRange("soulSwoopDamage", 3.0, 0.0, 40.0);

        SOUL_SWOOP_COOLDOWN_TICKS = BUILDER
                .comment("Ticks between corpse-defence swoop-bites from the same Soul Vulture.",
                        "160 = default (8 s).")
                .defineInRange("soulSwoopCooldownTicks", 160, 1, 6000);

        SOUL_VULTURE_NETHER_ONLY = BUILDER
                .comment("When true, the Soul Vulture corpse-feeding goal only ever activates in",
                        "the Nether. Spawn eggs, /summon and Alex's Mobs config edits can put one",
                        "anywhere regardless of default spawn placement, so this is an explicit",
                        "belt-and-braces gate. true = default.")
                .define("soulVultureNetherOnly", true);

        BUILDER.pop();

        BUILDER.pop(); // vulture
        SPEC = BUILDER.build();
    }

    /**
     * Gate for every BB vulture goal ({@code canUse}/{@code canContinueToUse}). Fail-open: true
     * while the spec is not loaded or on any read error, so ON behaviour is unchanged.
     */
    public static boolean bridgeEnabled() {
        return BridgeFlags.isOn(SPEC, MASTER_ENABLED);
    }

    // ── Config invariants (plan section 5) ───────────────────────────────────

    /**
     * Margin factor applied on top of the raw geometric orbit distance in
     * {@link #minimumCorpseDetectRange(double, double)} — a bird sitting exactly on the detection
     * boundary would still fail its own revalidation check on any tiny jitter, so the effective
     * minimum is padded 25% beyond the orbit distance itself, not just equal to it.
     */
    private static final double CORPSE_DETECT_RANGE_MARGIN = 1.25D;

    /**
     * Enforces every cross-field invariant this config has, never throwing — a violating value is
     * logged as a WARN and clamped only in the corresponding {@code getEffective*} getter, since
     * {@code ForgeConfigSpec.ConfigValue} has no supported way to rewrite the backing config file
     * from within the mod. Every consumer must read invariant-checked values through their
     * {@code getEffective*} getter rather than calling the raw field's {@code .get()} directly.
     *
     * <ul>
     *   <li>{@link #CLEAR_AREA_RADIUS} must be strictly greater than both {@link #NAT_FLUSH_RADIUS}
     *       and {@link #SOUL_FLUSH_RADIUS} — a player retreating to just outside one flush radius
     *       must also be outside the clear-area radius, or feeding could never resume once flushed.
     *       See {@link #getEffectiveClearAreaRadius()}.
     *   <li>{@link #CORPSE_DETECT_RANGE} must be at least the orbit's own geometric distance
     *       (derived from {@link #CIRCLE_RADIUS} and {@link #CIRCLE_ALTITUDE}), plus a 25% margin —
     *       both goal classes revalidate engagement using the bird's full 3D distance to its
     *       target ({@code isEligibleLivingPlayer}/{@code isCircleableCorpse}), so a detect range
     *       shorter than the orbit itself makes the goal invalidate the instant the bird reaches
     *       its own circling orbit, and it can never actually circle. See
     *       {@link #getEffectiveCorpseDetectRange()}.
     *   <li>{@link #DISTURBANCE_EDGE_BAND_FRACTION} must be at least
     *       {@link #DISTURBANCE_INNER_BAND_FRACTION} — otherwise the "approach must be fast" outer
     *       band would sit closer to the corpse than the "any movement counts" inner band,
     *       inverting the intended proximity scaling. See
     *       {@link #getEffectiveDisturbanceEdgeBandFraction()}.
     * </ul>
     *
     * <p><b>Must not be called before the config has actually loaded.</b> Every check here reads a
     * {@code ForgeConfigSpec.ConfigValue} via {@code .get()}, and Forge throws
     * {@code IllegalStateException: Cannot get config value before config is loaded} for any such
     * read that happens earlier — including from a mod constructor, which is where an earlier
     * revision of this called it and crashed {@code runClient} outright. Use
     * {@link #onConfigLoad(ModConfigEvent)} rather than invoking this directly.
     */
    public static void validate() {
        double natFlush = NAT_FLUSH_RADIUS.get();
        double soulFlush = SOUL_FLUSH_RADIUS.get();
        double clearArea = CLEAR_AREA_RADIUS.get();
        double requiredMin = Math.max(natFlush, soulFlush);

        if (clearArea <= requiredMin) {
            LOGGER.warn("[VultureConfig] clearAreaRadius ({}) must be strictly greater than both "
                            + "natFlushRadius ({}) and soulFlushRadius ({}) -- otherwise a player who has "
                            + "retreated past one flush radius could still be inside the other's 'still too "
                            + "close' zone, and feeding could never resume. Clamping the EFFECTIVE value to "
                            + "{} for this session (the on-disk config is left untouched) -- edit "
                            + "clearAreaRadius above max(natFlushRadius, soulFlushRadius) to silence this.",
                    clearArea, natFlush, soulFlush, getEffectiveClearAreaRadius());
        }

        double circleRadius = CIRCLE_RADIUS.get();
        double circleAltitude = CIRCLE_ALTITUDE.get();
        double configuredDetectRange = CORPSE_DETECT_RANGE.get();
        double requiredDetectRange = minimumCorpseDetectRange(circleRadius, circleAltitude);

        if (configuredDetectRange < requiredDetectRange) {
            LOGGER.warn("[VultureConfig] corpseDetectRange ({}) is smaller than the circling orbit's "
                            + "own geometric distance (circleRadius {} + circleAltitude {} -> ~{} blocks "
                            + "including a 25% margin) -- both goal classes revalidate engagement using the "
                            + "bird's full 3D distance to its target, so a detect range this small makes the "
                            + "goal invalidate the instant the bird reaches its own orbit and it can never "
                            + "actually circle. Clamping the EFFECTIVE value to {} for this session (the "
                            + "on-disk config is left untouched) -- edit corpseDetectRange above this figure "
                            + "to silence this.",
                    configuredDetectRange, circleRadius, circleAltitude, requiredDetectRange,
                    getEffectiveCorpseDetectRange());
        }

        int landedCallMin = LANDED_CALL_INTERVAL_MIN_TICKS.get();
        int landedCallMax = LANDED_CALL_INTERVAL_MAX_TICKS.get();
        if (landedCallMax < landedCallMin) {
            LOGGER.warn("[VultureConfig] landedCallIntervalMaxTicks ({}) must be at least "
                            + "landedCallIntervalMinTicks ({}) -- the jittered interval needs a valid "
                            + "[min, max] range to draw from. Clamping the EFFECTIVE value to {} for this "
                            + "session (the on-disk config is left untouched) -- edit "
                            + "landedCallIntervalMaxTicks above landedCallIntervalMinTicks to silence this.",
                    landedCallMax, landedCallMin, getEffectiveLandedCallIntervalMaxTicks());
        }

        double innerBand = DISTURBANCE_INNER_BAND_FRACTION.get();
        double edgeBand = DISTURBANCE_EDGE_BAND_FRACTION.get();
        if (edgeBand < innerBand) {
            LOGGER.warn("[VultureConfig] disturbanceEdgeBandFraction ({}) must be at least "
                            + "disturbanceInnerBandFraction ({}) -- otherwise the 'approach must be fast' "
                            + "outer band would sit closer to the corpse than the 'any movement counts' "
                            + "inner band, inverting the intended proximity scaling. Clamping the "
                            + "EFFECTIVE value to {} for this session (the on-disk config is left "
                            + "untouched) -- edit disturbanceEdgeBandFraction above "
                            + "disturbanceInnerBandFraction to silence this.",
                    edgeBand, innerBand, getEffectiveDisturbanceEdgeBandFraction());
        }
    }

    /**
     * Mod-event-bus hook that runs {@link #validate()} at the only point it is legal to: once
     * Forge has actually loaded (or hot-reloaded) this spec.
     *
     * <p>Registered from {@code BuildingBridges}'s constructor as
     * {@code modEventBus.addListener(VultureConfig::onConfigLoad)}. Listening on the
     * {@link ModConfigEvent} PARENT type deliberately catches both
     * {@code ModConfigEvent.Loading} and {@code ModConfigEvent.Reloading}, so editing the TOML at
     * runtime re-runs the invariant warnings instead of leaving stale ones from startup.
     *
     * <p>The spec identity check matters: this listener is on the mod bus, so it fires for
     * <em>every</em> config BuildingBridges registers (bears, cockroaches, fireflies, …), and
     * without it we would re-validate — and re-log — on each of them.
     *
     * <p>This exists because calling {@code validate()} eagerly from the mod constructor threw
     * {@code IllegalStateException: Cannot get config value before config is loaded} and failed
     * mod loading outright. Do not move the call back to registration time.
     */
    public static void onConfigLoad(final ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC) {
            validate();
        }
    }

    /**
     * The clearAreaRadius value actually safe to use at runtime — always strictly greater than
     * both {@link #NAT_FLUSH_RADIUS} and {@link #SOUL_FLUSH_RADIUS}, even when the user's config
     * file violates that invariant. Prefer this over {@code CLEAR_AREA_RADIUS.get()} everywhere
     * the clear-area check happens.
     */
    public static double getEffectiveClearAreaRadius() {
        double natFlush = NAT_FLUSH_RADIUS.get();
        double soulFlush = SOUL_FLUSH_RADIUS.get();
        double clearArea = CLEAR_AREA_RADIUS.get();
        double requiredMin = Math.max(natFlush, soulFlush);
        return clearArea > requiredMin ? clearArea : requiredMin + 1.0;
    }

    /**
     * The raw geometric distance from a target to a point on the circling orbit
     * ({@code sqrt(circleRadius^2 + circleAltitude^2)}), padded by
     * {@link #CORPSE_DETECT_RANGE_MARGIN} so a bird sitting exactly on its own orbit is never
     * sitting exactly on the detection boundary too.
     */
    private static double minimumCorpseDetectRange(double circleRadius, double circleAltitude) {
        return Math.sqrt(circleRadius * circleRadius + circleAltitude * circleAltitude)
                * CORPSE_DETECT_RANGE_MARGIN;
    }

    /**
     * The corpseDetectRange value actually safe to use at runtime — always at least the circling
     * orbit's own geometric distance (with margin), even when the user's config file sets a
     * smaller value. Both {@code NaturalistVultureCorpseGoal} and {@code AMSoulVultureCorpseGoal}
     * must read this everywhere they need the detection/engagement radius, rather than calling
     * {@code CORPSE_DETECT_RANGE.get()} directly — that includes both the initial acquisition scan
     * radius and the per-tick revalidation checks, since the revalidation check is what a too-small
     * raw value actually deadlocks.
     */
    public static double getEffectiveCorpseDetectRange() {
        double circleRadius = CIRCLE_RADIUS.get();
        double circleAltitude = CIRCLE_ALTITUDE.get();
        double configured = CORPSE_DETECT_RANGE.get();
        double requiredMin = minimumCorpseDetectRange(circleRadius, circleAltitude);
        return configured >= requiredMin ? configured : requiredMin;
    }

    /**
     * The disturbanceEdgeBandFraction value actually safe to use at runtime — always at least
     * {@link #DISTURBANCE_INNER_BAND_FRACTION}, even when the user's config file sets a smaller
     * value. Both goal classes must read this rather than calling
     * {@code DISTURBANCE_EDGE_BAND_FRACTION.get()} directly.
     */
    public static double getEffectiveDisturbanceEdgeBandFraction() {
        double inner = DISTURBANCE_INNER_BAND_FRACTION.get();
        double edge = DISTURBANCE_EDGE_BAND_FRACTION.get();
        return edge >= inner ? edge : inner;
    }

    /**
     * The landedCallIntervalMaxTicks value actually safe to use at runtime — always at least
     * {@link #LANDED_CALL_INTERVAL_MIN_TICKS}, even when the user's config file sets a smaller
     * value. {@code VultureLandedCallScheduler} must read this rather than calling
     * {@code LANDED_CALL_INTERVAL_MAX_TICKS.get()} directly.
     */
    public static int getEffectiveLandedCallIntervalMaxTicks() {
        int min = LANDED_CALL_INTERVAL_MIN_TICKS.get();
        int max = LANDED_CALL_INTERVAL_MAX_TICKS.get();
        return max >= min ? max : min;
    }
}
