package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Alligator;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;

/**
 * Tamed Alligator auto-targets nearby hostile Monsters (Creeper excluded), matching
 * {@code EntityCrocodile}'s own tamed-defense targetSelector goal (priority 6 there; registered
 * at priority 4 here by {@code NaturalistAlligatorTargetOverhaulMixin} — Alligator's own priority
 * 4 was free).
 */
public class AlligatorTamedMonsterDefenseGoal extends NearestAttackableTargetGoal<Monster> {

    private final Alligator alligator;

    public AlligatorTamedMonsterDefenseGoal(Alligator alligator) {
        super(alligator, Monster.class, 10, true, false, target -> target.isAlive() && !(target instanceof Creeper));
        this.alligator = alligator;
    }

    @Override
    public boolean canUse() {
        return !alligator.isBaby()
                && ((INaturalistAlligatorBridge) alligator).buildingbridges$isTame()
                && super.canUse();
    }
}
