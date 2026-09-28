package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CatCockroachHuntGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CatCockroachHunter;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachSpiderPredation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;

/**
 * Feature 3 (cat hunt) session state — plan §1/§4.2. Targets vanilla {@code Cat}; declares its own
 * {@code extends TamableAnimal} pseudo-superclass purely for compile-time field/constructor access
 * (the same convention {@code AlexsMobsCockroachMovementStateMixin}/{@code NaturalistAlligatorStateMixin}
 * use), not a real inheritance change. The {@link CatCockroachHunter} field and its three interface
 * methods were SCAFFOLD-created and fully implemented already (they are trivial and every other lane
 * depends on their exact shape); this lane (LANE-THREATS+CATS) owns the {@code registerGoals} TAIL
 * inject that actually gives cats a {@link CatCockroachHuntGoal} at priority 10, and the
 * {@code @Shadow} it needs to know whether the cat's own {@code TemptGoal} is currently running.
 */
@Mixin(Cat.class)
public abstract class CatCockroachHuntMixin extends TamableAnimal implements CatCockroachHunter {

    /** Priority 10 — above {@code WaterAvoidingRandomStrollGoal}(11)/{@code LookAtPlayerGoal}(12),
     *  tying {@code BreedGoal}(10), below everything a cat actually "does" (plan §1: "it only runs
     *  when the cat has nothing else to do"). */
    @Unique
    private static final int BUILDINGBRIDGES_CAT_HUNT_GOAL_PRIORITY = 10;

    @Unique
    @Nullable
    private LivingEntity buildingbridges$huntedCockroach;

    /** Vanilla Cat's own tempt goal (food-following); {@code null} until {@code registerGoals} runs.
     *  {@link CatCockroachHuntGoal} reads this only through the {@code BooleanSupplier} passed into
     *  its constructor below, never a {@code @Shadow} of its own. */
    @Shadow
    @Nullable
    private TemptGoal temptGoal;

    protected CatCockroachHuntMixin(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
    }

    /**
     * Plan §4.2: only registers the hunt goal when Alex's Mobs' cockroach class actually resolves
     * (the same {@code getCockroachClass() != null} guard {@code SpiderCockroachPredationMixin}'s
     * own {@code registerGoals} TAIL uses) — without Alex's Mobs loaded there is nothing to hunt,
     * and this mixin must not import the cockroach class itself either way.
     */
    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$registerCockroachHunt(CallbackInfo ci) {
        if (CockroachSpiderPredation.getCockroachClass() != null) {
            this.goalSelector.addGoal(BUILDINGBRIDGES_CAT_HUNT_GOAL_PRIORITY,
                    new CatCockroachHuntGoal((Cat) (Object) this,
                            () -> this.temptGoal != null && this.temptGoal.isRunning()));
        }
    }

    @Override
    public boolean buildingbridges$isHuntingCockroach() {
        return this.buildingbridges$huntedCockroach != null && this.buildingbridges$huntedCockroach.isAlive();
    }

    @Override
    @Nullable
    public LivingEntity buildingbridges$getHuntedCockroach() {
        return this.buildingbridges$huntedCockroach;
    }

    @Override
    public void buildingbridges$setHuntedCockroach(@Nullable LivingEntity roach) {
        this.buildingbridges$huntedCockroach = roach;
    }
}
