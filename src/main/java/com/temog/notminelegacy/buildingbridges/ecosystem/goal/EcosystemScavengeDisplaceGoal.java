package com.temog.notminelegacy.buildingbridges.ecosystem.goal;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

/**
 * Species-agnostic consumer of the {@code scavenge_targets} ecosystem relationship: {@code self}
 * displaces a listed scavenger from a nearby dropped-meat item instead of hunting either the
 * scavenger or the meat itself (lion kleptoparasitism — chasing vultures/crows off a kill it
 * didn't even make).
 *
 * <p>Recon digest ("repel-scavtargets"): Lion has zero native machinery for this — no target
 * selector goal, no field, no interface implementation touches dropped meat, carcasses, or the
 * scavengers at all; the doc-only kleptoparasitism blurb in {@code lion.json} was entirely
 * aspirational before this class. (The digest also flags that {@code LionPreyGoal}, a
 * fully-written pursuit/attack/roar goal sitting in upstream {@code Lion.java}, is dead code —
 * {@code registerGoals()} never adds it — so there is no live native roar hook to piggyback on
 * either; the {@code displaceCue} passed in at the attach site plays {@code LION_ROAR} itself as
 * a borrowed asset, not a native hook.)
 *
 * <p>"Meat item" eligibility deliberately mirrors AM's own {@code EntityTasmanianDevil.isFood}/
 * {@code canTargetItem} predicate ({@code getFoodProperties() != null && isMeat()}) rather than a
 * data tag — the digest confirmed no generic meat item tag exists anywhere under
 * {@code data/buildingbridges/tags/items/} in this repo, so the runtime {@code FoodProperties}
 * check is the only species-agnostic signal available without inventing a tag purely for this
 * one goal.
 *
 * <p>Lives in the mod-import-free {@code ecosystem.goal} package like {@link EcosystemRepelGoal},
 * whose {@link EcosystemRepelGoal#displace} this class calls directly rather than duplicating —
 * same target-clear + {@code LandRandomPos} flee-nudge mechanics, same rationale.
 *
 * <p>{@link Goal.Flag#LOOK} only, one-shot canUse()/start() shape, ~200-tick cooldown after a
 * landed displacement — all identical to {@link EcosystemRepelGoal} for the same reasons (see its
 * class javadoc); the only structural difference is the two-stage proximity gate below.
 */
public class EcosystemScavengeDisplaceGoal extends Goal {

    /** Meat items further than this from self are never considered "self's kill/carcass" to guard. */
    private static final double ITEM_SCAN_RADIUS = 10.0D;

    /** A scavenger must be within this distance of the meat item itself (not of self) to be displaced. */
    private static final double SCAVENGER_SCAN_RADIUS = 6.0D;

    /** Cooldown after a landed displacement, so the same scavenger isn't re-cleared every tick. */
    private static final int COOLDOWN_TICKS = 200;

    private final Mob self;

    /** Fired once per activation (not once per scavenger) — null for species with no flavour cue. */
    @Nullable
    private final Runnable displaceCue;

    /** Resolved once at construction; re-used every {@link #spec()} call as the loader key. */
    @Nullable
    private final ResourceLocation selfTypeId;

    /** self.tickCount gate set after each landed displacement. */
    private int cooldownUntil = 0;

    /** Scavengers found by {@link #canUse()}, consumed and cleared by {@link #start()} the same tick. */
    private List<PathfinderMob> pendingScavengers = Collections.emptyList();

    public EcosystemScavengeDisplaceGoal(Mob self, @Nullable Runnable displaceCue) {
        this.self = self;
        this.displaceCue = displaceCue;
        this.selfTypeId = ForgeRegistries.ENTITY_TYPES.getKey(self.getType());
        this.setFlags(EnumSet.of(Flag.LOOK));
    }

    /**
     * Re-fetched every call rather than cached on the instance — the ecosystem loader re-parses
     * all specs on every datapack reload, and a cached reference would silently keep serving a
     * stale (or since-deleted) {@link EcosystemSpec}.
     */
    @Nullable
    private EcosystemSpec spec() {
        return selfTypeId != null ? EcosystemLoader.get(selfTypeId) : null;
    }

    /** Mirrors {@code EntityTasmanianDevil.isFood}/{@code canTargetItem} — see class javadoc. */
    private static boolean isMeat(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem().getFoodProperties() != null
                && stack.getItem().getFoodProperties().isMeat();
    }

    @Override
    public boolean canUse() {
        if (self.level().isClientSide()) return false;
        if (self.tickCount < cooldownUntil) return false;

        EcosystemSpec spec = spec();
        if (spec == null || spec.scavengeTargets.isEmpty()) return false;

        List<ItemEntity> meatNearby = self.level().getEntitiesOfClass(ItemEntity.class,
                self.getBoundingBox().inflate(ITEM_SCAN_RADIUS),
                item -> item.isAlive() && isMeat(item.getItem()));
        if (meatNearby.isEmpty()) return false;

        // First meat item that actually has a scavenger camped on it wins — matches the digest's
        // "item proximity gate, then scavenger proximity to THAT item" two-stage design; self
        // doesn't need to have dropped the meat itself, only to be defending it opportunistically.
        for (ItemEntity meat : meatNearby) {
            List<PathfinderMob> scavengers = self.level().getEntitiesOfClass(PathfinderMob.class,
                    meat.getBoundingBox().inflate(SCAVENGER_SCAN_RADIUS),
                    m -> m != self && m.isAlive() && spec.isScavengeTarget(m.getType()));
            if (!scavengers.isEmpty()) {
                pendingScavengers = scavengers;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean canContinueToUse() {
        // One-shot — see EcosystemRepelGoal's identical rationale: the whole displacement happens
        // in start(), so there is nothing left to sustain across ticks.
        return false;
    }

    @Override
    public void start() {
        List<PathfinderMob> scavengers = pendingScavengers;
        pendingScavengers = Collections.emptyList();

        boolean displacedAny = false;
        for (PathfinderMob scavenger : scavengers) {
            if (!scavenger.isAlive()) continue; // may have died/left between canUse() and start()
            EcosystemRepelGoal.displace(scavenger, self.position());
            displacedAny = true;
        }
        if (!displacedAny) return;

        if (displaceCue != null) displaceCue.run();
        cooldownUntil = self.tickCount + COOLDOWN_TICKS;
    }
}
