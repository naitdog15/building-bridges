package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityTasmanianDevil;
import com.github.alexthe666.citadel.animation.IAnimatedEntity;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * Thin trigger-only goal: gives AM's Tasmanian Devil an autonomous reason to howl at a nearby
 * {@code repels}-listed hostile, instead of the native howl only ever firing from a player
 * hand-feeding {@code alexsmobs:tasmanian_devil_howling_foods} (see {@code
 * EntityTasmanianDevil#mobInteract} — a social/happy howl with no relation to threats at all).
 *
 * <p>Recon digest ("repel-scavtargets"): the {@code repels} semantics (target-clear + flee-nudge,
 * zero damage) already exist verbatim in {@code EntityTasmanianDevil.tick()}'s private {@code
 * scareMobsTime} loop the moment {@code ANIMATION_HOWL} has been playing more than 3 ticks —
 * scoped to {@code Monster.class} within a 16x8x16 box, which is a complete superset of every
 * entry in {@code tasmanian_devil.json}'s {@code repels} list (zombie/husk/drowned/skeleton/
 * stray/spider/cave_spider/creeper/zombie_villager are all {@code Monster} subclasses). The ONLY
 * gap the digest found is autonomy: nothing ever starts the howl on its own. This class is
 * exactly that missing trigger and nothing more — reimplementing the clear+nudge here (e.g. via
 * {@link com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemRepelGoal}, the
 * general-purpose consumer built for skunk, which has no native equivalent) would just fight the
 * native pass for the same targets on the same tick, and {@code scareMobsTime}'s {@code
 * Monster.class} scope has no exclusion API to coordinate against externally anyway.
 *
 * <p>{@link Goal.Flag#LOOK} only — this goal never moves the devil itself, it only starts the
 * animation. {@code EntityTasmanianDevil.setAnimation(ANIMATION_HOWL)} itself forces {@code
 * setSitting(true)} as a side effect (see its overridden {@code setAnimation}), so claiming
 * {@code MOVE} here would just create a conflict with whatever the devil was already doing
 * instead of adding anything useful.
 *
 * <p>Priority 2 — shares the native {@code TemptGoal}'s slot (mutually exclusive in practice: for
 * both to want to act, a devil would need to be mid-howl food-taming AND spotting a threat in the
 * same instant) and sits below the native {@code MeleeAttackGoal} at priority 1, so an
 * already-fighting devil is never interrupted mid-combat just to howl instead.
 *
 * <p>One-shot trigger shape: {@link #canUse()} gates on animation/cooldown/proximity and {@link
 * #canContinueToUse()} always returns {@code false}, so the goal fires {@link
 * EntityTasmanianDevil#setAnimation} exactly once per activation and steps out of the way — the
 * native {@code tick()} owns everything for the ~36 ticks that follow entirely unaided.
 */
public class AMTasmanianDevilHowlGoal extends Goal {

    /** Matches the digest's "~10 blocks" trigger radius. */
    private static final double SCAN_RADIUS = 10.0D;

    /** Per-devil cooldown floor; matches the digest's "150-250 tick" recommendation. */
    private static final int MIN_COOLDOWN_TICKS = 150;

    /** Random spread added on top of {@link #MIN_COOLDOWN_TICKS} (150 + [0,100] = 150-250). */
    private static final int COOLDOWN_SPREAD_TICKS = 101;

    private final EntityTasmanianDevil devil;

    /** Resolved once at construction; re-used every {@link #spec()} call as the loader key. */
    @Nullable
    private final ResourceLocation devilTypeId;

    /** devil.tickCount gate set after every howl trigger, whether or not a threat remains nearby. */
    private int cooldownUntil = 0;

    public AMTasmanianDevilHowlGoal(EntityTasmanianDevil devil) {
        this.devil = devil;
        this.devilTypeId = ForgeRegistries.ENTITY_TYPES.getKey(devil.getType());
        this.setFlags(EnumSet.of(Flag.LOOK));
    }

    /**
     * Re-fetched every call rather than cached on the instance — the ecosystem loader re-parses
     * all specs on every datapack reload, and a cached reference would silently keep serving a
     * stale (or since-deleted) {@link EcosystemSpec}.
     */
    @Nullable
    private EcosystemSpec spec() {
        return devilTypeId != null ? EcosystemLoader.get(devilTypeId) : null;
    }

    @Override
    public boolean canUse() {
        if (devil.level().isClientSide()) return false;
        if (devil.tickCount < cooldownUntil) return false;
        // Never interrupt an animation already in progress (including a howl already underway,
        // whether from this goal or the native food-tame path) — matches the native gate the
        // vanilla mobInteract howl trigger itself already applies.
        if (devil.getAnimation() != IAnimatedEntity.NO_ANIMATION) return false;

        EcosystemSpec spec = spec();
        if (spec == null || spec.repels.isEmpty()) return false;

        return !devil.level().getEntitiesOfClass(LivingEntity.class,
                devil.getBoundingBox().inflate(SCAN_RADIUS),
                e -> e != devil && e.isAlive() && spec.isRepelTarget(e.getType()))
            .isEmpty();
    }

    @Override
    public boolean canContinueToUse() {
        // One-shot — see class javadoc: the trigger fires once in start() and the native
        // scareMobsTime loop takes over unaided for the following ~36 ticks.
        return false;
    }

    @Override
    public void start() {
        devil.setAnimation(EntityTasmanianDevil.ANIMATION_HOWL);
        cooldownUntil = devil.tickCount + MIN_COOLDOWN_TICKS + devil.getRandom().nextInt(COOLDOWN_SPREAD_TICKS);
    }
}
