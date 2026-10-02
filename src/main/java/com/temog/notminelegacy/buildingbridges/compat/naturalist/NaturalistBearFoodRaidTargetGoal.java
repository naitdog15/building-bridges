package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.UUID;

/**
 * Bears target any nearby LivingEntity carrying a bear_food_item.
 *
 * <p>Neutral species (own species, allied species) are excluded via the ecosystem spec so
 * e.g. AM Grizzly Bears carrying fish are never treated as food competitors. The neutral
 * set is a pre-resolved {@code HashSet} — one O(1) contains check per candidate.
 *
 * <p>The owner of a tamed bear is always excluded from targeting.
 */
public class NaturalistBearFoodRaidTargetGoal extends NearestAttackableTargetGoal<LivingEntity> {

    @SuppressWarnings("removal")
    public NaturalistBearFoodRaidTargetGoal(Mob bear, IBearTameCompanion tame) {
        super(bear, LivingEntity.class, 10, true, false, makePredicate(bear, tame));
    }

    // Static factory so bearTypeId is resolved once before the lambda is captured,
    // without violating Java's "super() must be first statement" rule.
    @SuppressWarnings("removal")
    private static java.util.function.Predicate<LivingEntity> makePredicate(Mob bear, IBearTameCompanion tame) {
        // Resolved once per goal instance — bear.getType() never changes.
        final ResourceLocation bearTypeId = ForgeRegistries.ENTITY_TYPES.getKey(bear.getType());
        return entity -> {
            if (bear.isBaby()) return false;
            if (tame.buildingbridges$isForagingBreakoff()) return false; // broke off to eat — don't re-aggro
            if (tame.buildingbridges$getTemper() < 3) return false;
            if (entity == bear) return false;
            if (EcosystemTameGuard.isProtectedPet(entity)) return false; // never raid a tamed CAC pet

            // Neutral-species check via ecosystem (replaces hardcoded instanceof Bear).
            // EcosystemLoader.get() is called live so data-pack reloads are reflected.
            EcosystemSpec spec = bearTypeId != null ? EcosystemLoader.get(bearTypeId) : null;
            if (spec != null && spec.isNeutral(entity.getType())) return false;

            // Never target the tamed bear's owner.
            if (entity instanceof Player player && tame.buildingbridges$isTame()) {
                UUID ownerUUID = tame.buildingbridges$getOwnerUUID();
                if (ownerUUID != null && ownerUUID.equals(player.getUUID())) return false;
            }

            // MAINHAND + OFFHAND only — armor slots never carry fish in practice.
            return NaturalistBearDevourHoneyGoal.isBearFood(entity.getMainHandItem())
                || NaturalistBearDevourHoneyGoal.isBearFood(entity.getOffhandItem());
        };
    }
}
