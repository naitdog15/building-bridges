package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Alligator;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.AlligatorPlayerHuntGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.AlligatorTamedMonsterDefenseGoal;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;

/**
 * Widens Alligator's player-hunting from native's water-ambush-only goal to AM Crocodile's
 * unconditional 80-block hunt, and adds a tamed-vs-hostile-monster auto-defense goal (Crocodile
 * parity) — both per explicit user sign-off (see {@code AlligatorPlayerHuntGoal}'s own javadoc;
 * this is a deliberate difficulty change, not a default to graft onto other species silently).
 *
 * <p>The native goal being replaced is a plain vanilla {@code NearestAttackableTargetGoal<Player>},
 * indistinguishable by class from Alligator's OTHER native target goals
 * ({@code NearestAttackableTargetGoal<LivingEntity>} for nest-defense and hostile-tag hunting)
 * except by its generic {@code targetType} field — a {@code protected final} field on the vanilla
 * class, read here via one-time reflection (goal removal happens once at entity construction, not
 * a hot path) rather than an access transformer, since a single non-hot-path field read doesn't
 * justify an SRG-name lookup.
 *
 * <p>Fourth soft-target mixin on this exact class ({@code extends Animal}), alongside
 * {@code NaturalistAlligatorBridgeMixin}, {@code NaturalistAlligatorSwimMixin}, and
 * {@code NaturalistAlligatorCombatMixin} — the "N soft-target mixins on one class" pattern was
 * already precedented safe at 2 (see {@code NaturalistAlligatorSwimMixin}'s own javadoc) and
 * generalizes cleanly since Mixin merges each class's uniquely-named {@code @Unique} members
 * independently.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Alligator")
public abstract class NaturalistAlligatorTargetOverhaulMixin extends Animal {

    protected NaturalistAlligatorTargetOverhaulMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void bb$overhaulTargets(CallbackInfo ci) {
        Alligator self = (Alligator) (Object) this;
        this.targetSelector.removeAllGoals(NaturalistAlligatorTargetOverhaulMixin::bb$isNativePlayerHuntGoal);
        this.targetSelector.addGoal(2, new AlligatorPlayerHuntGoal(self));
        this.targetSelector.addGoal(4, new AlligatorTamedMonsterDefenseGoal(self));
    }

    private static boolean bb$isNativePlayerHuntGoal(Goal goal) {
        if (!(goal instanceof NearestAttackableTargetGoal<?> targetGoal)) return false;
        try {
            Field field = NearestAttackableTargetGoal.class.getDeclaredField("targetType");
            field.setAccessible(true);
            return field.get(targetGoal) == Player.class;
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }
}
