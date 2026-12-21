package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.temog.notminelegacy.buildingbridges.compat.IPlayerTrustBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.UUID;

/**
 * Applied to Naturalist Bear via mixin, exposing taming and temper state to goal classes.
 */
public interface IBearTameCompanion extends IPlayerTrustBridge {
    /**
     * Whether this bear takes part in the bear bridge. Latched once per entity at construction
     * ({@code registerGoals}) from {@code BearConfig.bridgeEnabled()}, so a bear's goals, timers and
     * events always agree for its whole lifetime. Server side only: the field is never set on the
     * client, where this stays {@code true}. Non-bear mobs report {@code true}.
     */
    default boolean buildingbridges$participating() { return true; }

    boolean buildingbridges$isTame();
    boolean buildingbridges$isOrderedToSit();
    UUID buildingbridges$getOwnerUUID();
    void buildingbridges$setOrderedToSit(boolean sit);

    /**
     * {@link IPlayerTrustBridge} implementation, derived entirely from state this interface
     * already exposes — no new storage. A temper 4+ (Aggressive/Enraged) bear trusts nobody,
     * full stop, even its own owner; below that, only the tamed owner is trusted (a wild bear
     * has no owner, so this is always {@code false} for it). This is a read used by the
     * proactive "stranger near my cub" check ({@code NaturalistBearTamedCubGuardGoal}) — it does
     * NOT touch, and is not touched by, the reactive owner-hit-a-cub exception already handled
     * in {@link NaturalistBearProtectCubGoal} (that exception targets the owner regardless of
     * "trust"; this method only decides who counts as a threat before any hit has landed).
     */
    @Override
    default boolean buildingbridges$isTrustedPlayer(Player player) {
        if (buildingbridges$getTemper() >= 4) return false;
        UUID owner = buildingbridges$getOwnerUUID();
        return buildingbridges$isTame() && owner != null && owner.equals(player.getUUID());
    }


    /**
     * 1-in-3 tame roll (server-side). No-ops if already tame or tamer is null.
     * Emits heart particles on success, smoke on failure.
     */
    void buildingbridges$attemptTame(Player tamer);

    /**
     * Returns the current temper (1 = gentle/Winnie-the-Pooh, 5 = permanently enraged).
     * 0 means uninitialised — callers should treat 0 as 1.
     */
    int buildingbridges$getTemper();

    /** Server-side: clamp-sets temper to [1,5]. No-op when temper is locked. */
    void buildingbridges$setTemper(int temper);

    /**
     * Server-side: adjusts temper by delta, clamped to [1,5].
     * No-op when temper is locked (e.g. after cub was killed nearby).
     */
    void buildingbridges$modifyTemper(int delta);

    /** True when temper is permanently locked at 5 (cub was killed nearby). */
    boolean buildingbridges$isTemperLocked();

    /** Server-side: forces temper to 5 and locks it permanently. */
    void buildingbridges$lockTemper();

    /**
     * Server-side: sets temper to 5 via a cub-related event (birthing or proximity).
     * Unlike lockTemper(), this does NOT lock — the bear can be calmed again with honey.
     * No-ops on tamed bears (they are capped at 3).
     */
    void buildingbridges$setCubProtective();

    /**
     * Returns true while the bear has honey residue on its snout — set after eating honey,
     * cleared after ~30 s. Synced to the client so the render layer can read it.
     */
    boolean buildingbridges$isHoneyed();

    /**
     * Server-side: marks the bear as honeyed, resets the cleanup countdown,
     * and emits brief happy-villager particles.
     */
    void buildingbridges$triggerHoneyed();

    /**
     * Server-side: silently marks the bear as honeyed and starts the countdown timer
     * WITHOUT emitting happy-villager particles. Use at the start of the eating animation
     * so the honey overlay is visible from the first eat frame; the full
     * {@link #buildingbridges$triggerHoneyed()} (with particles) is called once the bear
     * finishes eating. No-op if IS_HONEYED is already true (avoid resetting mid-countdown).
     */
    void buildingbridges$primeHoneyed();

    /**
     * Server-side: opens a ~10 s window where the owner safety-net is bypassed,
     * allowing a tamed bear to retaliate against its owner for attacking a cub.
     * Ownership is never removed; the bear returns to normal loyalty after the window.
     */
    void buildingbridges$startCubProtect();

    /** True while the bear has berry residue on its snout (after eating berries). Synced. */
    boolean buildingbridges$isBerried();

    /** Server-side: marks the bear as berried, resets the cleanup countdown. */
    void buildingbridges$triggerBerried();

    /** True while the grab-swipe animation window is active (~6 ticks). Synced. */
    boolean buildingbridges$isGrabbing();

    /** Server-side: starts the grab animation window (auto-clears after ~6 ticks). */
    void buildingbridges$setGrabbing(boolean grab);

    /**
     * Stable per-entity boldness personality (0.0–1.0), derived from UUID.
     * Low → only sniffs; high → approaches and grabs.
     */
    float buildingbridges$getBoldness();

    /**
     * Called after eating honey (DevourHoneyGoal) or berries (GroundFoodGoal) to accumulate
     * soothe progress on an Aggressive (level 4) bear. Each call increments the counter; once a
     * random threshold (6–10, rolled on entering level 4) is reached, the bear drops to Wary (3)
     * with happy-villager particles. No-op when Enraged (locked) or not at level 4.
     */
    void buildingbridges$honeyTribute();

    /**
     * Server-side: immediately clears both honey and berry residue from the bear
     * (zeroes countdown timers, clears IS_HONEYED / IS_BERRIED synced flags).
     * Called when a player washes the bear with Supplementaries soap.
     */
    void buildingbridges$washClean();

    /**
     * Server-side: marks that the next honey the bear eats came from a beehive raid rather
     * than being dropped by a player. Starts a 200-tick window; if the bear eats honey
     * during that window, taming is suppressed. Auto-expires as a safety net.
     */
    void buildingbridges$markWildHoney();

    /**
     * Returns true if a wild-honey window is active (see {@link #buildingbridges$markWildHoney()}).
     * Consuming this flag (calling from devour) should also clear it via markWildHoney(0).
     */
    boolean buildingbridges$isWildHoneyPending();

    /** Clears the wild-honey flag immediately (call after consuming it in devour). */
    void buildingbridges$clearWildHoney();

    /**
     * True while the bear is actively scavenging a beehive at close range — drives the
     * right-paw "fetching" animation (adult: BearModel mixin; cub: BabyBearModel). Synced.
     * Managed by {@link NaturalistBearBeehiveRaidGoal} for the duration of the raid dwell.
     */
    boolean buildingbridges$isRaiding();

    /** Server-side: toggles the beehive-scavenge animation state (no auto-clear; the goal owns it). */
    void buildingbridges$setRaiding(boolean raiding);

    /**
     * True while both bears are locked in a territorial standoff AND are within
     * the close-combat proximity range (≤4 blocks). Synced to client — the rearing
     * animation in {@code NaturalistBearModelMixin} blends in/out based on this flag.
     * Driven by the per-tick proximity check in {@code aiStep}; cleared immediately
     * when the standoff ends or the bears separate.
     */
    boolean buildingbridges$isStandoff();

    /** Server-side: sets the standoff flag directly (used internally by aiStep). */
    void buildingbridges$setStandoff(boolean standoff);

    /**
     * Server-side: records this bear's standoff opponent (BlueCorner → RedCorner pairing).
     * Passing {@code null} clears the pairing AND immediately sets IS_STANDOFF to false.
     * Only the two paired bears (initiator and target) participate in one standoff.
     * Not synced — the synced {@link #buildingbridges$isStandoff()} flag drives the client.
     */
    void buildingbridges$setStandoffOpponent(net.minecraft.world.entity.LivingEntity opponent);

    /**
     * True if this bear is already paired in a standoff (has a non-null opponent).
     * Used by {@link NaturalistBearStandoffGoal} to enforce the 1-versus-1 rule —
     * a bear already in a fight cannot be pulled into a second one.
     */
    boolean buildingbridges$hasStandoffPartner();

    /**
     * The bear this one is currently paired with in a standoff, or {@code null} if unpaired.
     * Used by {@link NaturalistBearStandoffGoal}'s accept-path: when an initiator pairs this
     * bear, this bear's own goal reads the partner here and starts its scripted side of the
     * fight (so BOTH bears are frozen + reared + trading capped blows, not just the initiator).
     */
    net.minecraft.world.entity.LivingEntity buildingbridges$getStandoffPartner();

    /**
     * Remaining ticks of the post-hunt cooldown. While > 0, prey-targeting goals will not fire.
     * Set automatically when the bear kills a prey-list entity; ticks down in aiStep.
     */
    int buildingbridges$getHuntCooldown();

    /**
     * Sets a shorter hunt cooldown (~1/3 of the full cooldown) for a failed fish-hunt attempt
     * (fish died before the bear caught it, surfaced empty-handed) so the bear doesn't
     * immediately retry the same school.
     */
    void buildingbridges$markFailedHunt();

    /**
     * True when the mounted-attack cooldown has expired and the bear is ready to swipe again.
     * The cooldown is 20 ticks (1 second) and is set by {@link #buildingbridges$performMountedAttack}.
     */
    boolean buildingbridges$isMountedAttackReady();

    /**
     * Server-side: bear performs a full-force swipe at the given target — applies the bear's
     * ATTACK_DAMAGE attribute with added knockback, plays the grab animation (IS_GRABBING →
     * "animation.sf_nba.bear.attack"), and starts a 20-tick cooldown.
     * Called by NaturalistBearMountedAttackEvents when the rider presses LMB on a mob.
     */
    void buildingbridges$performMountedAttack(net.minecraft.world.entity.Entity target);

    /**
     * True while the bear is carrying foraged food to hand to a cub (see the deliver branch of
     * {@link NaturalistBearGroundFoodGoal}). While set, the taming mixin's force-eat and stuck-food
     * recovery leave the carried MAINHAND food alone so it reaches the cub instead of being eaten.
     */
    boolean buildingbridges$isFeedingCub();

    /** Server-side: toggles the carry-food-to-cub suppression (the feed goal owns it). */
    void buildingbridges$setFeedingCub(boolean feeding);

    /**
     * True while {@link NaturalistBearFishHuntGoal} is swimming for / carrying a caught fish.
     * While set, the taming mixin's ambient force-eat leaves the carried MAINHAND fish alone
     * so it reaches dry land before the bear eats it (the eat animation can't play underwater).
     */
    boolean buildingbridges$isFishHunting();

    /** Server-side: toggles the fish-hunt force-eat suppression (the fish-hunt goal owns it). */
    void buildingbridges$setFishHunting(boolean hunting);

    /**
     * Server-side: applies the standard post-hunt satiation cooldown (same window a prey kill
     * grants), so a bear that catches a fish won't immediately hunt again. Used by
     * {@link NaturalistBearFishHuntGoal} since it removes the fish directly rather than via combat.
     */
    void buildingbridges$markHunted();

    /**
     * Server-side: ejects {@code stack} exactly the way native {@code Bear.hurt()} spits its held
     * item — spawned at mouth height in the bear's look direction, 80-tick pickup delay, thrower set
     * to this bear, with the {@code BEAR_SPIT} sound. Used by {@link NaturalistBearFishHuntGoal} to
     * drop a carried catch with the bear's natural spit-out motion/sound instead of a plain
     * {@code spawnAtLocation} at its feet. Does NOT touch MAINHAND — the caller clears it. No-op on
     * the client or for an empty stack.
     */
    void buildingbridges$spitOut(net.minecraft.world.item.ItemStack stack);

    /**
     * True while the fish-hunt goal is actively diving DOWN to a fish. Read by
     * {@link NaturalistBearFloatGoal} to stand down its buoyancy jump so the bear can sink —
     * without this the float goal pins the bear to the surface and it can never reach prey below.
     * Set only during the descent/grab; cleared the moment the bear starts heading back up.
     */
    boolean buildingbridges$isDiving();

    /** Server-side: toggles the dive-float-suppression flag (the fish-hunt goal owns it). */
    void buildingbridges$setDiving(boolean diving);

    /**
     * True while the fish-hunt goal is in the APPROACH phase — floating at the water surface
     * and moving horizontally to a position above the fish target.  Read by
     * {@link NaturalistBearFloatGoal} to allow FloatGoal to fire in open water (suppressed
     * normally so bears wade rather than skate).  Cleared once the bear commits to a dive or
     * returns to shore.
     */
    boolean buildingbridges$isApproachingFish();

    /** Server-side: toggles the surface-approach flag (the fish-hunt goal owns it). */
    void buildingbridges$setApproachingFish(boolean approaching);

    /**
     * Server-side: swaps the bear between its ground navigation/move-control and a vanilla water
     * swimming pair ({@link net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation} +
     * {@link net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl}). The fish-hunt goal
     * turns swim mode ON while the bear is in water so it pathfinds and swims in true 3D toward the
     * fish (down to it) instead of sinking; OFF when back on land. Lazy, idempotent, auto-restored.
     */
    void buildingbridges$setSwimmingMode(boolean swim);

    // ----------------------------------------------------------------
    //  Den / cave home
    // ----------------------------------------------------------------

    /**
     * True if this bear has a real cave den assigned ({@code denPos != null}).
     * Roaming wild bears and tamed bears return {@code false} — they have a home anchor
     * ({@link #buildingbridges$hasHome}) but no actual den structure.
     */
    boolean buildingbridges$hasDen();

    /**
     * True if this bear has a territory home anchor set. Always true for any bear that has been
     * anchored — den bears, roamers, and tamed bears all have a home pos. Only false for a brand-new
     * bear whose first-aiStep scan hasn't run yet (extremely brief window).
     */
    boolean buildingbridges$hasHome();

    /**
     * The bear's territory home anchor, or {@code null} in the brief window before first-tick
     * anchoring. Den bears: equals {@link #buildingbridges$getDenPos()}. Roamers and tamed bears:
     * spawn/tame position. Used by {@link NaturalistBearReturnHomeGoal} and {@code restrictTo}.
     */
    BlockPos buildingbridges$getHomePos();

    /**
     * The bear's den entrance position, or {@code null} if none assigned.
     * Always guard with {@link #buildingbridges$hasDen()} before use.
     */
    BlockPos buildingbridges$getDenPos();

    /**
     * Server-side: records a den position for this bear. Called by the bear-cave worldgen/
     * spawn code when a wild bear is assigned to a cave. Clears automatically on tame.
     */
    void buildingbridges$setDenPos(BlockPos pos);

    /**
     * Server-side: removes the den association. Called on tame and available to worldgen
     * code if a den structure is destroyed or the bear is relocated.
     */
    void buildingbridges$clearDen();

    /**
     * Server-side: called from the WebBlock mixin once per tick the bear is standing in a cobweb
     * at {@code pos}. Tracks how long the bear has been stuck; once past the configured threshold,
     * has a per-tick chance to break the cobweb so the bear can push free. Default no-op.
     */
    default void buildingbridges$tickCobwebContact(Level level, BlockPos pos) {}

    /**
     * Dev/command override: sets temper to [1–5] regardless of lock state or tame cap.
     * Clears the grief lock and resets the grief-timer so normal temper logic resumes.
     * Setting to 5 produces Protective (unlocked); Enraged (locked 5) is only applied
     * by the normal game mechanics (cub death, etc.).
     */
    void buildingbridges$forceTemper(int level);

    // ── Dominance ──────────────────────────────────────────────────────────────

    /**
     * True when this bear has won its most recent territorial standoff.
     *
     * <p>Two bears with <em>matching</em> dominance (both {@code true} or both {@code false})
     * engage in standoffs at normal rate.  Bears with <em>mismatched</em> dominance will not
     * standoff — the dominant bear won't deign to challenge a non-dominant one.  The only
     * exception is a rare underdog challenge: a non-dominant bear may occasionally attempt to
     * take on the dominant bear.
     *
     * <p>Persisted in NBT as {@code BB_BearDominance}.  Default {@code false}.
     */
    boolean buildingbridges$hasDominance();

    /**
     * Server-side: sets the dominance flag.
     * Called by {@link NaturalistBearStandoffGoal} — winner receives {@code true}, loser
     * receives {@code false}.  Cleared on tame (tamed bears have no territory to defend).
     */
    void buildingbridges$setDominance(boolean dominant);

    // ── Post-standoff protection ───────────────────────────────────────────────

    /**
     * True while the bear is performing the post-water body shake.
     * Synced to the client — the model mixin reads this to apply the zRot roll pose to
     * the body and head_rot bones.  Set by the server when the bear exits water and stops
     * pathfinding on solid ground; clears automatically after ~2 s (40 ticks).
     */
    boolean buildingbridges$isShaking();

    /**
     * Remaining ticks of post-standoff damage protection.  While &gt; 0, the
     * {@link com.temog.notminelegacy.buildingbridges.events.NaturalistBearStandoffEvents}
     * handler floors incoming damage just as it does during an active standoff.
     * This prevents a targeting goal that re-acquires the bear in the same tick
     * the standoff ends from landing a lethal melee blow on the 2-HP loser.
     */
    int buildingbridges$getPostStandoffProtectionTicks();

    /**
     * Server-side: starts (or refreshes) the post-standoff protection window.
     * Typically called for both bears in {@link com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearStandoffGoal#stop}.
     */
    void buildingbridges$startPostStandoffProtection(int ticks);

    // ── Forage break-off ───────────────────────────────────────────────────────

    /**
     * True while the bear is in a "break off combat to eat" window — it dropped its combat target
     * to go grab nearby honey/food. While set, on-sight aggro goals ({@code ThreatTargetGoal},
     * {@code FoodRaidTargetGoal}) stand down so it can actually reach the item before re-aggroing.
     * The window is opened at a very low per-second chance in aiStep and expires on its own.
     */
    boolean buildingbridges$isForagingBreakoff();

    // ── Sleep wake lock ────────────────────────────────────────────────────────

    /**
     * True for a short window after the bear (or a nearby cub) was struck — forces the sleep goal
     * to release so a napping bear actually wakes when hit, even if it isn't going to retaliate
     * (e.g. a temper 1-2 bear that only escalates its temper). Ticks down in aiStep.
     */
    boolean buildingbridges$isWakeLocked();

    /** Server-side: sets/refreshes the wake-lock window (ticks). Set by {@code NaturalistBearHurtEvents}. */
    void buildingbridges$setWakeLock(int ticks);

    // ── Shear cooldown ─────────────────────────────────────────────────────────

    /**
     * Remaining ticks before the bear can be sheared again (~5 min after a successful shear).
     * Owned by {@code NaturalistBearTamingMixin} (dispatches onto vanilla {@code Mob}, ticked
     * down in {@code aiStep}); read/written from {@code NaturalistBearMergedOverridesMixin}'s
     * {@code mobInteract} merge (a separate mixin class scoped directly to the Bear target, since
     * that merge cannot reach a {@code @Unique} field declared in a different mixin class) via
     * this interface bridge.
     */
    int buildingbridges$getShearCooldown();

    /** Server-side: sets the shear cooldown (ticks). */
    void buildingbridges$setShearCooldown(int ticks);

    // ── Steering / cub-protect bridges (same split-mixin rationale as shear cooldown above) ────

    /**
     * True during a temper-2 rider's "cooperative" steering window (see IS_STEER_COOP). Read by
     * {@code NaturalistBearMergedOverridesMixin}'s {@code getControllingPassenger} merge.
     */
    boolean buildingbridges$isSteerCooperative();

    /**
     * Remaining ticks of the post-owner-hit-a-cub retaliation window (see
     * {@link #buildingbridges$startCubProtect()}). Read by {@code NaturalistBearMergedOverridesMixin}'s
     * {@code doHurtTarget} merge to decide whether the owner-damage-immunity exception applies.
     */
    int buildingbridges$getCubProtectTicks();
}
