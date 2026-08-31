package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.temog.notminelegacy.buildingbridges.compat.IPlayerTrustBridge;

/**
 * Applied to AM's EntityRhinoceros via {@code AMRhinocerosBridgeMixin}.
 *
 * Exposes the two-phase charge state machine (prepare → charge → cooldown/stun) to the
 * goal classes so they can read and write flags without a direct class reference.
 *
 * <p>Synced EDAs drive client-side animations (IS_PREPARING, IS_CHARGING, IS_STUNNED).
 * Server-only fields (stunnedTick, chargeCooldown) are never sent to clients —
 * the client reads only the three synced booleans.
 *
 * <h3>State machine (cooldown-as-windup — mirrors Naturalist's Rhino)</h3>
 * A single timer, {@code chargeCooldown}, doubles as both the post-charge rest AND
 * the pre-charge wind-up. There is NO separate "charge-ready" latch — that removed an
 * entire class of stuck states.
 * <pre>
 * IDLE ──(no chargeable target)──► PrepareCharge tops cooldown to WINDUP_TICKS every eval
 *   │ (valid target at range)
 *   ▼
 * PREPARING ──(cooldown > 0)──► face target, foot-scrape; cooldown-- each tick
 *   │ (cooldown reaches 0)
 *   ▼
 * CHARGING ──(LOS, inYRange, path)──► run + re-steer + jump obstacles + ram damage
 *   │ (hit target / path done / timeout)
 *   ▼
 * cooldown reset to WINDUP_TICKS ──► back to PREPARING for the next charge
 * </pre>
 * Point-blank targets (within ~5 blocks) are left to AM's native MeleeAttackGoal +
 * tick-based slash; the charge only services targets at range.
 *
 * <h3>Hook points for future expansion</h3>
 * <ul>
 *   <li>Potion horn graft during charge damage — in {@code tryToHurt()} TODO
 *   <li>Animation hookup — BB_IS_PREPARING / BB_IS_CHARGING / BB_IS_STUNNED are already
 *       synced; wire them into AM's Citadel animation predicate TODO
 * </ul>
 */
public interface IRhinocerosBridge extends IPlayerTrustBridge {

    /**
     * The single wind-up / rest timer length, in ticks. {@code chargeCooldown} is topped
     * up to this while idle, wound down to 0 during PREPARE, then reset to this after a
     * charge. Naturalist uses 50 (2.5 s). Shared by both charge goals.
     */
    int WINDUP_TICKS = 50;

    /**
     * Stun duration in ticks when a ram is shield-blocked. Naturalist uses 60 (3 s) — the
     * exact same value vanilla's own Ravager uses for its shield-block stun, which is what
     * Naturalist's {@code Rhino.blockedByShield} is itself modelled on.
     */
    int STUN_TICKS = 60;

    /**
     * Foot-stamp cadence during the wind-up, in ticks (one stamp per this many ticks). Both the
     * client pose ({@code ModelRhinocerosPrepareChargeMixin}) and the server-driven scrape sound
     * ({@code AMRhinocerosPrepareChargeGoal}) key off this, age-locked to the entity's tick count,
     * so the visible stamp and its sound land on the same beat. 20 = one stamp/second, matching
     * Naturalist's {@code animation.sf_nba.rhino.foot} clip (2 stamps over its 2-second loop).
     */
    int PREPARE_STOMP_CYCLE = 20;

    /**
     * Centre-to-centre distance (blocks) that divides melee range from charge range — the
     * single source of truth for "close vs. far" across both charge goals.
     * <ul>
     *   <li>A target within this range is left to AM's native tick-driven slash/fling melee;
     *       the charge deliberately stands down — no wind-up starts, an in-progress wind-up
     *       aborts, and an active charge delivers its ram and releases here rather than
     *       overshooting a target that has rushed in.</li>
     *   <li>A target beyond this range is charge territory (wind-up → run → ram).</li>
     * </ul>
     * Set to 3.0 by design: rhinos only charge at range, not point-blank. This also closes the
     * old 4–5-block dead zone — the charge now begins the instant a target steps past melee
     * range, contiguous with the melee it hands off to.
     */
    double MELEE_RANGE = 3.0D;

    /**
     * How long (ticks) a disturbance — this rhino being hurt, or a calf of its own being
     * hurt or actively defended nearby — holds it awake. "Resets the sleep cycle": while this
     * is counting down, {@code AMRhinocerosSleepGoal} cannot re-enter the siesta even if the
     * time-of-day window and light-sleeper check would otherwise allow it. 400 = 20 seconds.
     */
    int WAKE_LOCK_TICKS = 400;

    /**
     * Maximum distance (blocks) a rhino will stray from its {@linkplain #buildingbridges$getHomeAnchor()
     * home anchor} — its own nearest calf, or (calfless) a herd-mate — while chasing a target. A rhino
     * that has a home anchor and wanders past this from it while fighting has its target dropped by the
     * pursuit watchdog, and cannot re-acquire one (target-guard event veto) until it returns inside the
     * leash; {@code AMRhinocerosReturnHomeGoal} then walks it back. A rhino with NO anchor (lone, no calf
     * and no herd nearby) is not leashed by this — only the watchdog's looser global range applies, so it
     * roams and fights freely. Shared single source of truth for the watchdog and the target-guard event.
     * 16 keeps a protective mother close enough that her calf is never left undefended, while still giving
     * her room to charge an approaching predator well clear of the calf.
     */
    double HOME_LEASH = 16.0D;

    // ── Prepare phase ─────────────────────────────────────────────────────────

    /** True while the rhino is winding up its horn charge (foot-scraping animation). Synced. */
    boolean buildingbridges$isPreparing();

    /** Server-side: starts or ends the prepare animation window. */
    void buildingbridges$setPreparing(boolean preparing);

    // ── Active charge ─────────────────────────────────────────────────────────

    /** True while the rhino is actively running a horn charge at a target. Synced. */
    boolean buildingbridges$isCharging();

    /** Server-side: starts or ends the active charge; also blocks push (see mixin). */
    void buildingbridges$setCharging(boolean charging);

    // ── Stun ─────────────────────────────────────────────────────────────────

    /** True while the rhino is stunned after hitting a solid wall. Synced. */
    boolean buildingbridges$isStunned();

    /**
     * Server-side: triggers a stun for {@code durationTicks} ticks — full Naturalist
     * {@code blockedByShield} parity: sets BB_IS_STUNNED and starts the countdown (auto-clears
     * in the {@code m_8119_} tick injection, extending to the longer duration if already
     * stunned), clears any active charge, stops navigation, resets the charge cooldown to a
     * full {@link #WINDUP_TICKS} wind-up, and plays {@code SoundEvents.RAVAGER_STUNNED}
     * (Naturalist's own rhino stun reuses this exact vanilla sound).
     */
    void buildingbridges$triggerStun(int durationTicks);

    // ── Charge cooldown ───────────────────────────────────────────────────────

    /**
     * Remaining ticks of the post-charge cooldown (server-only, not synced).
     * While {@code > 0}, neither PrepareCharge nor ChargeGoal can fire.
     */
    int buildingbridges$getChargeCooldown();

    /** True when any charge cooldown ticks remain. */
    boolean buildingbridges$hasChargeCooldown();

    /**
     * Server-side: sets the charge cooldown in ticks.
     * Passing {@code 0} clears it immediately (e.g. a player on a rhino could reset).
     */
    void buildingbridges$setChargeCooldown(int ticks);

    // ── Sleep (midday siesta — adapted from Naturalist's Lion sleep) ────────────

    /** True while the rhino is asleep (midday siesta). Synced — drives the closed-eye texture. */
    boolean buildingbridges$isSleeping();

    /** Server-side: start/stop the sleep state. Set by {@code AMRhinocerosSleepGoal}. */
    void buildingbridges$setSleeping(boolean sleeping);

    /**
     * True when the current sleep is a <i>standing</i> doze (rhinos do sometimes sleep on
     * their feet), false when it's a <i>side-lying</i> sleep. Rolled 50/50 when sleep starts
     * and synced so the client picks the right pose. Only meaningful while
     * {@link #buildingbridges$isSleeping()} is true. Standing = closed-eye texture only, no
     * pose change; side = the whole model tips onto its side on the ground.
     */
    boolean buildingbridges$isSleepStanding();

    /** Server-side: records whether this sleep is standing (true) or side-lying (false). */
    void buildingbridges$setSleepStanding(boolean standing);

    // ── Trusted players ───────────────────────────────────────────────────────

    /**
     * True if {@code player} is in AM's trusted-player list for this rhino.
     * Delegates to {@code EntityRhinoceros.trusts(UUID)} via @Shadow in the mixin.
     * Charge goals use this to skip charging at friendly players.
     */
    @Override
    boolean buildingbridges$isTrustedPlayer(net.minecraft.world.entity.player.Player player);

    // ── Sleep-cycle wake lock ─────────────────────────────────────────────────

    /** Remaining ticks this rhino is held awake by a recent disturbance (server-only, not synced). */
    int buildingbridges$getWakeLockTicks();

    /** True while any wake-lock ticks remain. */
    boolean buildingbridges$hasWakeLock();

    /**
     * Server-side: holds the rhino awake for {@code ticks}. Only ever raises the remaining
     * count (mirrors {@link #buildingbridges$triggerStun}) so a second disturbance during an
     * existing wake window can't shorten it.
     */
    void buildingbridges$setWakeLock(int ticks);

    // ── Young-threat detection (ecosystem list + untrusted players) ────────────
    // buildingbridges$isYoungThreat(LivingEntity, EcosystemSpec) is inherited from
    // IPlayerTrustBridge — see that interface for the shared player-vs-species logic.

    // ── Home anchor (calf / herd cohesion) ─────────────────────────────────────

    /**
     * This rhino's current "home" — the point it stays anchored to and returns towards after a
     * fight — or {@code null} when it has none (a lone rhino with no calf and no herd-mate nearby).
     *
     * <p>Resolved server-side and cached by {@code AMRhinocerosBridgeMixin} (refreshed periodically):
     * the nearest of this rhino's <b>own calves</b> takes priority (a mother anchors to her young),
     * falling back to the nearest same-type <b>adult herd-mate</b> (a rhino stays with its crash).
     * Returned as the live entity so movers can track it as it moves. Consumers:
     * <ul>
     *   <li>{@code AMRhinocerosReturnHomeGoal} — paths back to it once the rhino has strayed.</li>
     *   <li>the pursuit watchdog + target-guard event — enforce the {@link #HOME_LEASH} around it.</li>
     * </ul>
     */
    @org.jetbrains.annotations.Nullable
    net.minecraft.world.entity.LivingEntity buildingbridges$getHomeAnchor();
}
