package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Config for the corpse-crow bridge (Alex's Mobs {@code alexsmobs:crow} theft-and-flee behaviour
 * around whatremains {@code CorpseEntity} corpses), added by BuildingBridges as part of LB-07.
 * Stored in {@code config/buildingbridges/alex-mobs-&-what-remains-corpse-crows.toml}.
 *
 * <p>{@code AMCrowCorpseGoal} reads these values directly via {@code FIELD.get()} at each use
 * site — the same no-cache pattern {@link VultureConfig} and {@link FlyConfig} already use —
 * there are no baked/cached fields here. Unlike {@link VultureConfig} and {@link FlyConfig}, this
 * class defines no cross-field invariant, so it carries no {@code validate()}/{@code
 * onConfigLoad(ModConfigEvent)} pair — the same "only when there's actually something to enforce"
 * precedent {@code BearConfig}, {@code CockroachConfig} and {@code FireflyConfig} already follow.
 *
 * <p><b>{@code enableCorpseTheft} is the ONLY gate for this feature — there is deliberately NO
 * corresponding {@code WhatRemainsConfig} key</b>, unlike the vulture bridge's intentional
 * bird-side/corpse-side two-gate split (see {@link VultureConfig#ENABLE_CORPSE_FEEDING}'s
 * javadoc). Two reasons, and the second is decisive:
 * <ol>
 *   <li>The vulture split earns its keep because feeding has corpse-side effects that tick
 *   independently of the bird — the per-vulture decay bonus and gore drops both continue to
 *   apply for as long as a feeding reservation is held, regardless of what the bird goal is doing
 *   moment to moment. Crow theft has exactly one effect (removing one stack from the corpse),
 *   reachable only from the bird's own goal — a second gate here would only be a way to silently
 *   half-disable the feature, never an independent axis of control.</li>
 *   <li>{@code CorpseEntity} lives in {@code whatremains} and may never read
 *   {@code buildingbridges} config (CLAUDE.md's module-dependency switchboard rule: whatremains
 *   must never depend on buildingbridges). So even if a corpse-side gate existed, {@code
 *   CorpseEntity#consumeCrowStealItem()} could not consult THIS class to decide anything with it
 *   — it is only ever reachable from {@code AMCrowCorpseGoal}, which has already checked
 *   {@link #ENABLE_CORPSE_THEFT} before calling in. A corpse-side gate would be redundant by
 *   construction, not merely unnecessary.</li>
 * </ol>
 *
 * <p><b>{@code corpseDetectRange} (32.0) is deliberately far smaller than the vulture's
 * {@code corpseDetectRange} (100.0).</b> A vulture circling in from 100 blocks out is the
 * intended ominous image the vulture bridge was built around; a crow noticing a corpse from 100
 * blocks away is not that image at all — crows are common, short-ranged, ground-foraging birds,
 * and a crow arrives (or doesn't) accordingly.
 *
 * <p><b>{@code maxCrowsPerCorpse} is a PRESENCE cap — how many crows may engage one body at
 * once — NOT an item cap.</b> There is deliberately no per-corpse lifetime cap on how many items
 * a corpse can lose to theft, per the user's interviewed decision D8 ("whatever AM's own native
 * crow theft logic already does" — and AM's own crop-theft goal has no such cap either, only its
 * own re-trigger cooldown, see {@link #STEAL_COOLDOWN_TICKS}'s javadoc).
 *
 * <p><b>{@code playerFleeRadius} is layered ON TOP OF Alex's Mobs' own native
 * {@code EntityCrow.AIScatter}, which already flees non-creative players — but only within a
 * hardcoded 2-block AABB.</b> Verified in AM source: {@code AIScatter.getTargetDistance()}
 * returns {@code 4D}, but that value is never actually used — {@code getTargetableArea(double)}
 * ignores its parameter entirely and always returns a hardcoded
 * {@code new AABB(-2,-2,-2,2,2,2)} translated to the crow, further throttled by a 1-in-8 roll.
 * This class does NOT replace that native behaviour; it widens the effective flee radius for
 * corpse-engaged crows specifically, on top of a native scatter goal that keeps running exactly
 * as before. <b>Do not delete either half as "redundant" with the other</b> — they cover the same
 * broad concept (a player scares a crow off) at two different scopes: AM's native goal for any
 * crow anywhere, this bridge's wider radius for a crow actively engaged with a corpse.
 *
 * <p><b>{@code vultureFleeRadius} exists because NO vulture is in Alex's Mobs' native scatter
 * set.</b> Verified in AM source/data: {@code #alexsmobs:scatters_crows} resolves to
 * {@code #alexsmobs:neutral_land_animals}, whose members are polar_bear, bald_eagle, elephant,
 * endergrade, grizzly_bear, gorilla, kangaroo, moose, raccoon, rattlesnake, snow_leopard, tiger,
 * anteater, gelada_monkey and caiman — neither {@code naturalist:vulture} nor
 * {@code alexsmobs:soul_vulture} appears anywhere in it. So a crow fleeing a nearby vulture is
 * entirely new behaviour this bridge supplies, with no native half to layer on top of.
 * <b>This must NOT be "fixed" by datapack-editing {@code #alexsmobs:neutral_land_animals}</b> to
 * add a vulture to it — that tag is documented upstream as "for big predators to target" and is
 * read by other Alex's Mobs content, so adding a vulture there would have unrelated side effects
 * across the mod well beyond this bridge's own crow-flee behaviour.
 *
 * <p><b>{@code stealCooldownTicks} defaults to 200, NOT 1200 — this is counterintuitive and the
 * provenance matters (R2-1, corrected again per Finding 6).</b> {@code CrowAICircleCrops.destroyCrop()}'s
 * visible {@code stop(); tryTicks = 1200;} line reads like a durable ~60-second post-theft
 * cooldown, but it is a red herring: {@code CrowAICircleCrops.stop()} itself sets
 * {@code tryTicks = 0}, and the enclosing {@code WrappedGoal} calls {@code stop()} a second time
 * on its own cleanup pass immediately afterward — erasing the {@code 1200} before it can ever
 * matter. AM's actual crow-theft re-trigger throttle is inherited from
 * {@code MoveToBlockGoal.canUse()}, which gates on {@code nextStartTick}, set by
 * {@code nextStartTick(mob)} = {@code reducedTickDelay(200 + random.nextInt(200))}. That is NOT
 * itself the real interval, though — {@code Goal#reducedTickDelay} HALVES its input via
 * {@code Mth.positiveCeilDiv(value, 2)} (see
 * {@code reference/forge-1.20.1-mapped-src/net/minecraft/world/entity/ai/goal/Goal.java}, ~line
 * 49), so the actual native throttle is on the order of <b>100-200 ticks</b>, not 200-400.
 *
 * <p><b>The shipped default is 500, deliberately SLOWER than that native range</b> — the strict
 * mirror (200) was the original choice and proved too fast once the per-crow nature of the
 * cooldown was accounted for. Because each crow carries its own independent timer, {@code N}
 * engaged crows divide a single corpse's effective interval between thefts by {@code N}: at 200
 * with {@code maxCrowsPerCorpse=3} that was one item roughly every 67 ticks, stripping a body of
 * its edibles in well under a minute. 500 paired with {@code maxCrowsPerCorpse=2} gives ~250
 * ticks (~12.5 s) between thefts. Setting {@code stealCooldownTicks=200} and
 * {@code maxCrowsPerCorpse=3} restores the strict Alex's Mobs mirror. Cite all three facts
 * (the erased {@code tryTicks} assignment in {@code CrowAICircleCrops.destroyCrop()}, the
 * halving inside {@code Goal#reducedTickDelay}, and the inherited
 * {@code MoveToBlockGoal.nextStartTick} throttle) if this default is ever questioned.
 */
public final class CrowConfig {

    private CrowConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    // ── Master gate ───────────────────────────────────────────────────────────

    /**
     * The ONLY gate for the corpse-crow theft bridge — see this class's javadoc for why there is
     * deliberately no separate {@code WhatRemainsConfig} corpse-side gate mirroring the vulture
     * bridge's split. When false, {@code AMCrowCorpseGoal} never activates on a crow at all —
     * crows behave exactly as vanilla Alex's Mobs already has them behave. true = default.
     */
    public static final ForgeConfigSpec.BooleanValue ENABLE_CORPSE_THEFT;

    // ── Detection ─────────────────────────────────────────────────────────────

    /**
     * Blocks radius a crow scans to find the nearest eligible corpse. Deliberately far smaller
     * than {@code VultureConfig.corpseDetectRange} (100.0) — see this class's javadoc for why a
     * crow noticing a corpse from vulture-circling distance would read wrong for what a crow is.
     * 32.0 = default.
     */
    public static final ForgeConfigSpec.DoubleValue CORPSE_DETECT_RANGE;

    // ── Flee ──────────────────────────────────────────────────────────────────
    // Pure proximity, no activity gate (D7) -- a still or crouching player does not get a pass.
    // Scoped to corpse-engaged crows only; see this class's javadoc for how each radius relates to
    // Alex's Mobs' own native scatter behaviour.

    /**
     * Blocks radius around a corpse-engaged crow within which a nearby non-creative,
     * non-spectator player triggers its FLEE phase. Layered on top of (never replacing) AM's
     * native {@code EntityCrow.AIScatter}, which already flees such players but only within a
     * hardcoded 2-block AABB — see this class's javadoc for the source-verified detail. 8.0 =
     * default.
     */
    public static final ForgeConfigSpec.DoubleValue PLAYER_FLEE_RADIUS;

    /**
     * Blocks radius around a corpse-engaged crow within which a nearby {@code naturalist:vulture}
     * or {@code alexsmobs:soul_vulture} triggers its FLEE phase. Entirely new behaviour — no
     * vulture is a member of AM's native {@code #alexsmobs:scatters_crows} tag, so there is no
     * native half to layer on top of here (unlike {@link #PLAYER_FLEE_RADIUS}). See this class's
     * javadoc for the source-verified tag contents and why the tag itself must not be edited to
     * "fix" this. 10.0 = default.
     */
    public static final ForgeConfigSpec.DoubleValue VULTURE_FLEE_RADIUS;

    // ── Timing ────────────────────────────────────────────────────────────────

    /**
     * Ticks before a crow that just fled a successful theft is willing to re-engage a corpse.
     * <b>Never 1200 — see this class's javadoc (R2-1, corrected again per Finding 6) for the full
     * provenance.</b> {@code CrowAICircleCrops.destroyCrop()}'s visible {@code tryTicks = 1200} is
     * a red herring erased by the very next {@code stop()} call; AM's real native throttle is
     * {@code MoveToBlockGoal.nextStartTick}'s {@code reducedTickDelay(200 + random.nextInt(200))}
     * — which {@code Goal#reducedTickDelay} HALVES, so the native interval is ~100-200 ticks.
     *
     * <p>This default of <b>500 is deliberately slower than that native range</b>, because the
     * cooldown is <b>per crow</b>: {@code N} engaged crows divide a corpse's effective interval
     * between thefts by {@code N}. The original strict-mirror value of 200, paired with
     * {@code maxCrowsPerCorpse=3}, worked out to one item roughly every 67 ticks — fast enough to
     * read as a vacuum rather than as birds picking at a body. Tune this together with
     * {@link #MAX_CROWS_PER_CORPSE}, never alone; 200 + 3 restores the strict AM mirror.
     * 500 = default.
     */
    public static final ForgeConfigSpec.IntValue STEAL_COOLDOWN_TICKS;

    /**
     * Movement speed multiplier used while a crow is actively approaching or fleeing a corpse (via
     * {@code getMoveControl().setWantedPosition(...)} while airborne — never
     * {@code navigation.moveTo} while flying, which fights {@code DirectPathNavigator}).
     * 1.0 = default (native crow walk/fly speed).
     */
    public static final ForgeConfigSpec.DoubleValue APPROACH_SPEED;

    /**
     * Ticks a landed crow spends at the corpse before the theft itself resolves — the STEAL
     * phase's dwell time, giving the {@code peck()} visual somewhere to play out before the item
     * actually changes hands. 40 = default (2 s).
     */
    public static final ForgeConfigSpec.IntValue STEAL_DELAY_TICKS;

    // ── Presence ──────────────────────────────────────────────────────────────

    /**
     * Maximum crows simultaneously engaged with one corpse. A PRESENCE cap — how many crows may
     * be actively approaching/landed/stealing on this body at once — NOT an item cap; there is
     * deliberately no separate limit on how many items a corpse can lose to theft overall, per D8.
     *
     * <p>This is the other half of the theft-pace tuning: since each crow runs its own
     * {@link #STEAL_COOLDOWN_TICKS} timer, this value is a direct linear multiplier on how fast a
     * corpse is stripped. Lowered from 3 to 2 alongside the cooldown change — two crows squabbling
     * over a body still reads as a flock, while three at the old cadence emptied it in under a
     * minute. Raise it for a more aggressive murder of crows, but raise the cooldown with it.
     * 2 = default.
     */
    public static final ForgeConfigSpec.IntValue MAX_CROWS_PER_CORPSE;

    // ── Static initialiser ────────────────────────────────────────────────────

    static {
        BUILDER.comment("Alex's Mobs corpse-crow theft-and-flee bridge settings (LB-07).")
                .push("crow");

        ENABLE_CORPSE_THEFT = BUILDER
                .comment("The ONLY gate for this feature -- deliberately no separate",
                        "WhatRemainsConfig corpse-side gate (unlike the vulture bridge's two-gate",
                        "split); see CrowConfig's class javadoc for why. When false, crows behave",
                        "exactly as vanilla Alex's Mobs already has them behave. true = default.")
                .define("enableCorpseTheft", true);

        // Detection
        BUILDER.comment("How a crow finds a corpse to engage with.").push("detection");

        CORPSE_DETECT_RANGE = BUILDER
                .comment("Blocks radius a crow scans to find the nearest eligible corpse.",
                        "Deliberately far smaller than VultureConfig.corpseDetectRange (100.0) --",
                        "crows are common, short-ranged, ground-foraging birds, not the vulture's",
                        "long-range ominous-approach image. 32.0 = default.")
                .defineInRange("corpseDetectRange", 32.0, 4.0, 128.0);

        BUILDER.pop();

        // Flee
        BUILDER.comment("Pure proximity, no activity gate (D7) -- a still or crouching player",
                        "does not get a pass. Scoped to corpse-engaged crows only; see CrowConfig's",
                        "class javadoc for how each radius relates to Alex's Mobs' own native",
                        "scatter behaviour.")
                .push("flee");

        PLAYER_FLEE_RADIUS = BUILDER
                .comment("Blocks radius around a corpse-engaged crow within which a nearby",
                        "non-creative, non-spectator player triggers FLEE. Layered on top of (never",
                        "replacing) AM's native EntityCrow.AIScatter, which already flees such",
                        "players but only within a hardcoded 2-block AABB -- see CrowConfig's class",
                        "javadoc. Do not delete either half as redundant with the other. 8.0 =",
                        "default.")
                .defineInRange("playerFleeRadius", 8.0, 0.0, 64.0);

        VULTURE_FLEE_RADIUS = BUILDER
                .comment("Blocks radius around a corpse-engaged crow within which a nearby",
                        "naturalist:vulture or alexsmobs:soul_vulture triggers FLEE. Entirely new",
                        "behaviour -- no vulture is a member of AM's native",
                        "#alexsmobs:scatters_crows tag, so there is no native half to layer on top",
                        "of here. Do NOT 'fix' this by datapack-editing that tag to add a vulture --",
                        "it is documented upstream as 'for big predators to target' and is read by",
                        "other Alex's Mobs content. 10.0 = default.")
                .defineInRange("vultureFleeRadius", 10.0, 0.0, 64.0);

        BUILDER.pop();

        // Timing
        BUILDER.comment("Pacing for approach, theft dwell time, and post-theft re-engagement.")
                .push("timing");

        STEAL_COOLDOWN_TICKS = BUILDER
                .comment("Ticks before a crow that just fled a successful theft is willing to",
                        "re-engage a corpse. 200, NOT 1200 -- see CrowConfig's class javadoc (R2-1,",
                        "corrected again per Finding 6) for the full provenance:",
                        "CrowAICircleCrops.destroyCrop()'s visible 'tryTicks = 1200' is a red herring",
                        "erased by the very next stop() call; the real native throttle this mirrors",
                        "is MoveToBlockGoal.nextStartTick's reducedTickDelay(200 +",
                        "random.nextInt(200)), which Goal#reducedTickDelay HALVES -- so the actual",
                        "native interval is ~100-200 ticks, not 200-400.",
                        "",
                        "This default is 500, i.e. DELIBERATELY SLOWER than the ~100-200 native",
                        "interval it was originally mirrored from. Reason: the cooldown is",
                        "PER CROW, so N engaged crows divide the effective interval between",
                        "thefts on a single corpse by N. At the old 200 with maxCrowsPerCorpse=3",
                        "that was one item roughly every 67 ticks (~3.3s), which strips a corpse",
                        "of its edibles in well under a minute -- scavenging that reads as a",
                        "vacuum rather than as birds picking at a body. 500 with the current",
                        "maxCrowsPerCorpse=2 gives ~250 ticks (~12.5s) between thefts.",
                        "Set this to 200 and maxCrowsPerCorpse to 3 to restore the strict",
                        "mirror of Alex's Mobs' own native cadence. 500 = default.")
                .defineInRange("stealCooldownTicks", 500, 0, 24000);

        APPROACH_SPEED = BUILDER
                .comment("Movement speed multiplier while a crow actively approaches or flees a",
                        "corpse, via getMoveControl().setWantedPosition(...) while airborne --",
                        "never navigation.moveTo while flying, which fights DirectPathNavigator.",
                        "1.0 = default (native crow speed).")
                .defineInRange("approachSpeed", 1.0, 0.1, 3.0);

        STEAL_DELAY_TICKS = BUILDER
                .comment("Ticks a landed crow spends at the corpse before the theft resolves --",
                        "the STEAL phase's dwell time, giving the peck() visual somewhere to play",
                        "out before the item actually changes hands. 40 = default (2 s).")
                .defineInRange("stealDelayTicks", 40, 1, 600);

        BUILDER.pop();

        // Presence
        BUILDER.comment("Caps on simultaneous crow engagement with one corpse.").push("presence");

        MAX_CROWS_PER_CORPSE = BUILDER
                .comment("Maximum crows simultaneously engaged with one corpse. A PRESENCE cap --",
                        "how many crows may be actively approaching/landed/stealing at once -- NOT",
                        "an item cap; there is deliberately no separate limit on how many items a",
                        "corpse can lose to theft overall, per D8.",
                        "",
                        "This is the OTHER half of the theft-pace tuning (see stealCooldownTicks):",
                        "because each crow carries its own independent cooldown, this value is a",
                        "direct multiplier on how fast a corpse is stripped. Lowered from 3 to 2",
                        "alongside the cooldown change -- two crows squabbling over a body still",
                        "reads as a flock, while three at the old cadence emptied it in under a",
                        "minute. Raise it for a more aggressive murder of crows, but raise",
                        "stealCooldownTicks with it or the drain rate scales linearly.",
                        "2 = default.")
                .defineInRange("maxCrowsPerCorpse", 2, 0, 16);

        BUILDER.pop();

        BUILDER.pop(); // crow
        SPEC = BUILDER.build();
    }
}
