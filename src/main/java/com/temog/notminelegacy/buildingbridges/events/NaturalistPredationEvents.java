package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.starfish_studios.naturalist.common.entity.Bird;
import com.starfish_studios.naturalist.common.entity.Butterfly;
import com.starfish_studios.naturalist.common.entity.Caterpillar;
import com.starfish_studios.naturalist.common.entity.Dragonfly;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistInsectPeckGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;

public final class NaturalistPredationEvents {

    /** dragonfly.json's own key — re-fetched per predicate call, never cached across a reload. */
    private static final ResourceLocation DRAGONFLY_ID = new ResourceLocation("naturalist", "dragonfly");

    private NaturalistPredationEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(NaturalistPredationEvents.class);
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();

        if (entity instanceof Bird bird) {
            // Guard against double-registration (e.g. dimension travel)
            if (bird.goalSelector.getAvailableGoals().stream()
                    .anyMatch(g -> SwitchedGoal.unwrap(g.getGoal()) instanceof NaturalistInsectPeckGoal)) return;
            bird.goalSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NaturalistInsectPeckGoal(bird, 1.0D, 1.0F)));
            bird.targetSelector.addGoal(1, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(bird, Caterpillar.class, 8, true, false,
                target -> !bird.isOrderedToSit())));
            bird.targetSelector.addGoal(2, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(bird, Butterfly.class, 8, true, false,
                target -> !bird.isOrderedToSit())));
            if (ModList.get().isLoaded("alexsmobs")) {
                buildingbridges$addAmFlyTarget(bird, 1, target -> !bird.isOrderedToSit());
            }

        } else if (entity instanceof Dragonfly dragonfly) {
            if (dragonfly.goalSelector.getAvailableGoals().stream()
                    .anyMatch(g -> SwitchedGoal.unwrap(g.getGoal()) instanceof NaturalistInsectPeckGoal)) return;
            dragonfly.goalSelector.addGoal(2, SwitchedGoal.on(AmNatPredationToggle::on, new NaturalistInsectPeckGoal(dragonfly, 1.3D, 1.5F)));
            // air_prey (naturalist:firefly, naturalist:butterfly, alexsmobs:fly — dragonfly.json)
            // collapses the three former hardcoded class-typed goals into ONE spec-driven
            // predicate goal, per EcosystemSpec#airPrey's own javadoc contract ("consumers
            // should gate on the target being airborne"). FlyingAnimal#isFlying() is a real,
            // source-verified gate for all three: Firefly/AM's EntityFly report flying
            // unconditionally (hardcoded true), so they are unaffected; Butterfly reports
            // !onGround(), so this is a deliberate behavior TIGHTENING versus today's
            // predicate-less goals — a perched/landed butterfly is no longer a valid target.
            dragonfly.targetSelector.addGoal(1, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(dragonfly, LivingEntity.class, 8, true, false,
                target -> {
                    EcosystemSpec spec = EcosystemLoader.get(DRAGONFLY_ID);
                    return spec != null && spec.isAirPrey(target.getType())
                            && target instanceof FlyingAnimal fa && fa.isFlying();
                })));
        }
    }

    /** Exposed for WarpedToadPreyMixin so both share the same resolved class. */
    @SuppressWarnings("unchecked")
    public static Class<? extends LivingEntity> getAmFlyClass() {
        try {
            return (Class<? extends LivingEntity>) Class.forName("com.github.alexthe666.alexsmobs.entity.EntityFly");
        } catch (ClassNotFoundException ignored) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static void buildingbridges$addAmFlyTarget(
            net.minecraft.world.entity.Mob mob, int priority,
            java.util.function.Predicate<LivingEntity> predicate) {
        try {
            Class<? extends LivingEntity> flyClass = (Class<? extends LivingEntity>)
                Class.forName("com.github.alexthe666.alexsmobs.entity.EntityFly");
            mob.targetSelector.addGoal(priority, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(mob, flyClass, 8, true, false, predicate)));
        } catch (ClassNotFoundException ignored) {}
    }
}
