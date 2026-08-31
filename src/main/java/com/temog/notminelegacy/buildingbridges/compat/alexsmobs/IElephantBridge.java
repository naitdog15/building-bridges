package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.temog.notminelegacy.buildingbridges.compat.IPlayerTrustBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;

/**
 * Applied to AM's EntityElephant via {@code AMElephantBridgeMixin}.
 *
 * <p>Exposes the two Naturalist elephant features that never shipped (both existed only as
 * fully commented-out scaffolding in Naturalist's {@code Elephant.java}) and are grafted onto
 * the canonical AM elephant instead — the FX-07c follow-up after the GeckoLib reskin was
 * cancelled in favour of weaving Naturalist's missing behaviours into AM's entity:
 * <ul>
 *   <li><b>Water drinking</b> — {@code AMElephantMoveToWaterGoal} walks an adult elephant to a
 *       shore block beside a water source and hands off to {@code AMElephantDrinkWaterGoal},
 *       which trunk-sips for {@link #DRINK_DURATION_TICKS} (Citadel {@code ANIMATION_EAT}
 *       loop — Citadel auto-syncs animation starts to clients, so no drinking EDA is needed).
 *       Naturalist's dead code synced a {@code DRINKING} boolean purely for its GeckoLib
 *       {@code elephant.water} clip; here the drinking flag + water pos + cooldown stay
 *       server-only plain fields.</li>
 *   <li><b>Mud/dust wallow</b> — Naturalist's {@code DIRTY_TICKS} system: a midday roll coats
 *       the elephant in dirt for {@link #DIRTY_DURATION_TICKS}; water (or rain) washes it off.
 *       Naturalist's scaffold synced the raw countdown INT — a per-tick decrement broadcast.
 *       Here only a boolean {@code BB_IS_DIRTY} EDA is synced (2 packets per wallow cycle,
 *       world-lag-audit precedent); the live countdown is a server-only field and the client
 *       mud-overlay layer does its own fade timing off the flag transitions.</li>
 *   <li><b>Mud stuck/sink</b> — a real-time (non-lingering) {@code BB_STUCK_IN_MUD} flag, true
 *       exactly while {@code bb$isMostOfHitboxInOrOnMud()} holds this tick (at least
 *       {@link #MUD_COVERAGE_THRESHOLD} of the footprint, not literally every column — see that
 *       constant). Two consumers: the server clamps horizontal {@code deltaMovement} by
 *       {@link #MUD_STUCK_SPEED_MULT} every such tick (no hitbox/collision change — the entity
 *       can still walk, just very slowly), and the client mud-sink render mixin eases the whole
 *       model (base + every layer) down by up to {@link #MUD_SINK_MAX_OFFSET} blocks so the
 *       ground visually gives way under its footprint. Deliberately separate from
 *       {@link #buildingbridges$isDirty()}, which lingers ~50 s after leaving mud — sinking and
 *       the speed clamp must not linger, or an elephant would stay glued in place for a minute
 *       after walking onto dry ground.</li>
 *   <li><b>Young defense</b> — {@code AMElephantCalfDefenseGoal} (a tusked adult targets a
 *       {@code young_threats}-listed predator, or an untrusted player, when a calf of its own
 *       herd is nearby) and {@code AMElephantCalfShelterGoal} (the calf itself shelters behind
 *       the nearest adult, or flees if it has none). Gated on {@code isTusked() && !isBaby()}
 *       on the adult side to match AM's own combat rule (see {@code EntityElephant}'s
 *       {@code HurtByTargetGoal}/{@code PanicGoal} overrides): only tusked adults fight,
 *       babies and tuskless adults flee.</li>
 *   <li><b>Sleep</b> ({@code AMElephantSleepGoal}) — a standing-only night doze (elephants
 *       never lie down, unlike the rhino's 50/50 standing/lying siesta); calves only ever nap
 *       beside an already-sleeping adult. A nearby sound within a (deliberately less sensitive
 *       than the rhino's) radius wakes the elephant AND resets its sleep cycle for
 *       {@link #WAKE_LOCK_TICKS} — the rhino's own light-sleeper check has no such lasting
 *       reset. Sneaking players are invisible to that check entirely, UNLESS they're within
 *       {@code FRIGHT_RADIUS} of an asleep elephant, which (along with any {@code fears}-listed
 *       species nearby) triggers a startled reaction instead of a calm wake — see
 *       {@link #FRIGHT_WAKE_LOCK_TICKS} / {@link #STOMP_REFLEX_TICKS}. A sleeping elephant is
 *       fully immovable (position + rotation pinned every tick by the mixin, mirroring the
 *       rhino's lying-pose lock but applied unconditionally since standing is the elephant's
 *       only sleep pose).</li>
 * </ul>
 */
public interface IElephantBridge extends IPlayerTrustBridge {

    /** How long one drink lasts, in ticks. Naturalist's dead code used 150 (7.5 s). */
    int DRINK_DURATION_TICKS = 150;

    /**
     * How close (squared blocks) the elephant must be to the remembered water block for the
     * drink goal to engage — Naturalist's own {@code distanceToSqr > 15} hand-off check.
     */
    double DRINK_ENGAGE_DIST_SQ = 15.0D;

    /** Post-drink rest before the elephant gets thirsty again: 3–5 min ({@code + nextInt(BONUS)}). */
    int DRINK_COOLDOWN_BASE  = 3600;
    int DRINK_COOLDOWN_BONUS = 2400;

    /** Retry delay after a failed shore approach or an interrupted drink (30 s). */
    int DRINK_RETRY_COOLDOWN = 600;

    /**
     * How far (blocks, horizontal) a drink start is announced to other elephants — matches
     * the 32-block search AM's own {@code ElephantAIFollowCaravan} uses to form the herd.
     */
    double HERD_DRINK_RADIUS = 32.0D;

    /**
     * How long a social drink prompt stays live, in ticks (30 s) — long enough to walk over
     * from the far edge of {@link #HERD_DRINK_RADIUS} and retry a failed approach. Each herd
     * member that starts drinking re-broadcasts, refreshing stragglers.
     */
    int SOCIAL_DRINK_PROMPT_TICKS = 600;

    /** A prompted elephant ignores hints further away (squared) than the herd radius. */
    double SOCIAL_HINT_MAX_DIST_SQ = HERD_DRINK_RADIUS * HERD_DRINK_RADIUS;

    /**
     * How long a wallow's dirt coat lasts, in ticks (50 s) — Naturalist's
     * {@code setDirtyTicks(1000)}. Water or rain contact clears it immediately.
     */
    int DIRTY_DURATION_TICKS = 1000;

    /**
     * Per-tick wallow chance inside the midday window — Naturalist's
     * {@code nextFloat() < 0.001f} (over the ~6700-tick window an idle elephant almost
     * always wallows once).
     */
    float WALLOW_CHANCE = 0.001F;

    /**
     * Day-time window (ticks into the day) when elephants dust-bathe — Naturalist's
     * {@code dayTime > 4300 && dayTime < 11000} (mid-morning through afternoon). Checked
     * against {@code getDayTime() % 24000}; Naturalist's scaffold compared the raw monotonic
     * counter, which would only ever match on world-day one — bug fixed in the port.
     */
    long WALLOW_WINDOW_START = 4300L;
    long WALLOW_WINDOW_END   = 11000L;

    // ── Drinking (server-only — Citadel syncs the sip animation itself) ───────

    /** True between the shore hand-off and the end of the drink. */
    boolean buildingbridges$isDrinking();

    void buildingbridges$setDrinking(boolean drinking);

    /** The water block the elephant walked to (set by the move goal, cleared by the drink goal). */
    @Nullable
    BlockPos buildingbridges$getWaterPos();

    void buildingbridges$setWaterPos(@Nullable BlockPos pos);

    /** Remaining ticks until the elephant can look for water again (server-only, not persisted). */
    boolean buildingbridges$hasDrinkCooldown();

    void buildingbridges$setDrinkCooldown(int ticks);

    // ── Herd drinking (server-only — social facilitation, elephants drink together) ──

    /**
     * The water block a nearby herd member is currently drinking from, or null. While set,
     * {@code AMElephantMoveToWaterGoal} bypasses the thirst cooldown + scan throttle, and
     * AM's caravan-follow goal yields the MOVE flag (see {@code AMElephantCaravanMixin} —
     * without that, caravan followers can never run the priority-8 water goals at all).
     */
    @Nullable
    BlockPos buildingbridges$getSocialDrinkHint();

    /**
     * Called on every elephant within {@link #HERD_DRINK_RADIUS} when one starts drinking.
     * Ignored unless the recipient could plausibly join: adult, idle (no target/rider, not
     * sitting), not already drinking/walking to water, and not resting off its own recent
     * completed drink (cooldown above {@link #DRINK_RETRY_COOLDOWN} means a full drink
     * happened recently — that elephant sits this round out, which also terminates the
     * re-broadcast chain).
     */
    void buildingbridges$promptSocialDrink(BlockPos waterPos);

    void buildingbridges$clearSocialDrinkHint();

    /**
     * True while this elephant is drinking, walking to water, or holding a live social
     * prompt — the condition under which caravan-following yields.
     */
    boolean buildingbridges$hasDrinkIntent();

    // ── Mud wallow (BB_IS_DIRTY EDA — drives the client mud-overlay layer) ─────

    /** True while the dirt coat is on. Reads the synced flag — valid on both sides. */
    boolean buildingbridges$isDirty();

    /** Remaining dirt-coat ticks (server-only countdown; used for NBT persistence). */
    int buildingbridges$getDirtyTicks();

    /**
     * Server-side: starts ({@link #DIRTY_DURATION_TICKS}) or clears (0) the dirt coat —
     * sets the countdown and flips the synced flag on the transition. The per-tick
     * countdown itself is internal to the mixin's tick inject.
     */
    void buildingbridges$setDirtyTicks(int ticks);

    // ── Mud stuck/sink (BB_STUCK_IN_MUD EDA — real-time, no lingering) ─────────

    /**
     * Horizontal velocity multiplier applied every tick most of the hitbox rests on mud. Mud is
     * modelled as a purely visual sink (see the mud-sink render mixin) plus this movement
     * clamp — there is no collision/hitbox change, so this multiplier is what actually makes
     * escaping "a lot more difficult." 0.12 lets a determined elephant crawl out over a couple
     * of seconds rather than being permanently glued in place.
     */
    double MUD_STUCK_SPEED_MULT = 0.12D;

    /**
     * How far (blocks) each edge of the hitbox footprint is trimmed inward before the mud
     * support-layer scan in {@code bb$isMostOfHitboxInOrOnMud()}. A literal edge-to-edge scan
     * rounds each edge outward to the next block column whenever it lands past a boundary — for
     * this elephant's 3.1-wide (3.7 tusked) hitbox that inflated the footprint check into needing
     * a 4x4-to-6x6 contiguous mud patch to ever pass. Trimming restores the originally-intended
     * ~3x3 footprint.
     */
    double MUD_FOOTPRINT_INSET = 0.45D;

    /**
     * Minimum fraction of the (inset-trimmed) footprint's sampled columns that must be mud-like
     * for {@code bb$isMostOfHitboxInOrOnMud()} to pass — "most of the hitbox," not literally
     * every column. Lets an elephant standing slightly off-center on a mud patch, or with one
     * foot over a non-mud gap at the fringe, still count as muddy/stuck, while a stance that's
     * mostly on dry ground still doesn't. 0.6 = a clear majority without requiring near-total
     * coverage.
     */
    double MUD_COVERAGE_THRESHOLD = 0.6D;

    /**
     * How deep (blocks) the render mixin sinks the model at full immersion. 0.5 (up from an
     * initial 0.3) so the sink reads clearly on the elephant's ~3.5-block height rather than
     * being nearly imperceptible.
     */
    float MUD_SINK_MAX_OFFSET = 0.5F;

    /**
     * How long (ticks) the client render mixin takes to ease fully in/out of the sink offset —
     * same convention as {@code ElephantMudOverlayLayer}'s coat fade.
     */
    float MUD_SINK_EASE_TICKS = 20.0F;

    /**
     * True exactly while most of the hitbox (see {@link #MUD_COVERAGE_THRESHOLD}) rests on mud
     * this tick — no lingering, unlike {@link #buildingbridges$isDirty()}'s ~50 s coat fade.
     * Synced so the client render mixin can read it; costs nothing idle
     * ({@code SynchedEntityData.set} only broadcasts on a flip).
     */
    boolean buildingbridges$isStuckInMud();

    // ── Trusted players ───────────────────────────────────────────────────────

    /**
     * True if {@code player} owns this elephant (AM's elephant is a single-owner
     * {@code TamableAnimal}, unlike the rhino's multi-player trust list). Delegates to
     * {@code isTame() && isOwnedBy(player)} in the mixin. Young-defense goals use this to
     * skip charging at the elephant's own owner.
     */
    @Override
    boolean buildingbridges$isTrustedPlayer(net.minecraft.world.entity.player.Player player);

    // ── Young-threat detection (ecosystem list + untrusted players) ────────────
    // buildingbridges$isYoungThreat(LivingEntity, EcosystemSpec) is inherited from
    // IPlayerTrustBridge — see that interface for the shared player-vs-species logic.

    // ── Sleep (standing-only night doze) ────────────────────────────────────────

    /** True while the elephant is dozing. Synced — drives the closed-eye texture swap. */
    boolean buildingbridges$isSleeping();

    /** Server-side: start/stop the sleep state. Set by {@code AMElephantSleepGoal}. */
    void buildingbridges$setSleeping(boolean sleeping);

    /**
     * How long (ticks) a calm disturbance (a nearby non-sneaking, non-elephant mover above the
     * noise threshold) holds the elephant awake — "resets the sleep cycle" so it doesn't nod
     * straight back off the instant the noise passes. 200 = 10 seconds. Unlike the rhino's
     * light-sleeper check (which only gates the current instant), elephant disturbance always
     * applies this lock.
     */
    int WAKE_LOCK_TICKS = 200;

    /**
     * How long (ticks) a <b>frightened</b> wake holds the elephant awake — longer than a calm
     * wake since being startled is more alarming than ambient noise. 300 = 15 seconds.
     */
    int FRIGHT_WAKE_LOCK_TICKS = 300;

    /** Remaining ticks the elephant is held awake by a recent disturbance (server-only, not synced). */
    int buildingbridges$getWakeLockTicks();

    /** True while any wake-lock ticks remain. */
    boolean buildingbridges$hasWakeLock();

    /**
     * Server-side: holds the elephant awake for {@code ticks}. Only ever raises the remaining
     * count (mirrors {@code IRhinocerosBridge#buildingbridges$triggerStun}) so a second
     * disturbance during an existing wake window can't shorten it.
     */
    void buildingbridges$setWakeLock(int ticks);

    /**
     * How long (ticks) a startled "reflex swipe" target is allowed to persist before it's
     * automatically released, when there's no calf nearby to justify a full defensive
     * engagement. 100 = 5 seconds — long enough for the startled-trumpet animation to finish
     * and the native melee swing that follows it to land, short enough that the elephant
     * doesn't turn a jump-scare into a manhunt. See {@link #buildingbridges$queueStompReflex}.
     */
    int STOMP_REFLEX_TICKS = 100;

    /**
     * Server-side: a sleeping elephant startled by {@code source} (a {@code fears}-listed
     * species, or a player sneaking too close) sets it as the target — AM's own native combat
     * tick logic takes it from there (trumpet already playing blocks the actual swing from
     * landing until the trumpet animation ends, so the reaction naturally reads as "trumpet,
     * <i>then</i> swipe" with no extra scheduling needed). Unless something else has since
     * replaced the target, it is automatically cleared after {@link #STOMP_REFLEX_TICKS} — a
     * single startled reflex, not a sustained hunt. Callers that instead want a full,
     * non-expiring defensive engagement (a calf is nearby) should call
     * {@code elephant.setTarget(source)} directly instead of this method.
     */
    void buildingbridges$queueStompReflex(LivingEntity source);
}
