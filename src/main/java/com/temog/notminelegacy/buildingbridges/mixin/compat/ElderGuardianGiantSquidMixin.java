package com.temog.notminelegacy.buildingbridges.mixin.compat;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Guardian.class)
public abstract class ElderGuardianGiantSquidMixin extends Monster {

    protected ElderGuardianGiantSquidMixin(EntityType<? extends Monster> type, Level level) {
        super(type, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addGiantSquidTarget(CallbackInfo ci) {
        if (!((Object)this instanceof ElderGuardian)) return;
        try {
            @SuppressWarnings("unchecked")
            Class<? extends LivingEntity> squidClass = (Class<? extends LivingEntity>)
                Class.forName("com.github.alexthe666.alexsmobs.entity.EntityGiantSquid");
            this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(
                (ElderGuardian)(Object)this, squidClass, true));
        } catch (ClassNotFoundException ignored) {
        }
    }
}
