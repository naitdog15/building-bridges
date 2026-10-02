package com.temog.notminelegacy.buildingbridges.ecosystem.goal;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;

/**
 * Species-agnostic consumer of {@link EcosystemSpec#isSmallPrey} — mirrors
 * {@link EcosystemThreatTargetGoal}'s constructor-ordering / {@code getFollowDistance()}
 * pattern (see that class's javadoc for why the range re-apply after {@code super(...)} is
 * required) and its policy of re-reading {@link EcosystemLoader} on every candidate check so a
 * datapack reload takes effect without a restart.
 *
 * <p>Intended for species whose {@code small_prey} data has no dedicated native/graft hunt
 * goal of its own — e.g. blue jay's insect diet (fly/dragonfly/cockroach/leafcutter_ant),
 * added in {@code AlexsMobsBluejayPreyMixin} alongside — not replacing — the pre-existing
 * hardcoded Caterpillar/Butterfly/Snail target goals.
 */
public class EcosystemSmallPreyTargetGoal extends NearestAttackableTargetGoal<LivingEntity> {

    /** Resolved once — the mob's own {@code EntityType} id never changes across reloads. */
    @Nullable
    private final ResourceLocation mobTypeId;

    /** Real block-radius search distance, honoured via the {@link #getFollowDistance()} override. */
    private final int scanRange;

    @SuppressWarnings("removal")
    public EcosystemSmallPreyTargetGoal(PathfinderMob mob, int scanRange) {
        super(mob, LivingEntity.class, 10, true, false, null);
        this.mobTypeId = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        this.scanRange = scanRange;
        // See EcosystemThreatTargetGoal's constructor for why targetConditions.range(...) must be
        // re-applied here: the super() call bakes it from getFollowDistance() before this.scanRange
        // is assigned, so the first bake would otherwise silently use 0.
        this.targetConditions.range(scanRange);
        this.targetConditions.selector(this::isEcosystemSmallPrey);
    }

    @Override
    protected double getFollowDistance() {
        return scanRange;
    }

    /**
     * {@code mob.isBaby()} is checked first (cheapest possible reject) before touching the
     * loader at all — juveniles never inherit adult hunt behaviour from {@code small_prey}
     * (unlike {@code juvenile_prey}/{@code young_threats}, which are baby-scoped by design).
     */
    private boolean isEcosystemSmallPrey(LivingEntity target) {
        if (EcosystemTameGuard.isProtectedPet(target)) return false; // never hunt a tamed CAC pet
        if (this.mob.isBaby()) return false;
        EcosystemSpec spec = mobTypeId != null ? EcosystemLoader.get(mobTypeId) : null;
        return spec != null && spec.isSmallPrey(target.getType());
    }
}
