package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.ecosystem.goal.CacSnailLayEggGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemFearAvoidGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemFlyingFearAvoidGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemScavengeItemsGoal;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Attach site for ecosystem behaviour goals on Critters and Companions mobs. No CAC imports:
 * the snail is identified by registry id. Registered only when {@code crittersandcompanions}
 * is loaded (see {@code BuildingBridges}). Tamed CAC snails are protected by
 * {@code EcosystemTameGuard} inside the goals themselves. The dragonfly (flying) is deferred.
 */
public final class CrittersEcosystemBehaviorEvents {

    private static final ResourceLocation SNAIL = new ResourceLocation("crittersandcompanions", "snail");
    private static final ResourceLocation DRAGONFLY = new ResourceLocation("crittersandcompanions", "dragonfly");

    private CrittersEcosystemBehaviorEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(CrittersEcosystemBehaviorEvents.class);
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();
        if (!(entity instanceof PathfinderMob snail)) return;
        ResourceLocation typeId = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (DRAGONFLY.equals(typeId)) {
            // CAC dragonfly goalSelector: Float0, FlyingTamablePanic1, Sit2, AvoidSpiders3, Melee4,
            // FollowOwner5, Tempt6, RandomFly7. Priority 3 ties the spider-avoid (benign) and sits
            // behind panic/sit; the goal itself never runs for a tamed dragonfly.
            if (snail.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemFlyingFearAvoidGoal)) {
                snail.goalSelector.addGoal(3, new EcosystemFlyingFearAvoidGoal(snail, 10.0D, 1.2D));
            }
            return;
        }
        if (!SNAIL.equals(typeId)) return;

        // CAC snail registers no targetSelector goals, so slot 1 is free (same as Naturalist's
        // snail). Exclude/callback are null, exactly as the Naturalist branch.
        if (snail.targetSelector.getAvailableGoals().stream()
                .noneMatch(g -> g.getGoal() instanceof EcosystemScavengeItemsGoal)) {
            snail.targetSelector.addGoal(1, new EcosystemScavengeItemsGoal(snail, null, null));
        }
        // CAC snail goalSelector: Float0, Panic1, Sit2, Breed3, Tempt4, FollowParent5,
        // FollowOwner6, DancingStroll7, Look8. Priority 6 sits strictly ahead of the stroll (7)
        // and behind sit/tempt/follow-parent; it only ties with FollowOwner (tamed only, and
        // tamed CAC snails never run this goal via EcosystemTameGuard).
        if (snail.goalSelector.getAvailableGoals().stream()
                .noneMatch(g -> g.getGoal() instanceof EcosystemFearAvoidGoal)) {
            snail.goalSelector.addGoal(6, new EcosystemFearAvoidGoal(snail, 10.0D, 1.1D, 1.4D));
        }
        // Egg laying (see CritterSnailEggEvents): only while the feature is active (toggle on, hatch
        // conversion on, Naturalist's egg block registered). Priority 5 never preempts panic/sit/breed/
        // tempt (strictly lower numbers win) and does take over owner-following, fear avoidance and
        // stroll while the snail is pregnant. canUse is a no-op for non-pregnant snails.
        if (CritterSnailEggEvents.isActive() && snail.goalSelector.getAvailableGoals().stream()
                .noneMatch(g -> g.getGoal() instanceof CacSnailLayEggGoal)) {
            snail.goalSelector.addGoal(5, new CacSnailLayEggGoal(snail, 1.0D));
        }
    }
}
